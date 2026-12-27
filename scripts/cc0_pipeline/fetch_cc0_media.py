"""CLI #1: Search, license-verify, download, and audit CC0/PD media in resumable batches."""

from __future__ import annotations

import argparse
import json
import logging
import sys
from collections import Counter
from pathlib import Path
from typing import Sequence

from .checkpoint import CheckpointStore, utc_now_iso
from .config import (
    DEFAULT_INVENTORY_CSV,
    DEFAULT_MIN_HEIGHT,
    DEFAULT_MIN_LONG_EDGE,
    DEFAULT_MIN_WIDTH,
    DEFAULT_SOURCE_DB,
    DEFAULT_STAGING_DIR,
    DEFAULT_USER_AGENT,
    STATUS_MANUAL_REVIEW,
    STATUS_PRESERVED_VERIFIED,
    STATUS_VERIFIED_CC0,
    STATUS_VERIFIED_CC_BY,
    VERIFIED_AUDIT_STATUSES,
)
from .http_client import PoliteHttpClient
from .inventory import filter_slots, load_inventory_slots
from .licenses import format_credit_text
from .models import AuditRecord, InventorySlot, MediaCandidate
from .providers import PROVIDER_REGISTRY, MediaProvider
from .validator import MediaValidationError, download_and_validate_media

LOGGER = logging.getLogger(__name__)


def _build_preserved_record(slot: InventorySlot) -> AuditRecord:
    return AuditRecord(
        slot_key=slot.slot_key,
        scope=slot.scope,
        species=slot.species,
        field=slot.field_name,
        status=STATUS_PRESERVED_VERIFIED,
        collected_at=utc_now_iso(),
        resolved_scientific_name=slot.species,
        original_image_id=slot.original_image_id,
        original_url=slot.original_url,
        original_status=slot.original_status,
        original_credit=slot.original_credit,
        author=slot.original_author,
        credit_text=slot.original_credit,
        license_id=slot.original_license_id,
        license_url=slot.original_license_url,
        source_api=slot.original_source_type or "preserved",
        source_url=slot.original_source_url,
        review_reason=slot.preserve_reason,
    )


