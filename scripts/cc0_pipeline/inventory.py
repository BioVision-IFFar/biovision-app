"""Inventory loading, species vs taxonomic slot classification, and preservation rules."""

from __future__ import annotations

import csv
import sqlite3
from pathlib import Path
from typing import Iterable

from .config import (
    OWN_PHOTO_SOURCE_TYPES,
    RUNTIME_STATUS_VERIFIED,
    SPECIES_FIELDS,
    TAXONOMIC_FIELDS,
)
from .models import InventorySlot


def _parse_bool(raw: str | None) -> bool:
    return (raw or "").strip().lower() in {"true", "1", "yes"}


def _extract_taxon_label_from_url(url: str, field_name: str, fallback_species: tuple[str, ...]) -> str:
    filename = url.rstrip("/").rsplit("/", 1)[-1]
    stem = filename.rsplit(".", 1)[0] if "." in filename else filename
    cleaned = stem.replace("_", " ").strip()
    if cleaned:
        return cleaned
    if fallback_species:
        return fallback_species[0]
    return field_name


def load_species_metadata(db_path: Path) -> dict[str, dict[str, str]]:
    """Read species metadata from the Room SQLite database in read-only mode."""
    uri = f"{db_path.resolve().as_uri()}?mode=ro"
    conn = sqlite3.connect(uri, uri=True)
    conn.row_factory = sqlite3.Row
    try:
        rows = conn.execute(
            """
            SELECT especie, imagem, im_morfologia, reino, filo, classe, ordem,
                   familia, genero, nomes, title_imagem, title_im_morfologia
            FROM especie
            ORDER BY especie
            """
        ).fetchall()
        return {
            row["especie"]: {key: (row[key] or "") for key in row.keys()}
            for row in rows
        }
    finally:
        conn.close()


def load_preserve_urls(preserve_list_path: Path | None) -> set[str]:
    """Load an optional newline-delimited list of URLs or slot keys to preserve untouched."""
    if preserve_list_path is None or not preserve_list_path.exists():
        return set()
    entries: set[str] = set()
    for line in preserve_list_path.read_text(encoding="utf-8").splitlines():
        stripped = line.strip()
        if stripped and not stripped.startswith("#"):
            entries.add(stripped)
    return entries


def classify_preservation(
    *,
    status: str,
    identity_confirmed: bool,
    source_type: str,
    public_url: str,
    slot_key: str,
    preserve_set: set[str],
    skip_fonte_localizada: bool = False,
) -> tuple[bool, str]:
    """Decide whether an inventory slot must be preserved untouched."""
    normalized_status = status.strip().lower()
    normalized_source = source_type.strip().lower()

    if normalized_status == RUNTIME_STATUS_VERIFIED and identity_confirmed:
        return True, "already_verified_in_inventory"
    if normalized_source in OWN_PHOTO_SOURCE_TYPES:
        return True, f"own_photo_source:{normalized_source}"
    if public_url in preserve_set or slot_key in preserve_set:
        return True, "explicit_preserve_list"
    if skip_fonte_localizada and normalized_status == "fonte_localizada":
        return True, "skipped_fonte_localizada_by_flag"
    return False, ""


