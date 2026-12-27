"""CLI #2: Compile staging Room DB, app-compatible credits JSON, gzipped catalog, and QA report."""

from __future__ import annotations

import argparse
import csv
import gzip
import hashlib
import json
import logging
import sqlite3
import sys
from collections import Counter
from pathlib import Path
from typing import Any, Sequence
from urllib.parse import quote, unquote, urlsplit, urlunsplit

from .checkpoint import CheckpointStore, utc_now_iso
from .config import (
    DEFAULT_INVENTORY_CSV,
    DEFAULT_PUBLIC_BASE_URL,
    DEFAULT_R2_PREFIX,
    DEFAULT_SOURCE_DB,
    DEFAULT_STAGING_DIR,
    EXPECTED_SPECIES_COUNT,
    FIELD_TO_TITLE_COLUMN,
    ROOM_IDENTITY_HASH,
    ROOM_USER_VERSION,
    RUNTIME_STATUS_VERIFIED,
    STATUS_MANUAL_REVIEW,
    STATUS_PRESERVED_VERIFIED,
    STATUS_VERIFIED_CC0,
    STATUS_VERIFIED_CC_BY,
)
from .models import AuditRecord

LOGGER = logging.getLogger(__name__)

INVENTORY_CSV_HEADERS = [
    "image_id",
    "public_url",
    "occurrences",
    "fields",
    "species",
    "existing_credit",
    "source_type",
    "source_url_candidate",
    "author_from_source_page",
    "file_author_confirmed",
    "file_identity_confirmed",
    "license_id",
    "license_url",
    "file_sha256",
    "changes",
    "permission_evidence",
    "verified_at",
    "status",
]


def resolve_app_url(path: str | None, public_base_url: str) -> str | None:
    """Mirror SpeciesMedia.imageUrl(path) from the Android app."""
    if not path:
        return None
    value = path.strip()
    if not value:
        return None
    lower = value.lower()
    if lower.startswith("http://") or lower.startswith("https://"):
        return value
    return f"{public_base_url.rstrip('/')}/{value.lstrip('/')}"


def _url_variants(url: str) -> tuple[str, str]:
    """Return both raw and percent-encoded-path forms for matching legacy UTF-8 DB paths."""
    parts = urlsplit(url)
    encoded_path = quote(unquote(parts.path), safe="/:@!$&'*+,;=-._~")
    encoded_url = urlunsplit((parts.scheme, parts.netloc, encoded_path, parts.query, parts.fragment))
    decoded_url = urlunsplit((parts.scheme, parts.netloc, unquote(parts.path), parts.query, parts.fragment))
    return encoded_url, decoded_url


def compute_staging_target(
    record: AuditRecord,
    *,
    url_mode: str,
    public_base_url: str,
    r2_prefix: str,
) -> tuple[str, str, str]:
    """Return (db_value, resolved_public_url, r2_object_key) for a verified audit record."""
    if url_mode == "direct-source":
        if not record.source_media_url.startswith(("http://", "https://")):
            raise ValueError(f"Record {record.slot_key} missing valid source_media_url")
        return record.source_media_url, record.source_media_url, ""

    if url_mode == "r2-staging":
        local_rel = record.local_staging_path.replace("\\", "/").lstrip("/")
        if local_rel.startswith("media/"):
            subpath = local_rel[len("media/") :]
        else:
            subpath = local_rel
        prefix_clean = "/" + r2_prefix.strip("/") if r2_prefix.strip("/") else ""
        db_path = f"{prefix_clean}/{subpath}"
        object_key = db_path.lstrip("/")
        public_url = resolve_app_url(db_path, public_base_url) or ""
        return db_path, public_url, object_key

    raise ValueError(f"Unsupported url_mode: {url_mode!r}")