def _select_and_validate_for_slot(
    slot: InventorySlot,
    providers: Sequence[MediaProvider],
    client: PoliteHttpClient,
    staging_dir: Path,
    *,
    seen_hashes: dict[str, str],
    species_used_urls: set[str],
    allow_cc_by: bool,
    min_width: int,
    min_height: int,
    min_long_edge: int,
    dry_run: bool,
) -> AuditRecord:
    """Try strict CC0/PD across all providers first; only fall back to CC-BY if opted in."""
    attempts: list[str] = []
    license_passes = [False, True] if allow_cc_by else [False]

    for pass_allow_cc_by in license_passes:
        pass_label = "cc_by_fallback" if pass_allow_cc_by else "cc0_pd_strict"
        for provider in providers:
            try:
                candidates = provider.search(slot, allow_cc_by=pass_allow_cc_by, limit=25)
            except Exception as exc:
                LOGGER.warning("Provider %s error for %s: %s", provider.name, slot.slot_key, exc)
                attempts.append(f"{provider.name}({pass_label}):error:{type(exc).__name__}")
                continue

            # In the CC-BY fallback pass, skip candidates already evaluated in CC0 pass.
            filtered_candidates: list[MediaCandidate] = []
            for cand in candidates:
                if pass_allow_cc_by and cand.license.is_cc0_or_pd:
                    continue
                if not pass_allow_cc_by and not cand.license.is_cc0_or_pd:
                    continue
                if cand.source_url in species_used_urls or cand.media_url in species_used_urls:
                    continue
                filtered_candidates.append(cand)

            if not filtered_candidates:
                attempts.append(f"{provider.name}({pass_label}):0_candidates")
                continue

            for cand in filtered_candidates[:10]:
                urls_to_try = [cand.media_url]
                if cand.fallback_media_url and cand.fallback_media_url != cand.media_url:
                    urls_to_try.append(cand.fallback_media_url)

                if dry_run:
                    audit_status = (
                        STATUS_VERIFIED_CC0 if cand.license.is_cc0_or_pd else STATUS_VERIFIED_CC_BY
                    )
                    attempts.append(f"{provider.name}({pass_label}):dry_run_candidate:{cand.source_record_id}")
                    return AuditRecord(
                        slot_key=slot.slot_key,
                        scope=slot.scope,
                        species=slot.species,
                        field=slot.field_name,
                        status=audit_status,
                        collected_at=utc_now_iso(),
                        resolved_scientific_name=cand.resolved_scientific_name,
                        original_image_id=slot.original_image_id,
                        original_url=slot.original_url,
                        original_status=slot.original_status,
                        original_credit=slot.original_credit,
                        author=cand.author,
                        credit_text=format_credit_text(cand.author, cand.provider, cand.license),
                        license_id=cand.license.license_id,
                        license_url=cand.license.license_url,
                        source_api=cand.provider,
                        source_url=cand.source_url,
                        source_media_url=cand.media_url,
                        source_record_id=cand.source_record_id,
                        width=cand.width or 0,
                        height=cand.height or 0,
                        mime_type=cand.mime_type,
                        changes="Nenhuma",
                        attempts=attempts,
                    )

                for media_url in urls_to_try:
                    try:
                        validated = download_and_validate_media(
                            client,
                            media_url,
                            slot,
                            staging_dir,
                            seen_hashes=seen_hashes,
                            min_width=min_width,
                            min_height=min_height,
                            min_long_edge=min_long_edge,
                            dry_run=False,
                        )
                    except (MediaValidationError, Exception) as exc:
                        LOGGER.debug(
                            "Candidate rejected (%s %s): %s",
                            provider.name,
                            media_url,
                            exc,
                        )
                        attempts.append(f"{provider.name}:rejected:{str(exc)[:80]}")
                        continue

                    audit_status = (
                        STATUS_VERIFIED_CC0 if cand.license.is_cc0_or_pd else STATUS_VERIFIED_CC_BY
                    )
                    attempts.append(f"{provider.name}({pass_label}):verified:{cand.source_record_id}")
                    return AuditRecord(
                        slot_key=slot.slot_key,
                        scope=slot.scope,
                        species=slot.species,
                        field=slot.field_name,
                        status=audit_status,
                        collected_at=utc_now_iso(),
                        resolved_scientific_name=cand.resolved_scientific_name,
                        original_image_id=slot.original_image_id,
                        original_url=slot.original_url,
                        original_status=slot.original_status,
                        original_credit=slot.original_credit,
                        author=cand.author,
                        credit_text=format_credit_text(cand.author, cand.provider, cand.license),
                        license_id=cand.license.license_id,
                        license_url=cand.license.license_url,
                        source_api=cand.provider,
                        source_url=cand.source_url,
                        source_media_url=media_url,
                        source_record_id=cand.source_record_id,
                        file_sha256=validated.file_sha256,
                        local_staging_path=validated.local_path,
                        width=validated.width,
                        height=validated.height,
                        mime_type=validated.mime_type,
                        file_size_bytes=validated.file_size_bytes,
                        changes="Nenhuma",
                        attempts=attempts,
                    )

    reason = (
        "No valid CC0/Public Domain"
        + (" or CC-BY" if allow_cc_by else "")
        + " image passed license, resolution, integrity, and deduplication checks."
    )
    return AuditRecord(
        slot_key=slot.slot_key,
        scope=slot.scope,
        species=slot.species,
        field=slot.field_name,
        status=STATUS_MANUAL_REVIEW,
        collected_at=utc_now_iso(),
        resolved_scientific_name=slot.species,
        original_image_id=slot.original_image_id,
        original_url=slot.original_url,
        original_status=slot.original_status,
        original_credit=slot.original_credit,
        review_reason=reason,
        attempts=attempts,
    )


