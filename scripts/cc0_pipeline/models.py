"""Data models for inventory slots, media candidates, audit records, and compilation."""

from __future__ import annotations

from dataclasses import asdict, dataclass, field
from typing import Any


@dataclass(frozen=True)
class InventorySlot:
    """Represents one distinct media slot in the BioVision catalog."""

    slot_key: str
    scope: str  # "species" | "taxonomic"
    field_name: str  # "imagem", "im_morfologia", "im_classe", ...
    species: str  # Scientific name for species slots, or taxon label for taxonomic slots
    species_list: tuple[str, ...]  # All species referencing this slot
    occurrences: int
    original_image_id: str
    original_url: str
    original_status: str
    original_source_type: str
    original_credit: str
    original_source_url: str
    original_author: str
    original_license_id: str
    original_license_url: str
    original_identity_confirmed: bool
    original_author_confirmed: bool
    classe: str = ""
    ordem: str = ""
    familia: str = ""
    common_names: str = ""
    is_missing_in_db: bool = False
    should_preserve: bool = False
    preserve_reason: str = ""


@dataclass(frozen=True)
class NormalizedLicense:
    """Normalized, verified license metadata."""

    license_id: str  # e.g., "CC0-1.0", "PDM-1.0", "CC-BY-4.0"
    license_url: str
    is_cc0_or_pd: bool
    requires_attribution: bool
    raw_label: str = ""


@dataclass(frozen=True)
class MediaCandidate:
    """A candidate image returned by an upstream official API."""

    provider: str  # "inaturalist" | "wikimedia" | "gbif"
    source_url: str  # Human-facing page (observation / file page / occurrence page)
    media_url: str  # Direct image download URL
    fallback_media_url: str
    author: str
    license: NormalizedLicense
    resolved_scientific_name: str
    title: str = ""
    width: int | None = None
    height: int | None = None
    mime_type: str = ""
    quality_score: float = 0.0
    basis_of_record: str = ""
    source_record_id: str = ""
    is_illustration: bool = False


@dataclass(frozen=True)
class ValidatedMedia:
    """Result of downloading and validating a candidate image."""

    local_path: str  # Relative to staging dir (POSIX slashes)
    file_sha256: str
    width: int
    height: int
    mime_type: str
    extension: str
    file_size_bytes: int


@dataclass
class AuditRecord:
    """Complete audit record persisted in checkpoint.jsonl and manifest.json."""

    slot_key: str
    scope: str
    species: str
    field: str
    status: str  # verified_cc0 | verified_cc_by | manual_review_needed | preserved_verified
    collected_at: str
    resolved_scientific_name: str = ""
    original_image_id: str = ""
    original_url: str = ""
    original_status: str = ""
    original_credit: str = ""
    author: str = ""
    credit_text: str = ""
    license_id: str = ""
    license_url: str = ""
    source_api: str = ""
    source_url: str = ""
    source_media_url: str = ""
    source_record_id: str = ""
    file_sha256: str = ""
    local_staging_path: str = ""
    width: int = 0
    height: int = 0
    mime_type: str = ""
    file_size_bytes: int = 0
    changes: str = ""
    review_reason: str = ""
    attempts: list[str] = field(default_factory=list)

    def to_dict(self) -> dict[str, Any]:
        return asdict(self)

    @classmethod
    def from_dict(cls, data: dict[str, Any]) -> "AuditRecord":
        known = {k: data[k] for k in cls.__dataclass_fields__ if k in data}
        if "attempts" in known and known["attempts"] is None:
            known["attempts"] = []
        return cls(**known)
