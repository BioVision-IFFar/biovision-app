"""Base interface and shared utilities for official CC0 media providers."""

from __future__ import annotations

import html
import re
from abc import ABC, abstractmethod

from ..http_client import PoliteHttpClient
from ..models import InventorySlot, MediaCandidate

HTML_TAG_RE = re.compile(r"<[^>]+>")
WHITESPACE_RE = re.compile(r"\s+")

# Terms indicating non-organism or unsuitable files for primary live species photos.
SPECIES_PHOTO_EXCLUDE_RE = re.compile(
    r"\b(?:distribution|range\s*map|map\b|mapa|cladogram|phylogen|logo|icon|"
    r"coat\s+of\s+arms|flag|stamp|postage|coin|banknote|diagram|chart|graph|"
    r"skull|skeleton|cranium|bone|bones|egg|eggs|clutch|nest\s+only|footprint|"
    r"track|tracks|scat|feathers?\s+only|museum|specimen|holotype|syntype|"
    r"paratype|taxidermy|mounted|stuffed|mhnt|naturalis|zma|fmnh|rmnh|usnm)\b",
    re.IGNORECASE,
)

MORPHOLOGY_EXCLUDE_RE = re.compile(
    r"\b(?:distribution|range\s*map|map\b|mapa|logo|icon|coat\s+of\s+arms|"
    r"flag|stamp|postage|coin|banknote|chart|graph|scat)\b",
    re.IGNORECASE,
)


def strip_html(text: str | None) -> str:
    if not text:
        return ""
    unescaped = html.unescape(HTML_TAG_RE.sub(" ", text))
    return WHITESPACE_RE.sub(" ", unescaped).strip()


def is_excluded_title(title: str, field_name: str, scope: str) -> bool:
    if not title:
        return False
    if scope == "taxonomic":
        return bool(re.search(r"\b(?:logo|flag|coat\s+of\s+arms|stamp|coin)\b", title, re.IGNORECASE))
    if field_name == "im_morfologia":
        return bool(MORPHOLOGY_EXCLUDE_RE.search(title))
    return bool(SPECIES_PHOTO_EXCLUDE_RE.search(title))


class MediaProvider(ABC):
    """Abstract base class for an official upstream media provider."""

    name: str = ""

    def __init__(self, client: PoliteHttpClient) -> None:
        self.client = client

    @abstractmethod
    def search(
        self,
        slot: InventorySlot,
        *,
        allow_cc_by: bool = False,
        limit: int = 20,
    ) -> list[MediaCandidate]:
        """Return license-verified media candidates ordered by quality descending."""
