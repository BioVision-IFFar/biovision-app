"""Incremental JSONL checkpointing and consolidated manifest persistence."""

from __future__ import annotations

import json
from collections import Counter
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

from .config import VERIFIED_AUDIT_STATUSES
from .models import AuditRecord


def utc_now_iso() -> str:
    return datetime.now(timezone.utc).replace(microsecond=0).isoformat().replace("+00:00", "Z")


class CheckpointStore:
    """Append-only JSONL checkpoint log with atomic consolidated manifest snapshots."""

    def __init__(self, checkpoint_path: Path, manifest_path: Path) -> None:
        self.checkpoint_path = checkpoint_path
        self.manifest_path = manifest_path
        self.records: dict[str, AuditRecord] = {}

    def load(self) -> None:
        """Load existing checkpoint records (latest entry per slot_key wins)."""
        self.records.clear()
        if self.checkpoint_path.exists():
            with self.checkpoint_path.open("r", encoding="utf-8") as stream:
                for line_number, line in enumerate(stream, start=1):
                    stripped = line.strip()
                    if not stripped:
                        continue
                    try:
                        payload = json.loads(stripped)
                    except json.JSONDecodeError:
                        # Ignore a truncated final line caused by an abrupt crash.
                        continue
                    record = AuditRecord.from_dict(payload)
                    self.records[record.slot_key] = record
        elif self.manifest_path.exists():
            payload = json.loads(self.manifest_path.read_text(encoding="utf-8"))
            for item in payload.get("records", []):
                record = AuditRecord.from_dict(item)
                self.records[record.slot_key] = record

    def append(self, record: AuditRecord) -> None:
        """Persist a single audit record immediately to the JSONL checkpoint."""
        self.checkpoint_path.parent.mkdir(parents=True, exist_ok=True)
        with self.checkpoint_path.open("a", encoding="utf-8", newline="\n") as stream:
            stream.write(json.dumps(record.to_dict(), ensure_ascii=False) + "\n")
            stream.flush()
        self.records[record.slot_key] = record

    def write_manifest(self, metadata: dict[str, Any] | None = None) -> dict[str, Any]:
        """Atomically write the consolidated manifest.json snapshot."""
        self.manifest_path.parent.mkdir(parents=True, exist_ok=True)
        ordered = [self.records[k].to_dict() for k in sorted(self.records)]
        status_counts = Counter(r.status for r in self.records.values())
        provider_counts = Counter(r.source_api for r in self.records.values() if r.source_api)
        license_counts = Counter(r.license_id for r in self.records.values() if r.license_id)

        payload: dict[str, Any] = {
            "generated_at": utc_now_iso(),
            "total_records": len(ordered),
            "status_counts": dict(sorted(status_counts.items())),
            "provider_counts": dict(sorted(provider_counts.items())),
            "license_counts": dict(sorted(license_counts.items())),
            "metadata": metadata or {},
            "records": ordered,
        }
        tmp_path = self.manifest_path.with_suffix(".json.tmp")
        tmp_path.write_text(
            json.dumps(payload, ensure_ascii=False, indent=2) + "\n",
            encoding="utf-8",
        )
        tmp_path.replace(self.manifest_path)
        return payload

    def seen_hashes(self) -> dict[str, str]:
        """Return mapping of file_sha256 -> slot_key for all verified records."""
        result: dict[str, str] = {}
        for record in self.records.values():
            if record.status in VERIFIED_AUDIT_STATUSES and record.file_sha256:
                result[record.file_sha256] = record.slot_key
        return result

    def seen_source_urls_for_species(self, species: str) -> set[str]:
        """Return verified source_url and source_media_url already used for a species."""
        target = species.strip().lower()
        urls: set[str] = set()
        for record in self.records.values():
            if (
                record.scope == "species"
                and record.species.strip().lower() == target
                and record.status in VERIFIED_AUDIT_STATUSES
            ):
                if record.source_url:
                    urls.add(record.source_url)
                if record.source_media_url:
                    urls.add(record.source_media_url)
        return urls