def _clone_sqlite_db(source_db: Path, dest_db: Path) -> None:
    dest_db.parent.mkdir(parents=True, exist_ok=True)
    tmp_db = dest_db.with_suffix(".db.tmp")
    if tmp_db.exists():
        tmp_db.unlink()
    src_uri = f"{source_db.resolve().as_uri()}?mode=ro"
    src_conn = sqlite3.connect(src_uri, uri=True)
    dst_conn = sqlite3.connect(tmp_db)
    try:
        src_conn.backup(dst_conn)
        dst_conn.commit()
    finally:
        dst_conn.close()
        src_conn.close()
    tmp_db.replace(dest_db)


def validate_staging_db(
    source_db: Path,
    staging_db: Path,
    credits_inventory: dict[str, Any],
    *,
    public_base_url: str,
) -> dict[str, Any]:
    """Verify Room compatibility, SQLite integrity, and 100% URL coverage in credits JSON."""
    src_conn = sqlite3.connect(f"{source_db.resolve().as_uri()}?mode=ro", uri=True)
    stg_conn = sqlite3.connect(f"{staging_db.resolve().as_uri()}?mode=ro", uri=True)
    try:
        src_schema = src_conn.execute(
            "SELECT type, name, sql FROM sqlite_master ORDER BY type, name"
        ).fetchall()
        stg_schema = stg_conn.execute(
            "SELECT type, name, sql FROM sqlite_master ORDER BY type, name"
        ).fetchall()
        if src_schema != stg_schema:
            raise RuntimeError("Staging DB schema diverges from source Room DB schema!")

        integrity = stg_conn.execute("PRAGMA integrity_check").fetchone()[0]
        if integrity != "ok":
            raise RuntimeError(f"Staging DB failed PRAGMA integrity_check: {integrity}")

        user_version = stg_conn.execute("PRAGMA user_version").fetchone()[0]
        if user_version != ROOM_USER_VERSION:
            raise RuntimeError(f"Unexpected PRAGMA user_version: {user_version}")

        room_rows = stg_conn.execute(
            "SELECT id, identity_hash FROM room_master_table"
        ).fetchall()
        if room_rows != [(42, ROOM_IDENTITY_HASH)]:
            raise RuntimeError(f"room_master_table mismatch: {room_rows}")

        species_count = stg_conn.execute("SELECT COUNT(*) FROM especie").fetchone()[0]
        if species_count != EXPECTED_SPECIES_COUNT:
            raise RuntimeError(
                f"Expected {EXPECTED_SPECIES_COUNT} species rows, got {species_count}"
            )

        image_columns = [
            "imagem",
            "im_morfologia",
            "im_habitat",
            "im_conservacao",
            "im_reino",
            "im_filo",
            "im_classe",
            "im_ordem",
        ]
        missing_urls: list[str] = []
        checked_urls: set[str] = set()
        for col in image_columns:
            for (raw_val,) in stg_conn.execute(
                f'SELECT DISTINCT "{col}" FROM especie WHERE "{col}" IS NOT NULL AND TRIM("{col}") != ""'
            ):
                resolved = resolve_app_url(raw_val, public_base_url)
                if resolved:
                    checked_urls.add(resolved)
                    enc_url, dec_url = _url_variants(resolved)
                    if (
                        resolved not in credits_inventory
                        and enc_url not in credits_inventory
                        and dec_url not in credits_inventory
                    ):
                        missing_urls.append(resolved)

        if missing_urls:
            raise RuntimeError(
                f"{len(missing_urls)} staging DB image URLs are missing from credits_inventory.json: "
                f"{missing_urls[:5]}"
            )

        return {
            "schema_matches_source": True,
            "integrity_check": integrity,
            "user_version": user_version,
            "room_identity_hash": ROOM_IDENTITY_HASH,
            "species_count": species_count,
            "distinct_db_image_urls": len(checked_urls),
            "missing_credit_keys": 0,
        }
    finally:
        src_conn.close()
        stg_conn.close()