def run_fetch(
    *,
    inventory_csv: Path,
    source_db: Path,
    staging_dir: Path,
    scope: str = "species",
    species_limit: int | None = None,
    batch_size: int | None = None,
    offset: int = 0,
    species_filter: set[str] | None = None,
    resume: bool = True,
    retry_manual_review: bool = False,
    allow_cc_by: bool = False,
    fill_missing: bool = False,
    skip_fonte_localizada: bool = False,
    preserve_list_path: Path | None = None,
    provider_names: Sequence[str] = ("inaturalist", "wikimedia", "gbif"),
    min_width: int = DEFAULT_MIN_WIDTH,
    min_height: int = DEFAULT_MIN_HEIGHT,
    min_long_edge: int = DEFAULT_MIN_LONG_EDGE,
    user_agent: str = DEFAULT_USER_AGENT,
    dry_run: bool = False,
    client: PoliteHttpClient | None = None,
    providers: Sequence[MediaProvider] | None = None,
) -> dict[str, object]:
    """Execute one fetch/validation batch and return summary statistics."""
    checkpoint_path = staging_dir / "checkpoint.jsonl"
    manifest_path = staging_dir / "manifest.json"
    store = CheckpointStore(checkpoint_path, manifest_path)
    store.load()

    all_slots = load_inventory_slots(
        inventory_csv,
        source_db,
        scope=scope,
        include_missing_db_slots=fill_missing,
        skip_fonte_localizada=skip_fonte_localizada,
        preserve_list_path=preserve_list_path,
    )

    pending_slots: list[InventorySlot] = []
    skipped_already_done = 0

    for slot in all_slots:
        existing = store.records.get(slot.slot_key)
        if resume and existing is not None:
            if existing.status in VERIFIED_AUDIT_STATUSES:
                skipped_already_done += 1
                continue
            if existing.status == STATUS_MANUAL_REVIEW and not retry_manual_review:
                skipped_already_done += 1
                continue
        pending_slots.append(slot)

    selected_slots = filter_slots(
        pending_slots,
        species_filter=species_filter,
        offset=offset,
        batch_size=batch_size,
        species_limit=species_limit,
    )

    owns_client = client is None
    http_client = client or PoliteHttpClient(user_agent=user_agent)
    active_providers: Sequence[MediaProvider]
    if providers is not None:
        active_providers = providers
    else:
        active_providers = [PROVIDER_REGISTRY[name](http_client) for name in provider_names]

    seen_hashes = store.seen_hashes()
    run_status_counts: Counter[str] = Counter()
    run_provider_counts: Counter[str] = Counter()
    processed_records: list[AuditRecord] = []

    try:
        total = len(selected_slots)
        for idx, slot in enumerate(selected_slots, start=1):
            LOGGER.info(
                "[%d/%d] Processing %s (%s | %s)",
                idx,
                total,
                slot.species,
                slot.field_name,
                slot.scope,
            )
            if slot.should_preserve:
                record = _build_preserved_record(slot)
            else:
                used_urls = store.seen_source_urls_for_species(slot.species)
                for prev in processed_records:
                    if prev.scope == "species" and prev.species.lower() == slot.species.lower():
                        if prev.source_url:
                            used_urls.add(prev.source_url)
                        if prev.source_media_url:
                            used_urls.add(prev.source_media_url)

                record = _select_and_validate_for_slot(
                    slot,
                    active_providers,
                    http_client,
                    staging_dir,
                    seen_hashes=seen_hashes,
                    species_used_urls=used_urls,
                    allow_cc_by=allow_cc_by,
                    min_width=min_width,
                    min_height=min_height,
                    min_long_edge=min_long_edge,
                    dry_run=dry_run,
                )

            if record.file_sha256:
                seen_hashes[record.file_sha256] = record.slot_key

            run_status_counts[record.status] += 1
            if record.source_api:
                run_provider_counts[record.source_api] += 1
            processed_records.append(record)

            if not dry_run:
                store.append(record)

        if not dry_run:
            store.write_manifest(
                metadata={
                    "scope": scope,
                    "allow_cc_by": allow_cc_by,
                    "fill_missing": fill_missing,
                    "skip_fonte_localizada": skip_fonte_localizada,
                    "providers": [p.name for p in active_providers],
                }
            )
    finally:
        if owns_client:
            http_client.close()

    remaining_after = max(0, len(pending_slots) - len(selected_slots))
    summary: dict[str, object] = {
        "dry_run": dry_run,
        "scope": scope,
        "allow_cc_by": allow_cc_by,
        "total_slots_in_scope": len(all_slots),
        "skipped_already_processed": skipped_already_done,
        "processed_in_this_run": len(processed_records),
        "remaining_pending_in_scope": remaining_after if not dry_run else len(pending_slots),
        "run_status_counts": dict(sorted(run_status_counts.items())),
        "run_provider_counts": dict(sorted(run_provider_counts.items())),
        "checkpoint_total_records": len(store.records),
    }
    return summary


