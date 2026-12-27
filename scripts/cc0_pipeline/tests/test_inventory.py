"""Unit tests for inventory classification and preservation logic."""

from __future__ import annotations

import csv
import tempfile
import unittest
from pathlib import Path

from scripts.cc0_pipeline.config import DEFAULT_INVENTORY_CSV, DEFAULT_SOURCE_DB
from scripts.cc0_pipeline.inventory import filter_slots, load_inventory_slots


class TestInventory(unittest.TestCase):
    def test_real_inventory_separates_species_and_taxonomic_slots(self) -> None:
        species_slots = load_inventory_slots(
            DEFAULT_INVENTORY_CSV, DEFAULT_SOURCE_DB, scope="species"
        )
        taxonomic_slots = load_inventory_slots(
            DEFAULT_INVENTORY_CSV, DEFAULT_SOURCE_DB, scope="taxonomic"
        )
        all_slots = load_inventory_slots(
            DEFAULT_INVENTORY_CSV, DEFAULT_SOURCE_DB, scope="all"
        )

        self.assertEqual(len(species_slots), 1737)
        self.assertEqual(len(taxonomic_slots), 15)
        self.assertEqual(len(all_slots), 1752)

        self.assertTrue(all(s.scope == "species" and s.occurrences == 1 for s in species_slots))
        self.assertTrue(all(s.scope == "taxonomic" for s in taxonomic_slots))
        self.assertEqual(sum(1 for s in species_slots if s.should_preserve), 0)

    def test_skip_fonte_localizada_preserves_28_wikiaves_entries(self) -> None:
        slots = load_inventory_slots(
            DEFAULT_INVENTORY_CSV,
            DEFAULT_SOURCE_DB,
            scope="species",
            skip_fonte_localizada=True,
        )
        preserved = [s for s in slots if s.should_preserve]
        self.assertEqual(len(preserved), 28)
        self.assertTrue(all(s.original_status == "fonte_localizada" for s in preserved))

    def test_fill_missing_adds_15_empty_db_slots(self) -> None:
        slots = load_inventory_slots(
            DEFAULT_INVENTORY_CSV,
            DEFAULT_SOURCE_DB,
            scope="species",
            include_missing_db_slots=True,
        )
        missing = [s for s in slots if s.is_missing_in_db]
        self.assertEqual(len(missing), 15)
        self.assertEqual(len(slots), 1737 + 15)

    def test_preserves_verified_own_photos_and_preserve_list(self) -> None:
        with tempfile.TemporaryDirectory() as tmpdir:
            tmp = Path(tmpdir)
            csv_path = tmp / "inv.csv"
            preserve_path = tmp / "preserve.txt"
            preserve_path.write_text("https://example.com/keep.jpg\n", encoding="utf-8")

            headers = [
                "image_id", "public_url", "occurrences", "fields", "species",
                "existing_credit", "source_type", "source_url_candidate",
                "author_from_source_page", "file_author_confirmed",
                "file_identity_confirmed", "license_id", "license_url",
                "file_sha256", "changes", "permission_evidence", "verified_at", "status",
            ]
            rows = [
                {
                    "image_id": "1",
                    "public_url": "https://example.com/verified.jpg",
                    "occurrences": "1",
                    "fields": "imagem",
                    "species": "Aburria jacutinga",
                    "existing_credit": "Autor",
                    "source_type": "inaturalist",
                    "source_url_candidate": "https://inaturalist.org/observations/1",
                    "author_from_source_page": "Autor",
                    "file_author_confirmed": "true",
                    "file_identity_confirmed": "true",
                    "license_id": "CC0-1.0",
                    "license_url": "https://creativecommons.org/publicdomain/zero/1.0/",
                    "file_sha256": "abc",
                    "changes": "",
                    "permission_evidence": "ok",
                    "verified_at": "2026-01-01",
                    "status": "direitos_verificados",
                },
                {
                    "image_id": "2",
                    "public_url": "https://example.com/own.jpg",
                    "occurrences": "1",
                    "fields": "im_morfologia",
                    "species": "Aburria jacutinga",
                    "existing_credit": "Equipe BioVision",
                    "source_type": "own_photo",
                    "source_url_candidate": "",
                    "author_from_source_page": "Equipe",
                    "file_author_confirmed": "true",
                    "file_identity_confirmed": "false",
                    "license_id": "",
                    "license_url": "",
                    "file_sha256": "",
                    "changes": "",
                    "permission_evidence": "",
                    "verified_at": "",
                    "status": "pendente",
                },
                {
                    "image_id": "3",
                    "public_url": "https://example.com/keep.jpg",
                    "occurrences": "1",
                    "fields": "imagem",
                    "species": "Accipiter bicolor",
                    "existing_credit": "",
                    "source_type": "not_identified",
                    "source_url_candidate": "",
                    "author_from_source_page": "",
                    "file_author_confirmed": "false",
                    "file_identity_confirmed": "false",
                    "license_id": "",
                    "license_url": "",
                    "file_sha256": "",
                    "changes": "",
                    "permission_evidence": "",
                    "verified_at": "",
                    "status": "pendente",
                },
                {
                    "image_id": "4",
                    "public_url": "https://example.com/replace.jpg",
                    "occurrences": "1",
                    "fields": "im_morfologia",
                    "species": "Accipiter bicolor",
                    "existing_credit": "",
                    "source_type": "not_identified",
                    "source_url_candidate": "",
                    "author_from_source_page": "",
                    "file_author_confirmed": "false",
                    "file_identity_confirmed": "false",
                    "license_id": "",
                    "license_url": "",
                    "file_sha256": "",
                    "changes": "",
                    "permission_evidence": "",
                    "verified_at": "",
                    "status": "pendente",
                },
            ]
            with csv_path.open("w", encoding="utf-8", newline="") as stream:
                writer = csv.DictWriter(stream, fieldnames=headers)
                writer.writeheader()
                writer.writerows(rows)

            slots = load_inventory_slots(
                csv_path,
                DEFAULT_SOURCE_DB,
                scope="species",
                preserve_list_path=preserve_path,
            )
            by_url = {s.original_url: s for s in slots}
            self.assertTrue(by_url["https://example.com/verified.jpg"].should_preserve)
            self.assertTrue(by_url["https://example.com/own.jpg"].should_preserve)
            self.assertTrue(by_url["https://example.com/keep.jpg"].should_preserve)
            self.assertFalse(by_url["https://example.com/replace.jpg"].should_preserve)

    def test_filter_slots_species_limit_keeps_pairs(self) -> None:
        slots = load_inventory_slots(DEFAULT_INVENTORY_CSV, DEFAULT_SOURCE_DB, scope="species")
        subset = filter_slots(slots, species_limit=10)
        distinct_species = {s.species for s in subset}
        self.assertEqual(len(distinct_species), 10)
        self.assertEqual(len(subset), 20)


if __name__ == "__main__":
    unittest.main()
