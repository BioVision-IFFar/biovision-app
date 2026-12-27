"""GBIF API v1 provider (species/match + occurrence/search mediaType=StillImage)."""

from __future__ import annotations

import logging
from typing import Any

from ..licenses import normalize_license
from ..models import InventorySlot, MediaCandidate
from .base import MediaProvider, is_excluded_title

LOGGER = logging.getLogger(__name__)

GBIF_BASE_URL = "https://api.gbif.org/v1"

TAXONOMIC_GBIF_RANK: dict[str, str] = {
    "im_reino": "KINGDOM",
    "im_filo": "PHYLUM",
    "im_classe": "CLASS",
    "im_ordem": "ORDER",
}

EXCLUDED_BASIS_FOR_HERO = frozenset({"PRESERVED_SPECIMEN", "FOSSIL_SPECIMEN", "MATERIAL_SAMPLE"})


class GbifProvider(MediaProvider):
    """Queries GBIF Species Match and Occurrence Media API with per-media license checks."""

    name = "gbif"

    def __init__(self, client) -> None:
        super().__init__(client)
        self._match_cache: dict[tuple[str, str], tuple[int, str] | None] = {}
        self._occ_cache: dict[tuple[int, str], list[dict[str, Any]]] = {}

    def _match_taxon(self, slot: InventorySlot) -> tuple[int, str] | None:
        expected_rank = (
            "SPECIES"
            if slot.scope == "species"
            else TAXONOMIC_GBIF_RANK.get(slot.field_name, "")
        )
        cache_key = (expected_rank, slot.species.strip().lower())
        if cache_key in self._match_cache:
            return self._match_cache[cache_key]

        params: dict[str, Any] = {"name": slot.species}
        if expected_rank:
            params["rank"] = expected_rank
        payload = self.client.get_json(f"{GBIF_BASE_URL}/species/match", params=params)

        match_type = (payload.get("matchType") or "").upper()
        rank = (payload.get("rank") or "").upper()
        confidence = int(payload.get("confidence") or 0)
        usage_key = payload.get("acceptedUsageKey") or payload.get("usageKey")
        canonical = (payload.get("canonicalName") or payload.get("species") or slot.species).strip()

        valid_match = (
            usage_key is not None
            and (not expected_rank or rank == expected_rank)
            and (match_type == "EXACT" or (match_type == "FUZZY" and confidence >= 92))
        )
        resolved = (int(usage_key), canonical) if valid_match else None
        self._match_cache[cache_key] = resolved
        return resolved

    def _fetch_occurrences(self, taxon_key: int, gbif_license: str, limit: int) -> list[dict[str, Any]]:
        cache_key = (taxon_key, gbif_license)
        if cache_key in self._occ_cache:
            return self._occ_cache[cache_key]

        params: dict[str, Any] = {
            "taxonKey": taxon_key,
            "mediaType": "StillImage",
            "license": gbif_license,
            "limit": min(max(limit, 30), 60),
        }
        payload = self.client.get_json(f"{GBIF_BASE_URL}/occurrence/search", params=params)
        results = payload.get("results") or []
        self._occ_cache[cache_key] = results
        return results

    def search(
        self,
        slot: InventorySlot,
        *,
        allow_cc_by: bool = False,
        limit: int = 20,
    ) -> list[MediaCandidate]:
        matched = self._match_taxon(slot)
        if matched is None:
            LOGGER.debug("GBIF: no high-confidence match for %s", slot.species)
            return []

        taxon_key, resolved_name = matched
        license_queries = ["CC0_1_0"]
        if allow_cc_by:
            license_queries.append("CC_BY_4_0")

        candidates: list[MediaCandidate] = []
        seen_urls: set[str] = set()

        for gbif_license in license_queries:
            occurrences = self._fetch_occurrences(taxon_key, gbif_license, limit=max(limit, 40))
            for occ in occurrences:
                basis = (occ.get("basisOfRecord") or "").upper()
                if slot.scope == "species" and slot.field_name == "imagem" and basis in EXCLUDED_BASIS_FOR_HERO:
                    continue

                occ_key = occ.get("key")
                occ_url = (
                    f"https://www.gbif.org/occurrence/{occ_key}"
                    if occ_key
                    else (occ.get("references") or "")
                ).strip()
                occ_author = (occ.get("recordedBy") or occ.get("rightsHolder") or "").strip()

                for media_idx, media in enumerate(occ.get("media") or []):
                    if (media.get("type") or "").lower() != "stillimage":
                        continue
                    media_url = (media.get("identifier") or "").strip()
                    if not media_url.startswith(("http://", "https://")) or media_url in seen_urls:
                        continue

                    title = (media.get("title") or media.get("description") or "").strip()
                    if is_excluded_title(title, slot.field_name, slot.scope):
                        continue

                    # Strictly verify per-media license (do not assume occurrence license matches media).
                    media_license_raw = media.get("license")
                    normalized = normalize_license(
                        license_label=media_license_raw,
                        license_url=media_license_raw if str(media_license_raw or "").startswith("http") else None,
                        allow_cc_by=allow_cc_by,
                    )
                    if normalized is None:
                        continue
                    if gbif_license == "CC0_1_0" and not normalized.is_cc0_or_pd:
                        continue

                    author = (
                        media.get("creator")
                        or media.get("rightsHolder")
                        or occ_author
                        or ""
                    ).strip()
                    source_page = (media.get("references") or occ_url or media_url).strip()

                    score = 100.0 if normalized.is_cc0_or_pd else 40.0
                    if basis == "HUMAN_OBSERVATION":
                        score += 25.0
                    elif basis == "OBSERVATION":
                        score += 15.0
                    elif basis in EXCLUDED_BASIS_FOR_HERO:
                        score -= 20.0

                    seen_urls.add(media_url)
                    candidates.append(
                        MediaCandidate(
                            provider=self.name,
                            source_url=source_page,
                            media_url=media_url,
                            fallback_media_url=media_url,
                            author=author,
                            license=normalized,
                            resolved_scientific_name=resolved_name,
                            title=title or f"GBIF occurrence {occ_key}",
                            quality_score=score,
                            basis_of_record=basis,
                            source_record_id=f"gbif:{occ_key}:{media_idx}",
                        )
                    )

        candidates.sort(key=lambda c: c.quality_score, reverse=True)
        return candidates[:limit]
