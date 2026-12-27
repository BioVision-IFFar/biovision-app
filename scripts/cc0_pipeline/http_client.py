"""Resilient HTTP client with polite per-host rate limiting and exponential backoff."""

from __future__ import annotations

import logging
import random
import time
from typing import Any
from urllib.parse import urlparse

import requests

from .config import (
    DEFAULT_FALLBACK_HOST_INTERVAL,
    DEFAULT_HOST_MIN_INTERVALS,
    DEFAULT_USER_AGENT,
)

LOGGER = logging.getLogger(__name__)

RETRYABLE_STATUS_CODES = frozenset({429, 500, 502, 503, 504})


class PoliteHttpClient:
    """Wrapper around requests.Session with per-host rate limits, retries, and User-Agent."""

    def __init__(
        self,
        *,
        user_agent: str = DEFAULT_USER_AGENT,
        host_intervals: dict[str, float] | None = None,
        max_retries: int = 4,
        base_backoff: float = 1.0,
        timeout: tuple[float, float] = (15.0, 30.0),
        session: requests.Session | None = None,
    ) -> None:
        self.user_agent = user_agent
        self.host_intervals = dict(DEFAULT_HOST_MIN_INTERVALS)
        if host_intervals:
            self.host_intervals.update(host_intervals)
        self.max_retries = max(1, max_retries)
        self.base_backoff = base_backoff
        self.timeout = timeout
        self.session = session or requests.Session()
        self.session.headers.update({"User-Agent": self.user_agent})
        self._last_request_at: dict[str, float] = {}

    def _wait_for_host(self, url: str) -> None:
        host = urlparse(url).netloc.lower()
        min_interval = self.host_intervals.get(host, DEFAULT_FALLBACK_HOST_INTERVAL)
        if min_interval <= 0:
            return
        last = self._last_request_at.get(host)
        now = time.monotonic()
        if last is not None:
            elapsed = now - last
            if elapsed < min_interval:
                time.sleep(min_interval - elapsed)
        self._last_request_at[host] = time.monotonic()

    def _compute_retry_delay(self, attempt: int, response: requests.Response | None) -> float:
        if response is not None:
            retry_after = response.headers.get("Retry-After")
            if retry_after:
                try:
                    parsed = float(retry_after.strip())
                    if parsed > 0:
                        return min(parsed, 60.0)
                except ValueError:
                    pass
        jitter = random.uniform(0.0, 0.35)
        return min(self.base_backoff * (2 ** attempt) + jitter, 60.0)

    def get(
        self,
        url: str,
        *,
        params: dict[str, Any] | None = None,
        headers: dict[str, str] | None = None,
        stream: bool = False,
        timeout: tuple[float, float] | None = None,
    ) -> requests.Response:
        last_exc: Exception | None = None
        effective_timeout = timeout or self.timeout

        for attempt in range(self.max_retries):
            self._wait_for_host(url)
            try:
                response = self.session.get(
                    url,
                    params=params,
                    headers=headers,
                    stream=stream,
                    timeout=effective_timeout,
                )
            except (requests.Timeout, requests.ConnectionError) as exc:
                last_exc = exc
                if attempt + 1 >= self.max_retries:
                    raise
                delay = self._compute_retry_delay(attempt, None)
                LOGGER.warning(
                    "Transient network error on %s (%s). Retrying in %.2fs (%d/%d).",
                    url,
                    exc,
                    delay,
                    attempt + 1,
                    self.max_retries,
                )
                time.sleep(delay)
                continue

            if response.status_code in RETRYABLE_STATUS_CODES:
                if attempt + 1 >= self.max_retries:
                    response.raise_for_status()
                delay = self._compute_retry_delay(attempt, response)
                LOGGER.warning(
                    "HTTP %d on %s. Retrying in %.2fs (%d/%d).",
                    response.status_code,
                    url,
                    delay,
                    attempt + 1,
                    self.max_retries,
                )
                response.close()
                time.sleep(delay)
                continue

            response.raise_for_status()
            return response

        if last_exc is not None:
            raise last_exc
        raise RuntimeError(f"Exhausted retries for {url}")

    def get_json(
        self,
        url: str,
        *,
        params: dict[str, Any] | None = None,
        headers: dict[str, str] | None = None,
    ) -> dict[str, Any]:
        merged_headers = {"Accept": "application/json"}
        if headers:
            merged_headers.update(headers)
        response = self.get(url, params=params, headers=merged_headers, stream=False)
        try:
            payload = response.json()
        finally:
            response.close()
        if not isinstance(payload, dict):
            raise ValueError(f"Expected JSON object from {url}, got {type(payload).__name__}")
        return payload

    def close(self) -> None:
        self.session.close()
