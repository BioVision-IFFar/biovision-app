"""Unit tests for checkpoint/resume, distinct species pairs, and dry-run behavior."""

from __future__ import annotations

import tempfile
import unittest
from pathlib import Path

from scripts.cc0_pipeline.checkpoint import CheckpointStore
from scripts.cc0_pipeline.config import (
    DEFAULT_INVENTORY_CSV,
    DEFAULT_SOURCE_DB,
    STATUS_MANUAL_REVIEW,
    STATUS_VERIFIED_CC0,
)
from scripts.cc0_pipeline.fetch_cc0_media import run_fetch
from scripts.cc0_pipeline.licenses import normalize_license
from scripts.cc0_pipeline.models import AuditRecord, InventorySlot, MediaCandidate
from scripts.cc0_pipeline.providers.base import MediaProvider
from scripts.cc0_pipeline.tests.test_validator import _FakeResponse, make_patterned_image


class _StubClient:
    def __init__(self, images_by_url: dict[str, bytes]) -> None:
        self.images_by_url = images_by_url

    def get(self, url: str, **kwargs):
        return _FakeResponse(self.images_by_url[url], "image/jpeg")

    def close(self) -> None:
        pass


class _StubProvider(MediaProvider):
    name = "inaturalist"

    def __init__(self, candidates_by_species: dict[str, list[MediaCandidate]]) -> None:
        self.candidates_by_species = candidates_by_species

    def search(self, slot: InventorySlot, *, allow_cc_by: bool = False, limit: int = 20):
        return list(self.candidates_by_species.get(slot.species, []))


class TestCheckpointAndFetch(unittest.TestCase):
    def test_checkpoint_recovers_from_truncated_line(self) -> None:
        with tempfile.TemporaryDirectory() as tmpdir:
            tmp = Path(tmpdir)
            cp = tmp / "checkpoint.jsonl"
            mf = tmp / "manifest.json"
            store = CheckpointStore(cp, mf)
            rec = AuditRecord(
                slot_key="species|Aburria jacutinga|imagem",
                scope="species",
                species="Aburria jacutinga",
                field="imagem",
                status=STATUS_VERIFIED_CC0,
                collected_at="2026-12-27T00:00:00Z",
                file_sha256="a" * 64,
            )
            store.append(rec)
            # Append a corrupted partial JSON line simulating a crash.
            with cp.open("a", encoding="utf-8") as stream:
                stream.write('{"slot_key": "broken')

            reloaded = CheckpointStore(cp, mf)
            reloaded.load()
            self.assertIn("species|Aburria jacutinga|imagem", reloaded.records)
            self.assertEqual(len(reloaded.records), 1)

    def test_fetch_assigns_two_distinct_images_and_resumes_cleanly(self) -> None:
        cc0 = normalize_license("cc0")
        assert cc0 is not None
        img1 = make_patterned_image(640, 480, "JPEG", seed=11)
        img2 = make_patterned_image(640, 480, "JPEG", seed=22)

        client = _StubClient(
            {
                "https://cdn.test/jacutinga_1.jpg": img1,
                "https://cdn.test/jacutinga_2.jpg": img2,
            }
        )
        provider = _StubProvider(
            {
                "Aburria jacutinga": [
                    MediaCandidate(
                        provider="inaturalist",
                        source_url="https://inat.test/obs/1",
                        media_url="https://cdn.test/jacutinga_1.jpg",
                        fallback_media_url="https://cdn.test/jacutinga_1.jpg",
                        author="Autor 1",
                        license=cc0,
                        resolved_scientific_name="Aburria jacutinga",
                        source_record_id="inat:1:1",
                    ),
                    MediaCandidate(
                        provider="inaturalist",
                        source_url="https://inat.test/obs/2",
                        media_url="https://cdn.test/jacutinga_2.jpg",
                        fallback_media_url="https://cdn.test/jacutinga_2.jpg",
                        author="Autor 2",
                        license=cc0,
                        resolved_scientific_name="Aburria jacutinga",
                        source_record_id="inat:2:2",
                    ),
                ],
                "Accipiter bicolor": [],  # Triggers manual_review_needed
            }
        )

        with tempfile.TemporaryDirectory() as tmpdir:
            staging = Path(tmpdir)

            # 1. Dry-run must not write checkpoint or images.
            dry_summary = run_fetch(
                inventory_csv=DEFAULT_INVENTORY_CSV,
                source_db=DEFAULT_SOURCE_DB,
                staging_dir=staging,
                species_limit=1,
                dry_run=True,
                client=client,
                providers=[provider],
            )
            self.assertTrue(dry_summary["dry_run"])
            self.assertEqual(dry_summary["processed_in_this_run"], 2)
            self.assertFalse((staging / "checkpoint.jsonl").exists())

            # 2. Real run for 2 species (4 slots): 2 verified_cc0 + 2 manual_review_needed.
            summary = run_fetch(
                inventory_csv=DEFAULT_INVENTORY_CSV,
                source_db=DEFAULT_SOURCE_DB,
                staging_dir=staging,
                species_limit=2,
                resume=True,
                client=client,
                providers=[provider],
            )
            self.assertEqual(summary["processed_in_this_run"], 4)
            self.assertEqual(
                summary["run_status_counts"],
                {STATUS_MANUAL_REVIEW: 2, STATUS_VERIFIED_CC0: 2},
            )

            store = CheckpointStore(staging / "checkpoint.jsonl", staging / "manifest.json")
            store.load()
            r1 = store.records["species|Aburria jacutinga|imagem"]
            r2 = store.records["species|Aburria jacutinga|im_morfologia"]
            self.assertNotEqual(r1.file_sha256, r2.file_sha256)
            self.assertNotEqual(r1.source_url, r2.source_url)

            # 3. Resuming for the same 2 species skips all 4 already-processed slots.
            resume_summary = run_fetch(
                inventory_csv=DEFAULT_INVENTORY_CSV,
                source_db=DEFAULT_SOURCE_DB,
                staging_dir=staging,
                species_filter={"Aburria jacutinga", "Accipiter bicolor"},
                resume=True,
                client=client,
                providers=[provider],
            )
            self.assertEqual(resume_summary["processed_in_this_run"], 0)
            self.assertEqual(resume_summary["skipped_already_processed"], 4)


if __name__ == "__main__":
    unittest.main()
