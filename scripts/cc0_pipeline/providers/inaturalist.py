"""iNaturalist API v1 provider with strict per-photo license verification."""

from __future__ import annotations

import logging
from typing import Any

from ..licenses import normalize_license
from ..models import InventorySlot, MediaCandidate
from .base import MediaProvider

LOGGER = logging.getLogger(__name__)

INAT_BASE_URL = "https://api.inaturalist.org/v1"

TAXONOMIC_RANK_MAP: dict[str, str] = {
    "im_reino": "kingdom",
    "im_filo": "phylum",
    "im_classe": "class",
    "im_ordem": "order",
}


def upgrade_inat_photo_url(url: str, size: str = "large") -> str:
    """Convert an iNaturalist thumbnail URL (square/small/medium) to large or original."""
    for token in ("/square.", "/small.", "/medium.", "/thumb."):
        if token in url:
            return url.replace(token, f"/{size}.")
    return url


class INaturalistProvider(MediaProvider):
    """Queries iNaturalist API v1 for Research Grade observations with CC0 (or opt-in CC-BY) photos."""

    name = "inaturalist"

    def __init__(self, client) -> None:
        super().__init__(client)
        self._taxon_cache: dict[tuple[str, str], tuple[int, str] | None] = {}
        self._obs_cache: dict[tuple[int, str], list[dict[str, Any]]] = {}

    def _resolve_taxon(self, slot: InventorySlot) -> tuple[int, str] | None:
        expected_rank = (
            "species"
            if slot.scope == "species"
            else TAXONOMIC_RANK_MAP.get(slot.field_name, "")
        )
        cache_key = (expected_rank, slot.species.strip().lower())
        if cache_key in self._taxon_cache:
            return self._taxon_cache[cache_key]

        params: dict[str, Any] = {"q": slot.species, "per_page": 10}
        if expected_rank:
            params["rank"] = expected_rank

        payload = self.client.get_json(f"{INAT_BASE_URL}/taxa", params=params)
        results = payload.get("results") or []
        target_lower = slot.species.strip().lower()

        chosen: dict[str, Any] | None = None
        for item in results:
            rank = (item.get("rank") or "").lower()
            if expected_rank and rank != expected_rank:
                continue
            name = (item.get("name") or "").strip()
            if name.lower() == target_lower:
                chosen = item
                break
            matched_term = (item.get("matched_term") or "").strip().lower()
            if matched_term == target_lower and chosen is None:
                chosen = item

        # Fallback: accept first species-rank match only if genus matches (handles minor epithet typos like Anas georgicas).
        if chosen is None and slot.scope == "species" and " " in target_lower:
            target_genus = target_lower.split()[0]
            for item in results:
                if (item.get("rank") or "").lower() != "species":
                    continue
                name = (item.get("name") or "").strip()
                if name.lower().startswith(target_genus + " "):
                    chosen = item
                    break

        resolved = (
            (int(chosen["id"]), str(chosen["name"]).strip())
            if chosen is not None and chosen.get("id")
            else None
        )
        self._taxon_cache[cache_key] = resolved
        return resolved

    def _fetch_observations(self, taxon_id: int, photo_license: str, per_page: int) -> list[dict[str, Any]]:
        cache_key = (taxon_id, photo_license)
        if cache_key in self._obs_cache:
            return self._obs_cache[cache_key]

        params: dict[str, Any] = {
            "taxon_id": taxon_id,
            "quality_grade": "research",
            "photo_license": photo_license,
            "photos": "true",
            "per_page": min(max(per_page, 20), 50),
            "order_by": "votes",
            "order": "desc",
        }
        payload = self.client.get_json(f"{INAT_BASE_URL}/observations", params=params)
        results = payload.get("results") or []
        self._obs_cache[cache_key] = results
        return results

    def search(
        self,
        slot: InventorySlot,
        *,
        allow_cc_by: bool = False,
        limit: int = 20,
    ) -> list[MediaCandidate]:
        taxon = self._resolve_taxon(slot)
        if taxon is None:
            LOGGER.debug("iNaturalist: taxon not found for %s (%s)", slot.species, slot.scope)
            return []

        taxon_id, resolved_name = taxon
        license_queries = ["cc0"]
        if allow_cc_by:
            license_queries.append("cc-by")

        candidates: list[MediaCandidate] = []
        seen_photo_ids: set[str] = set()

        for query_license in license_queries:
            observations = self._fetch_observations(taxon_id, query_license, per_page=max(limit, 30))
            for obs in observations:
                obs_id = obs.get("id")
                obs_url = (obs.get("uri") or (f"https://www.inaturalist.org/observations/{obs_id}" if obs_id else "")).strip()
                user = obs.get("user") or {}
                user_name = (user.get("name") or user.get("login") or "").strip()
                faves = float(obs.get("faves_count") or 0)
                quality_bonus = 20.0 if obs.get("quality_grade") == "research" else 0.0

                for photo_idx, photo in enumerate(obs.get("photos") or []):
                    photo_id = str(photo.get("id") or "")
                    if photo_id and photo_id in seen_photo_ids:
                        continue

                    raw_license = photo.get("license_code")
                    # Strictly enforce per-photo license matching the requested policy.
                    normalized = normalize_license(
                        license_label=raw_license,
                        allow_cc_by=allow_cc_by,
                    )
                    if normalized is None:
                        continue
                    if query_license == "cc0" and not normalized.is_cc0_or_pd:
                        continue

                    raw_url = (photo.get("url") or "").strip()
                    if not raw_url.startswith(("http://", "https://")):
                        continue

                    dims = photo.get("original_dimensions") or {}
                    width = dims.get("width")
                    height = dims.get("height")
                    if isinstance(width, int) and isinstance(height, int):
                        if width < 400 or height < 300:
                            continue

                    media_url = upgrade_inat_photo_url(raw_url, "large")
                    fallback_url = upgrade_inat_photo_url(raw_url, "original")

                    # Prefer slightly different ordering for morphology vs hero image.
                    aspect_bonus = 0.0
                    if isinstance(width, int) and isinstance(height, int) and height > 0:
                        ratio = width / float(height)
                        if 1.0 <= ratio <= 1.8:
                            aspect_bonus = 10.0

                    score = quality_bonus + min(faves * 2.0, 40.0) + aspect_bonus
                    if normalized.is_cc0_or_pd:
                        score += 100.0
                    if slot.field_name == "im_morfologia" and photo_idx > 0:
                        score += 5.0
                    elif slot.field_name == "imagem" and photo_idx == 0:
                        score += 5.0

                    author = user_name or (photo.get("attribution") or "").strip()
                    if photo_id:
                        seen_photo_ids.add(photo_id)

                    candidates.append(
                        MediaCandidate(
                            provider=self.name,
                            source_url=obs_url,
                            media_url=media_url,
                            fallback_media_url=fallback_url,
                            author=author,
                            license=normalized,
                            resolved_scientific_name=resolved_name,
                            title=f"iNaturalist observation {obs_id}",
                            width=width if isinstance(width, int) else None,
                            height=height if isinstance(height, int) else None,
                            quality_score=score,
                            basis_of_record="HUMAN_OBSERVATION",
                            source_record_id=f"inat:{obs_id}:{photo_id}",
                        )
                    )

        candidates.sort(key=lambda c: c.quality_score, reverse=True)
        return candidates[:limit]