def build_arg_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(
        description="Fetch, strictly verify CC0/PD licenses, and stage media for BioVision."
    )
    parser.add_argument("--inventory-csv", type=Path, default=DEFAULT_INVENTORY_CSV)
    parser.add_argument("--source-db", type=Path, default=DEFAULT_SOURCE_DB)
    parser.add_argument("--staging-dir", type=Path, default=DEFAULT_STAGING_DIR)
    parser.add_argument(
        "--scope",
        choices=("species", "taxonomic", "all"),
        default="species",
        help="Process 1:1 species photos, 1:N shared taxonomic images, or all.",
    )
    parser.add_argument(
        "--species-limit",
        type=int,
        default=None,
        help="Maximum number of species (both imagem + im_morfologia) to process in this batch.",
    )
    parser.add_argument(
        "--batch-size",
        type=int,
        default=None,
        help="Maximum number of individual image slots to process in this batch.",
    )
    parser.add_argument("--offset", type=int, default=0, help="Skip N pending slots before slicing.")
    parser.add_argument(
        "--species",
        nargs="+",
        default=None,
        help="Filter specific scientific names (e.g. --species 'Aburria jacutinga').",
    )
    parser.add_argument(
        "--resume",
        action="store_true",
        help="Skip slots already recorded in staging/checkpoint.jsonl.",
    )
    parser.add_argument(
        "--retry-manual-review",
        action="store_true",
        help="When resuming, re-attempt slots previously marked manual_review_needed.",
    )
    parser.add_argument(
        "--allow-cc-by",
        action="store_true",
        help="Allow pure CC-BY fallback ONLY if no CC0/Public Domain candidate is found.",
    )
    parser.add_argument(
        "--fill-missing",
        action="store_true",
        help="Opt-in: also search images for the 15 species slots currently NULL/empty in the DB.",
    )
    parser.add_argument(
        "--skip-fonte-localizada",
        action="store_true",
        help="Preserve the 28 WikiAves fonte_localizada entries instead of replacing them with CC0.",
    )
    parser.add_argument(
        "--preserve-list",
        type=Path,
        default=None,
        help="Optional text file with URLs or slot_keys (one per line) to preserve untouched.",
    )
    parser.add_argument(
        "--providers",
        nargs="+",
        choices=tuple(PROVIDER_REGISTRY.keys()),
        default=["inaturalist", "wikimedia", "gbif"],
        help="Ordered list of official API providers to query.",
    )
    parser.add_argument("--min-width", type=int, default=DEFAULT_MIN_WIDTH)
    parser.add_argument("--min-height", type=int, default=DEFAULT_MIN_HEIGHT)
    parser.add_argument("--min-long-edge", type=int, default=DEFAULT_MIN_LONG_EDGE)
    parser.add_argument("--user-agent", type=str, default=DEFAULT_USER_AGENT)
    parser.add_argument(
        "--dry-run",
        action="store_true",
        help="Query APIs and verify candidate licenses without downloading images or mutating checkpoint.",
    )
    parser.add_argument("--verbose", action="store_true")
    return parser


def main(argv: Sequence[str] | None = None) -> int:
    parser = build_arg_parser()
    args = parser.parse_args(argv)
    logging.basicConfig(
        level=logging.DEBUG if args.verbose else logging.INFO,
        format="%(asctime)s %(levelname)s %(message)s",
    )
    summary = run_fetch(
        inventory_csv=args.inventory_csv,
        source_db=args.source_db,
        staging_dir=args.staging_dir,
        scope=args.scope,
        species_limit=args.species_limit,
        batch_size=args.batch_size,
        offset=args.offset,
        species_filter=set(args.species) if args.species else None,
        resume=args.resume,
        retry_manual_review=args.retry_manual_review,
        allow_cc_by=args.allow_cc_by,
        fill_missing=args.fill_missing,
        skip_fonte_localizada=args.skip_fonte_localizada,
        preserve_list_path=args.preserve_list,
        provider_names=args.providers,
        min_width=args.min_width,
        min_height=args.min_height,
        min_long_edge=args.min_long_edge,
        user_agent=args.user_agent,
        dry_run=args.dry_run,
    )
    print(json.dumps(summary, ensure_ascii=False, indent=2))
    return 0


if __name__ == "__main__":
    sys.exit(main())
