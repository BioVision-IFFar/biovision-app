"""Wikimedia Commons MediaWiki API provider with strict extmetadata license verification."""

from __future__ import annotations

import logging
from typing import Any

from ..config import ALLOWED_IMAGE_MIMES
from ..licenses import normalize_license
from ..models import InventorySlot, MediaCandidate
from .base import MediaProvider, is_excluded_title, strip_html

LOGGER = logging.getLogger(__name__)

COMMONS_API_URL = "https://commons.wikimedia.org/w/api.php"


def _ext_val(extmetadata: dict[str, Any], key: str) -> str:
    entry = extmetadata.get(key)
    if isinstance(entry, dict):
        return str(entry.get("value") or "")
    return ""


class WikimediaCommonsProvider(MediaProvider):
    """Queries Wikimedia Commons File namespace and strictly verifies extmetadata licenses."""

    name = "wikimedia"

    def __init__(self, client) -> None:
        super().__init__(client)
        self._query_cache: dict[str, list[dict[str, Any]]] = {}

    def _query_files(self, search_query: str, limit: int) -> list[dict[str, Any]]:
        if search_query in self._query_cache:
            return self._query_cache[search_query]

        params: dict[str, Any] = {
            "action": "query",
            "format": "json",
            "formatversion": "2",
            "generator": "search",
            "gsrnamespace": "6",  # File:
            "gsrsearch": search_query,
            "gsrlimit": str(min(max(limit, 20), 40)),
            "prop": "imageinfo",
            "iiprop": "url|size|mime|extmetadata",
            "iiurlwidth": "1600",
        }
        payload = self.client.get_json(COMMONS_API_URL, params=params)
        pages = (payload.get("query") or {}).get("pages") or []
        self._query_cache[search_query] = pages
        return pages

    def search(
        self,
        slot: InventorySlot,
        *,
        allow_cc_by: bool = False,
        limit: int = 20,
    ) -> list[MediaCandidate]:
        queries = [f'"{slot.species}"']
        if slot.scope == "taxonomic":
            queries.append(f"{slot.species} biology")

        candidates: list[MediaCandidate] = []
        seen_titles: set[str] = set()

        for query in queries:
            pages = self._query_files(query, limit=max(limit, 25))
            for page in pages:
                title = (page.get("title") or "").strip()
                if not title or title in seen_titles:
                    continue
                if is_excluded_title(title, slot.field_name, slot.scope):
                    continue

                infos = page.get("imageinfo") or []
                if not infos:
                    continue
                info = infos[0]

                mime = (info.get("mime") or "").lower().strip()
                if mime not in ALLOWED_IMAGE_MIMES:
                    continue

                width = info.get("width")
                height = info.get("height")
                if isinstance(width, int) and isinstance(height, int):
                    if width < 400 or height < 300:
                        continue

                ext = info.get("extmetadata") or {}
                short_name = strip_html(_ext_val(ext, "LicenseShortName"))
                license_url = strip_html(_ext_val(ext, "LicenseUrl"))
                usage_terms = strip_html(_ext_val(ext, "UsageTerms"))
                copyrighted = strip_html(_ext_val(ext, "Copyrighted"))
                non_free = strip_html(_ext_val(ext, "NonFree"))

                normalized = normalize_license(
                    license_label=short_name,
                    license_url=license_url,
                    usage_terms=usage_terms,
                    allow_cc_by=allow_cc_by,
                    copyrighted_flag=copyrighted,
                    non_free_flag=non_free,
                )
                if normalized is None:
                    continue

                description_url = (info.get("descriptionurl") or "").strip()
                thumb_url = (info.get("thumburl") or "").strip()
                full_url = (info.get("url") or "").strip()
                media_url = thumb_url if thumb_url.startswith("https://") else full_url
                fallback_url = full_url if full_url.startswith("https://") else media_url
                if not media_url.startswith(("http://", "https://")):
                    continue

                artist = strip_html(_ext_val(ext, "Artist")) or strip_html(_ext_val(ext, "Credit"))
                score = 100.0 if normalized.is_cc0_or_pd else 40.0
                if slot.species.lower() in title.lower():
                    score += 20.0
                if isinstance(width, int) and width >= 800:
                    score += 10.0
                if mime == "image/jpeg":
                    score += 5.0

                seen_titles.add(title)
                candidates.append(
                    MediaCandidate(
                        provider=self.name,
                        source_url=description_url or media_url,
                        media_url=media_url,
                        fallback_media_url=fallback_url,
                        author=artist,
                        license=normalized,
                        resolved_scientific_name=slot.species,
                        title=title,
                        width=width if isinstance(width, int) else None,
                        height=height if isinstance(height, int) else None,
                        mime_type=mime,
                        quality_score=score,
                        basis_of_record="WIKIMEDIA_COMMONS",
                        source_record_id=f"commons:{page.get('pageid', title)}",
                    )
                )

        candidates.sort(key=lambda c: c.quality_score, reverse=True)
        return candidates[:limit]