def load_inventory_slots(
    inventory_csv: Path,
    source_db: Path,
    *,
    scope: str = "species",
    include_missing_db_slots: bool = False,
    skip_fonte_localizada: bool = False,
    preserve_list_path: Path | None = None,
) -> list[InventorySlot]:
    """Load and classify catalog image slots from inventario.csv and biovision_species.db.

    Distinguishes 1:1 species slots (``imagem``, ``im_morfologia``) from 1:N shared
    taxonomic slots (``im_reino``, ``im_filo``, ``im_classe``, ``im_ordem``,
    ``im_habitat``, ``im_conservacao``).
    """
    if scope not in {"species", "taxonomic", "all"}:
        raise ValueError(f"Unsupported scope: {scope!r}")

    species_meta = load_species_metadata(source_db)
    preserve_set = load_preserve_urls(preserve_list_path)
    slots: list[InventorySlot] = []
    seen_species_fields: set[tuple[str, str]] = set()

    with inventory_csv.open(encoding="utf-8-sig", newline="") as stream:
        for row in csv.DictReader(stream):
            fields_raw = [f.strip() for f in (row.get("fields") or "").split("|") if f.strip()]
            field_name = fields_raw[0] if fields_raw else ""
            occurrences = int((row.get("occurrences") or "1").strip() or "1")
            species_list = tuple(
                s.strip() for s in (row.get("species") or "").split("|") if s.strip()
            )
            public_url = (row.get("public_url") or "").strip()

            is_species_slot = (
                len(fields_raw) == 1
                and field_name in SPECIES_FIELDS
                and occurrences == 1
                and len(species_list) == 1
            )
            if is_species_slot:
                slot_scope = "species"
                label = species_list[0]
                slot_key = f"species|{label}|{field_name}"
                seen_species_fields.add((label, field_name))
                meta = species_meta.get(label, {})
                classe = meta.get("classe", "")
                ordem = meta.get("ordem", "")
                familia = meta.get("familia", "")
                common_names = meta.get("nomes", "")
            else:
                slot_scope = "taxonomic"
                if field_name not in TAXONOMIC_FIELDS and occurrences <= 1:
                    # Fallback safety for any unknown shared field
                    slot_scope = "taxonomic"
                label = _extract_taxon_label_from_url(public_url, field_name, species_list)
                slot_key = f"taxonomic|{field_name}|{label}"
                classe = ""
                ordem = ""
                familia = ""
                common_names = ""

            identity_confirmed = _parse_bool(row.get("file_identity_confirmed"))
            author_confirmed = _parse_bool(row.get("file_author_confirmed"))
            should_preserve, preserve_reason = classify_preservation(
                status=row.get("status", ""),
                identity_confirmed=identity_confirmed,
                source_type=row.get("source_type", ""),
                public_url=public_url,
                slot_key=slot_key,
                preserve_set=preserve_set,
                skip_fonte_localizada=skip_fonte_localizada,
            )

            slot = InventorySlot(
                slot_key=slot_key,
                scope=slot_scope,
                field_name=field_name,
                species=label,
                species_list=species_list,
                occurrences=occurrences,
                original_image_id=(row.get("image_id") or "").strip(),
                original_url=public_url,
                original_status=(row.get("status") or "").strip(),
                original_source_type=(row.get("source_type") or "").strip(),
                original_credit=(row.get("existing_credit") or "").strip(),
                original_source_url=(row.get("source_url_candidate") or "").strip(),
                original_author=(row.get("author_from_source_page") or "").strip(),
                original_license_id=(row.get("license_id") or "").strip(),
                original_license_url=(row.get("license_url") or "").strip(),
                original_identity_confirmed=identity_confirmed,
                original_author_confirmed=author_confirmed,
                classe=classe,
                ordem=ordem,
                familia=familia,
                common_names=common_names,
                is_missing_in_db=False,
                should_preserve=should_preserve,
                preserve_reason=preserve_reason,
            )
            if scope == "all" or slot.scope == scope:
                slots.append(slot)

    if include_missing_db_slots and scope in {"species", "all"}:
        for sp_name, meta in sorted(species_meta.items()):
            for field_name in ("imagem", "im_morfologia"):
                if not meta.get(field_name, "").strip() and (sp_name, field_name) not in seen_species_fields:
                    slot_key = f"species|{sp_name}|{field_name}"
                    should_preserve = slot_key in preserve_set
                    slots.append(
                        InventorySlot(
                            slot_key=slot_key,
                            scope="species",
                            field_name=field_name,
                            species=sp_name,
                            species_list=(sp_name,),
                            occurrences=1,
                            original_image_id="",
                            original_url="",
                            original_status="missing_in_db",
                            original_source_type="missing",
                            original_credit="",
                            original_source_url="",
                            original_author="",
                            original_license_id="",
                            original_license_url="",
                            original_identity_confirmed=False,
                            original_author_confirmed=False,
                            classe=meta.get("classe", ""),
                            ordem=meta.get("ordem", ""),
                            familia=meta.get("familia", ""),
                            common_names=meta.get("nomes", ""),
                            is_missing_in_db=True,
                            should_preserve=should_preserve,
                            preserve_reason="explicit_preserve_list" if should_preserve else "",
                        )
                    )

    # Deterministic ordering: species alphabetically (imagem before im_morfologia),
    # then taxonomic slots by field and label.
    field_order = {
        "imagem": 0,
        "im_morfologia": 1,
        "im_reino": 10,
        "im_filo": 11,
        "im_classe": 12,
        "im_ordem": 13,
        "im_habitat": 14,
        "im_conservacao": 15,
    }
    slots.sort(
        key=lambda s: (
            0 if s.scope == "species" else 1,
            s.species.lower(),
            field_order.get(s.field_name, 99),
            s.field_name,
        )
    )
    return slots


def filter_slots(
    slots: Iterable[InventorySlot],
    *,
    species_filter: set[str] | None = None,
    offset: int = 0,
    batch_size: int | None = None,
    species_limit: int | None = None,
) -> list[InventorySlot]:
    """Filter and slice pending slots by species names, offset, species limit, or slot batch size."""
    filtered = list(slots)
    if species_filter:
        lowered = {name.strip().lower() for name in species_filter if name.strip()}
        filtered = [s for s in filtered if s.species.lower() in lowered]

    if offset > 0:
        filtered = filtered[offset:]

    if species_limit is not None and species_limit > 0:
        selected_species: list[str] = []
        selected_set: set[str] = set()
        limited: list[InventorySlot] = []
        for slot in filtered:
            key = (slot.scope, slot.species.lower())
            if key not in selected_set:
                if len(selected_species) >= species_limit:
                    continue
                selected_species.append(slot.species)
                selected_set.add(key)
            limited.append(slot)
        filtered = limited

    if batch_size is not None and batch_size > 0:
        filtered = filtered[:batch_size]

    return filtered