def compile_staging_artifacts(
    *,
    inventory_csv: Path,
    source_db: Path,
    staging_dir: Path,
    manifest_path: Path | None = None,
    checkpoint_path: Path | None = None,
    url_mode: str = "r2-staging",
    public_base_url: str = DEFAULT_PUBLIC_BASE_URL,
    r2_prefix: str = DEFAULT_R2_PREFIX,
) -> dict[str, Any]:
    """Compile all staging artifacts from source data + checkpoint/manifest without mutating production."""
    staging_dir.mkdir(parents=True, exist_ok=True)
    effective_checkpoint = checkpoint_path or (staging_dir / "checkpoint.jsonl")
    effective_manifest = manifest_path or (staging_dir / "manifest.json")

    store = CheckpointStore(effective_checkpoint, effective_manifest)
    store.load()

    # Load original inventory rows keyed by public_url and by slot_key.
    original_rows: list[dict[str, str]] = []
    with inventory_csv.open(encoding="utf-8-sig", newline="") as stream:
        for row in csv.DictReader(stream):
            original_rows.append(dict(row))

    # Index verified replacement records by slot_key and original_url.
    verified_replacements: dict[str, AuditRecord] = {}
    verified_by_original_url: dict[str, AuditRecord] = {}
    manual_review_records: list[AuditRecord] = []

    for record in store.records.values():
        if record.status in {STATUS_VERIFIED_CC0, STATUS_VERIFIED_CC_BY} and record.file_sha256:
            verified_replacements[record.slot_key] = record
            if record.original_url:
                verified_by_original_url[record.original_url] = record
        elif record.status == STATUS_MANUAL_REVIEW:
            manual_review_records.append(record)

    # 1. Clone DB and apply updates strictly inside staging DB.
    staging_db_path = staging_dir / "biovision_species.staging.db"
    _clone_sqlite_db(source_db, staging_db_path)

    r2_upload_entries: list[dict[str, Any]] = []
    db_updates_applied = 0
    replaced_old_urls: set[str] = set()

    conn = sqlite3.connect(staging_db_path)
    try:
        for record in sorted(verified_replacements.values(), key=lambda r: r.slot_key):
            db_value, public_url, object_key = compute_staging_target(
                record,
                url_mode=url_mode,
                public_base_url=public_base_url,
                r2_prefix=r2_prefix,
            )

            if record.scope == "species":
                title_col = FIELD_TO_TITLE_COLUMN.get(record.field)
                if title_col:
                    cur = conn.execute(
                        f'UPDATE especie SET "{record.field}" = ?, "{title_col}" = ? WHERE especie = ?',
                        (db_value, record.credit_text, record.species),
                    )
                else:
                    cur = conn.execute(
                        f'UPDATE especie SET "{record.field}" = ? WHERE especie = ?',
                        (db_value, record.species),
                    )
                if cur.rowcount > 0:
                    db_updates_applied += cur.rowcount
                    if record.original_url:
                        replaced_old_urls.add(record.original_url)
            elif record.scope == "taxonomic":
                if record.original_url:
                    old_rel = record.original_url.removeprefix(public_base_url.rstrip("/"))
                    cur = conn.execute(
                        f'UPDATE especie SET "{record.field}" = ? WHERE "{record.field}" = ? OR "{record.field}" = ?',
                        (db_value, old_rel, record.original_url),
                    )
                    if cur.rowcount > 0:
                        db_updates_applied += cur.rowcount
                        replaced_old_urls.add(record.original_url)

            if url_mode == "r2-staging" and record.local_staging_path:
                r2_upload_entries.append(
                    {
                        "slot_key": record.slot_key,
                        "species": record.species,
                        "field": record.field,
                        "local_staging_path": record.local_staging_path,
                        "r2_object_key": object_key,
                        "public_url": public_url,
                        "file_sha256": record.file_sha256,
                        "mime_type": record.mime_type,
                        "file_size_bytes": record.file_size_bytes,
                        "license_id": record.license_id,
                    }
                )
        conn.commit()
    finally:
        conn.close()

    # 2. Build staging/credits_inventory.json and staging/inventario.staging.csv.
    credits_inventory: dict[str, Any] = {}
    staging_csv_rows: list[dict[str, str]] = []
    handled_slot_keys: set[str] = set()

    for row in original_rows:
        old_url = (row.get("public_url") or "").strip()
        replacement = verified_by_original_url.get(old_url)
        if replacement is not None:
            handled_slot_keys.add(replacement.slot_key)
            _, new_public_url, _ = compute_staging_target(
                replacement,
                url_mode=url_mode,
                public_base_url=public_base_url,
                r2_prefix=r2_prefix,
            )
            credits_inventory[new_public_url] = {
                "credit": replacement.credit_text,
                "source": replacement.source_url,
                "authorCandidate": replacement.author,
                "license": replacement.license_id,
                "licenseUrl": replacement.license_url,
                "changes": replacement.changes or "Nenhuma",
                "status": RUNTIME_STATUS_VERIFIED,
                "identityConfirmed": True,
                "audit": {
                    "auditStatus": replacement.status,
                    "slotKey": replacement.slot_key,
                    "species": replacement.species,
                    "resolvedScientificName": replacement.resolved_scientific_name,
                    "field": replacement.field,
                    "scope": replacement.scope,
                    "sourceApi": replacement.source_api,
                    "sourceMediaUrl": replacement.source_media_url,
                    "sourceRecordId": replacement.source_record_id,
                    "collectedAt": replacement.collected_at,
                    "fileSha256": replacement.file_sha256,
                    "width": replacement.width,
                    "height": replacement.height,
                    "mimeType": replacement.mime_type,
                    "localStagingPath": replacement.local_staging_path,
                    "replacedOriginalUrl": old_url,
                },
            }
            new_row = dict(row)
            new_row.update(
                {
                    "image_id": hashlib.sha256(new_public_url.encode("utf-8")).hexdigest(),
                    "public_url": new_public_url,
                    "existing_credit": replacement.credit_text,
                    "source_type": replacement.source_api,
                    "source_url_candidate": replacement.source_url,
                    "author_from_source_page": replacement.author,
                    "file_author_confirmed": "true" if replacement.author else "false",
                    "file_identity_confirmed": "true",
                    "license_id": replacement.license_id,
                    "license_url": replacement.license_url,
                    "file_sha256": replacement.file_sha256,
                    "changes": replacement.changes or "Nenhuma",
                    "permission_evidence": f"{replacement.source_api}:{replacement.source_record_id}",
                    "verified_at": replacement.collected_at,
                    "status": RUNTIME_STATUS_VERIFIED,
                }
            )
            staging_csv_rows.append(new_row)
        else:
            identity_confirmed = (row.get("file_identity_confirmed") or "").strip().lower() in {
                "true",
                "1",
                "yes",
            }
            credits_inventory[old_url] = {
                "credit": row.get("existing_credit", ""),
                "source": row.get("source_url_candidate", ""),
                "authorCandidate": row.get("author_from_source_page", ""),
                "license": row.get("license_id", ""),
                "licenseUrl": row.get("license_url", ""),
                "changes": row.get("changes", ""),
                "status": row.get("status", "pendente"),
                "identityConfirmed": identity_confirmed,
            }
            staging_csv_rows.append(dict(row))

    # Add newly filled slots (e.g. from --fill-missing) that were not in original inventario.csv.
    for slot_key, replacement in sorted(verified_replacements.items()):
        if slot_key in handled_slot_keys:
            continue
        _, new_public_url, _ = compute_staging_target(
            replacement,
            url_mode=url_mode,
            public_base_url=public_base_url,
            r2_prefix=r2_prefix,
        )
        credits_inventory[new_public_url] = {
            "credit": replacement.credit_text,
            "source": replacement.source_url,
            "authorCandidate": replacement.author,
            "license": replacement.license_id,
            "licenseUrl": replacement.license_url,
            "changes": replacement.changes or "Nenhuma",
            "status": RUNTIME_STATUS_VERIFIED,
            "identityConfirmed": True,
            "audit": {
                "auditStatus": replacement.status,
                "slotKey": replacement.slot_key,
                "species": replacement.species,
                "resolvedScientificName": replacement.resolved_scientific_name,
                "field": replacement.field,
                "scope": replacement.scope,
                "sourceApi": replacement.source_api,
                "sourceMediaUrl": replacement.source_media_url,
                "sourceRecordId": replacement.source_record_id,
                "collectedAt": replacement.collected_at,
                "fileSha256": replacement.file_sha256,
                "width": replacement.width,
                "height": replacement.height,
                "mimeType": replacement.mime_type,
                "localStagingPath": replacement.local_staging_path,
                "replacedOriginalUrl": "",
            },
        }
        staging_csv_rows.append(
            {
                "image_id": hashlib.sha256(new_public_url.encode("utf-8")).hexdigest(),
                "public_url": new_public_url,
                "occurrences": "1",
                "fields": replacement.field,
                "species": replacement.species,
                "existing_credit": replacement.credit_text,
                "source_type": replacement.source_api,
                "source_url_candidate": replacement.source_url,
                "author_from_source_page": replacement.author,
                "file_author_confirmed": "true" if replacement.author else "false",
                "file_identity_confirmed": "true",
                "license_id": replacement.license_id,
                "license_url": replacement.license_url,
                "file_sha256": replacement.file_sha256,
                "changes": replacement.changes or "Nenhuma",
                "permission_evidence": f"{replacement.source_api}:{replacement.source_record_id}",
                "verified_at": replacement.collected_at,
                "status": RUNTIME_STATUS_VERIFIED,
            }
        )

    credits_path = staging_dir / "credits_inventory.json"
    credits_path.write_text(
        json.dumps(credits_inventory, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )

    staging_csv_path = staging_dir / "inventario.staging.csv"
    with staging_csv_path.open("w", encoding="utf-8", newline="") as stream:
        writer = csv.DictWriter(stream, fieldnames=INVENTORY_CSV_HEADERS, quoting=csv.QUOTE_ALL)
        writer.writeheader()
        for csv_row in staging_csv_rows:
            writer.writerow({k: csv_row.get(k, "") for k in INVENTORY_CSV_HEADERS})

    # 3. Validate staging DB against original schema, ROOM_IDENTITY_HASH, and credits_inventory.
    db_validation = validate_staging_db(
        source_db,
        staging_db_path,
        credits_inventory,
        public_base_url=public_base_url,
    )

    # 4. Write portable gzipped catalog snapshot for QA/audit.
    catalog_gz_path = staging_dir / "species_catalog.staging.json.gz"
    stg_conn = sqlite3.connect(f"{staging_db_path.resolve().as_uri()}?mode=ro", uri=True)
    stg_conn.row_factory = sqlite3.Row
    try:
        species_rows = [
            dict(row) for row in stg_conn.execute("SELECT * FROM especie ORDER BY especie")
        ]
    finally:
        stg_conn.close()

    catalog_snapshot = {
        "generated_at": utc_now_iso(),
        "url_mode": url_mode,
        "room_identity_hash": ROOM_IDENTITY_HASH,
        "room_user_version": ROOM_USER_VERSION,
        "species_count": len(species_rows),
        "species": species_rows,
    }
    with gzip.open(catalog_gz_path, "wt", encoding="utf-8", compresslevel=6) as gz:
        json.dump(catalog_snapshot, gz, ensure_ascii=False)

    # 5. Write R2 upload manifest.
    r2_manifest_path = staging_dir / "r2_upload_manifest.json"
    r2_manifest_path.write_text(
        json.dumps(
            {
                "generated_at": utc_now_iso(),
                "url_mode": url_mode,
                "public_base_url": public_base_url,
                "r2_prefix": r2_prefix,
                "total_files": len(r2_upload_entries),
                "files": r2_upload_entries,
            },
            ensure_ascii=False,
            indent=2,
        )
        + "\n",
        encoding="utf-8",
    )

    # 6. Write consolidated staging QA report.
    runtime_status_counts = Counter(v.get("status", "") for v in credits_inventory.values())
    audit_status_counts = Counter(r.status for r in store.records.values())
    provider_counts = Counter(
        r.source_api for r in verified_replacements.values() if r.source_api
    )
    license_counts = Counter(
        r.license_id for r in verified_replacements.values() if r.license_id
    )

    report = {
        "generated_at": utc_now_iso(),
        "url_mode": url_mode,
        "public_base_url": public_base_url,
        "r2_prefix": r2_prefix if url_mode == "r2-staging" else "",
        "db_validation": db_validation,
        "db_row_updates_applied": db_updates_applied,
        "credits_total_entries": len(credits_inventory),
        "runtime_status_counts": dict(sorted(runtime_status_counts.items())),
        "checkpoint_audit_status_counts": dict(sorted(audit_status_counts.items())),
        "verified_provider_counts": dict(sorted(provider_counts.items())),
        "verified_license_counts": dict(sorted(license_counts.items())),
        "r2_upload_files_count": len(r2_upload_entries),
        "manual_review_items": [
            {
                "slot_key": r.slot_key,
                "species": r.species,
                "field": r.field,
                "reason": r.review_reason,
            }
            for r in sorted(manual_review_records, key=lambda x: x.slot_key)
        ],
        "artifacts": {
            "credits_inventory": credits_path.name,
            "staging_db": staging_db_path.name,
            "species_catalog_gz": catalog_gz_path.name,
            "inventario_staging_csv": staging_csv_path.name,
            "r2_upload_manifest": r2_manifest_path.name,
        },
    }
    report_path = staging_dir / "staging_report.json"
    report_path.write_text(
        json.dumps(report, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )
    return report


def build_arg_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(
        description="Compile staging Room DB, app-compatible credits JSON, and QA artifacts."
    )
    parser.add_argument("--inventory-csv", type=Path, default=DEFAULT_INVENTORY_CSV)
    parser.add_argument("--source-db", type=Path, default=DEFAULT_SOURCE_DB)
    parser.add_argument("--staging-dir", type=Path, default=DEFAULT_STAGING_DIR)
    parser.add_argument("--manifest", type=Path, default=None)
    parser.add_argument("--checkpoint", type=Path, default=None)
    parser.add_argument(
        "--url-mode",
        choices=("r2-staging", "direct-source"),
        default="r2-staging",
        help="How verified image URLs are stored in staging DB and credits_inventory.json.",
    )
    parser.add_argument("--public-base-url", type=str, default=DEFAULT_PUBLIC_BASE_URL)
    parser.add_argument("--r2-prefix", type=str, default=DEFAULT_R2_PREFIX)
    parser.add_argument("--verbose", action="store_true")
    return parser


def main(argv: Sequence[str] | None = None) -> int:
    parser = build_arg_parser()
    args = parser.parse_args(argv)
    logging.basicConfig(
        level=logging.DEBUG if args.verbose else logging.INFO,
        format="%(asctime)s %(levelname)s %(message)s",
    )
    report = compile_staging_artifacts(
        inventory_csv=args.inventory_csv,
        source_db=args.source_db,
        staging_dir=args.staging_dir,
        manifest_path=args.manifest,
        checkpoint_path=args.checkpoint,
        url_mode=args.url_mode,
        public_base_url=args.public_base_url,
        r2_prefix=args.r2_prefix,
    )
    print(json.dumps(report, ensure_ascii=False, indent=2))
    return 0


if __name__ == "__main__":
    sys.exit(main())
