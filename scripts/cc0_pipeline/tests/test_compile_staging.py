"""Unit tests for staging compilation, Room DB integrity, and runtime credits JSON."""

from __future__ import annotations

import gzip
import json
import sqlite3
import tempfile
import unittest
from pathlib import Path

from scripts.cc0_pipeline.checkpoint import CheckpointStore
from scripts.cc0_pipeline.compile_staging import compile_staging_artifacts
from scripts.cc0_pipeline.config import (
    DEFAULT_INVENTORY_CSV,
    DEFAULT_PUBLIC_BASE_URL,
    DEFAULT_SOURCE_DB,
    EXPECTED_SPECIES_COUNT,
    ROOM_IDENTITY_HASH,
    ROOM_USER_VERSION,
    RUNTIME_STATUS_VERIFIED,
    STATUS_VERIFIED_CC0,
)
from scripts.cc0_pipeline.models import AuditRecord


class TestCompileStaging(unittest.TestCase):
    def _seed_checkpoint(self, staging: Path) -> None:
        store = CheckpointStore(staging / "checkpoint.jsonl", staging / "manifest.json")
        store.append(
            AuditRecord(
                slot_key="species|Accipiter striatus|imagem",
                scope="species",
                species="Accipiter striatus",
                field="imagem",
                status=STATUS_VERIFIED_CC0,
                collected_at="2026-12-27T14:10:00Z",
                resolved_scientific_name="Accipiter striatus",
                original_image_id="2457ac8ecd35528526217ab99c3785a15b7b3defd1da7a909cff92b30ceb8302",
                original_url="https://biovision-images.pedrohenriquetoazza.workers.dev/especies886/Especie/Accipiter_striatus.jfif",
                original_status="fonte_localizada",
                original_credit="SANCHES, D. (2009)...",
                author="Tester CC0",
                credit_text="Tester CC0 — iNaturalist (CC0-1.0)",
                license_id="CC0-1.0",
                license_url="https://creativecommons.org/publicdomain/zero/1.0/",
                source_api="inaturalist",
                source_url="https://www.inaturalist.org/observations/12345",
                source_media_url="https://inaturalist-open-data.amazonaws.com/photos/12345/large.jpg",
                source_record_id="inat:12345:12345",
                file_sha256="b" * 64,
                local_staging_path="media/species/Accipiter_striatus.jpg",
                width=1024,
                height=768,
                mime_type="image/jpeg",
                file_size_bytes=123456,
                changes="Nenhuma",
            )
        )
        store.write_manifest()

    def test_compile_r2_staging_preserves_room_integrity_and_app_compatibility(self) -> None:
        with tempfile.TemporaryDirectory() as tmpdir:
            staging = Path(tmpdir)
            self._seed_checkpoint(staging)

            report = compile_staging_artifacts(
                inventory_csv=DEFAULT_INVENTORY_CSV,
                source_db=DEFAULT_SOURCE_DB,
                staging_dir=staging,
                url_mode="r2-staging",
            )

            self.assertEqual(report["db_validation"]["integrity_check"], "ok")
            self.assertEqual(report["db_validation"]["room_identity_hash"], ROOM_IDENTITY_HASH)
            self.assertEqual(report["db_validation"]["user_version"], ROOM_USER_VERSION)
            self.assertEqual(report["db_validation"]["species_count"], EXPECTED_SPECIES_COUNT)
            self.assertEqual(report["db_validation"]["missing_credit_keys"], 0)
            self.assertEqual(report["r2_upload_files_count"], 1)

            # Verify DB row updated and old WikiAves caption replaced cleanly.
            stg_db = staging / "biovision_species.staging.db"
            conn = sqlite3.connect(stg_db)
            try:
                imagem, title = conn.execute(
                    "SELECT imagem, title_imagem FROM especie WHERE especie = ?",
                    ("Accipiter striatus",),
                ).fetchone()
            finally:
                conn.close()
            self.assertEqual(imagem, "/cc0/species/Accipiter_striatus.jpg")
            self.assertEqual(title, "Tester CC0 — iNaturalist (CC0-1.0)")

            # Verify credits_inventory.json matches PhotoCreditButton.kt schema.
            credits = json.loads((staging / "credits_inventory.json").read_text(encoding="utf-8"))
            expected_url = f"{DEFAULT_PUBLIC_BASE_URL}/cc0/species/Accipiter_striatus.jpg"
            self.assertIn(expected_url, credits)
            entry = credits[expected_url]
            self.assertEqual(entry["status"], RUNTIME_STATUS_VERIFIED)
            self.assertTrue(entry["identityConfirmed"])
            self.assertEqual(entry["license"], "CC0-1.0")
            self.assertEqual(entry["audit"]["fileSha256"], "b" * 64)

            # Verify gzipped catalog snapshot is readable and contains all 876 species.
            with gzip.open(staging / "species_catalog.staging.json.gz", "rt", encoding="utf-8") as gz:
                catalog = json.load(gz)
            self.assertEqual(catalog["species_count"], EXPECTED_SPECIES_COUNT)
            self.assertEqual(len(catalog["species"]), EXPECTED_SPECIES_COUNT)

    def test_compile_direct_source_mode_uses_https_media_url(self) -> None:
        with tempfile.TemporaryDirectory() as tmpdir:
            staging = Path(tmpdir)
            self._seed_checkpoint(staging)

            report = compile_staging_artifacts(
                inventory_csv=DEFAULT_INVENTORY_CSV,
                source_db=DEFAULT_SOURCE_DB,
                staging_dir=staging,
                url_mode="direct-source",
            )
            self.assertEqual(report["db_validation"]["missing_credit_keys"], 0)
            self.assertEqual(report["r2_upload_files_count"], 0)

            conn = sqlite3.connect(staging / "biovision_species.staging.db")
            try:
                (imagem,) = conn.execute(
                    "SELECT imagem FROM especie WHERE especie = ?",
                    ("Accipiter striatus",),
                ).fetchone()
            finally:
                conn.close()
            self.assertEqual(
                imagem,
                "https://inaturalist-open-data.amazonaws.com/photos/12345/large.jpg",
            )


if __name__ == "__main__":
    unittest.main()
