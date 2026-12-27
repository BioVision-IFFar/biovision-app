from __future__ import annotations

import gzip
import hashlib
import json
import re
import sqlite3
import unittest
import urllib.parse
from pathlib import Path


REPO_ROOT = Path(__file__).resolve().parents[3]
STAGING_DIR = REPO_ROOT / "scripts" / "cc0_pipeline" / "staging"
OFFICIAL_DB = REPO_ROOT / "mobile" / "android" / "app" / "src" / "main" / "assets" / "databases" / "biovision_species.db"
RUNTIME_CREDITS = REPO_ROOT / "politicas" / "app" / "Fotos" / "creditos-runtime.json"
IMAGE_COLUMNS = ("imagem", "im_morfologia", "im_habitat", "im_conservacao", "im_reino", "im_filo", "im_classe", "im_ordem")
BASE_URL = "https://biovision-images.pedrohenriquetoazza.workers.dev"


def to_full_url(value: str) -> str:
    raw = value.strip()
    if raw.lower().startswith(("http://", "https://")):
        return raw
    encoded_path = urllib.parse.quote(raw.lstrip("/"), safe="/-._~")
    return f"{BASE_URL}/{encoded_path}"


class TestRealStagingArtifacts(unittest.TestCase):
    def test_staging_sqlite_db_schema_and_room_integrity(self) -> None:
        staging_db = STAGING_DIR / "biovision_species.staging.db"
        self.assertTrue(staging_db.is_file(), f"Missing {staging_db}")
        self.assertTrue(OFFICIAL_DB.is_file(), f"Missing {OFFICIAL_DB}")

        with sqlite3.connect(OFFICIAL_DB) as src_conn, sqlite3.connect(staging_db) as stg_conn:
            self.assertEqual(stg_conn.execute("PRAGMA integrity_check").fetchone()[0], "ok")
            self.assertEqual(stg_conn.execute("PRAGMA user_version").fetchone()[0], 1)

            src_schema = src_conn.execute(
                "SELECT type, name, sql FROM sqlite_master WHERE sql IS NOT NULL ORDER BY type, name"
            ).fetchall()
            stg_schema = stg_conn.execute(
                "SELECT type, name, sql FROM sqlite_master WHERE sql IS NOT NULL ORDER BY type, name"
            ).fetchall()
            self.assertEqual(src_schema, stg_schema)

            src_hash = src_conn.execute("SELECT identity_hash FROM room_master_table LIMIT 1").fetchone()[0]
            stg_hash = stg_conn.execute("SELECT identity_hash FROM room_master_table LIMIT 1").fetchone()[0]
            self.assertEqual(src_hash, stg_hash)

            src_count = src_conn.execute("SELECT COUNT(*) FROM especie").fetchone()[0]
            stg_count = stg_conn.execute("SELECT COUNT(*) FROM especie").fetchone()[0]
            self.assertEqual(src_count, 876)
            self.assertEqual(stg_count, 876)

            rows = stg_conn.execute(f"SELECT {', '.join(IMAGE_COLUMNS)} FROM especie").fetchall()
            distinct_urls = {
                to_full_url(val)
                for row in rows
                for val in row
                if isinstance(val, str) and val.strip()
            }
            self.assertEqual(len(distinct_urls), 1752)
            cc0_urls = [u for u in distinct_urls if "/cc0/" in u]
            self.assertEqual(len(cc0_urls), 20)

    def test_staging_species_catalog_gzip_matches_sqlite_and_credits(self) -> None:
        catalog_gz = STAGING_DIR / "species_catalog.staging.json.gz"
        staging_db = STAGING_DIR / "biovision_species.staging.db"
        credits_path = STAGING_DIR / "credits_inventory.json"
        self.assertTrue(catalog_gz.is_file())

        with gzip.open(catalog_gz, "rt", encoding="utf-8") as fh:
            catalog = json.load(fh)

        self.assertEqual(catalog["url_mode"], "r2-staging")
        self.assertEqual(catalog["room_user_version"], 1)
        self.assertEqual(catalog["species_count"], 876)
        self.assertEqual(len(catalog["species"]), 876)

        credits = json.loads(credits_path.read_text(encoding="utf-8"))
        with sqlite3.connect(staging_db) as conn:
            conn.row_factory = sqlite3.Row
            db_rows = {row["especie"]: dict(row) for row in conn.execute("SELECT * FROM especie").fetchall()}

        self.assertEqual(len(db_rows), 876)
        for item in catalog["species"]:
            species_name = item["especie"]
            self.assertIn(species_name, db_rows)
            for col in ("imagem", "im_morfologia"):
                db_val = (db_rows[species_name][col] or "").strip()
                gz_val = (item.get(col) or "").strip()
                self.assertEqual(db_val, gz_val)
                if gz_val:
                    self.assertIn(to_full_url(gz_val), credits)

    def test_staging_credits_inventory_integrity_and_no_false_legacy_verification(self) -> None:
        credits = json.loads((STAGING_DIR / "credits_inventory.json").read_text(encoding="utf-8"))
        runtime_credits = json.loads(RUNTIME_CREDITS.read_text(encoding="utf-8"))
        self.assertEqual(len(credits), 1752)
        self.assertEqual(len(runtime_credits), 1752)

        cc0_items = {k: v for k, v in credits.items() if "/cc0/" in k}
        legacy_items = {k: v for k, v in credits.items() if "/cc0/" not in k}
        self.assertEqual(len(cc0_items), 20)
        self.assertEqual(len(legacy_items), 1732)

        sha256_re = re.compile(r"^[0-9a-f]{64}$")
        for url, row in cc0_items.items():
            self.assertEqual(row["status"], "direitos_verificados")
            self.assertTrue(row["identityConfirmed"])
            self.assertEqual(row["license"], "CC0-1.0")
            self.assertTrue(row["licenseUrl"].startswith("https://"))
            self.assertTrue(row["source"].startswith("https://"))
            audit = row.get("audit")
            self.assertIsInstance(audit, dict, f"Missing audit block for {url}")
            self.assertEqual(audit["auditStatus"], "verified_cc0")
            self.assertIn(audit["sourceApi"], {"inaturalist", "gbif", "wikimedia"})
            self.assertTrue(audit["collectedAt"])
            self.assertRegex(audit["fileSha256"], sha256_re)

            # Verify local staged file matches recorded SHA-256
            local_media = STAGING_DIR / audit["localStagingPath"]
            self.assertTrue(local_media.is_file(), f"Missing staged media file {local_media}")
            actual_sha = hashlib.sha256(local_media.read_bytes()).hexdigest()
            self.assertEqual(actual_sha, audit["fileSha256"])

        # Legacy URLs must never be falsely promoted to direitos_verificados
        for url, row in legacy_items.items():
            self.assertNotEqual(row.get("status"), "direitos_verificados", f"Legacy URL falsely verified: {url}")
            self.assertFalse(row.get("identityConfirmed"), f"Legacy URL identityConfirmed=True: {url}")
            if url in runtime_credits:
                self.assertEqual(row.get("status"), runtime_credits[url].get("status"))


if __name__ == "__main__":
    unittest.main()
