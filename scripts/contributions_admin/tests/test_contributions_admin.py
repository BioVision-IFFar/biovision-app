"""Offline unit tests for review_cli.py and sync_approved_inventory.py."""

from __future__ import annotations

import csv
import hashlib
import io
import json
import sys
import tempfile
import unittest
from contextlib import redirect_stderr, redirect_stdout
from pathlib import Path
from typing import Any
from unittest.mock import MagicMock

# Ensure repository root is importable when discovered via `python -m unittest discover -s scripts/contributions_admin/tests`
REPO_ROOT = Path(__file__).resolve().parents[3]
if str(REPO_ROOT) not in sys.path:
    sys.path.insert(0, str(REPO_ROOT))

from scripts.contributions_admin import review_cli, sync_approved_inventory  # noqa: E402


def _make_mock_response(
    status_code: int = 200,
    *,
    json_data: Any = None,
    content: bytes = b"",
    headers: dict[str, str] | None = None,
) -> MagicMock:
    resp = MagicMock()
    resp.status_code = status_code
    resp.headers = headers or {}
    if json_data is not None:
        resp.json.return_value = json_data
        raw = json.dumps(json_data).encode("utf-8")
        resp.content = raw
        resp.text = raw.decode("utf-8")
    else:
        resp.content = content
        resp.text = content.decode("utf-8", errors="replace")
        resp.json.side_effect = ValueError("not json")
    return resp


class ReviewCliTests(unittest.TestCase):
    def setUp(self) -> None:
        self.env = {
            "BIOVISION_CONTRIBUTIONS_API_URL": "https://contributions.biovision.example",
            "BIOVISION_ADMIN_TOKEN": "super-secret-unit-test-token-value",
        }

    def test_missing_env_vars_and_insecure_url_are_rejected(self) -> None:
        with self.assertRaises(review_cli.AdminCliError):
            review_cli.load_env_config({})

        with self.assertRaises(review_cli.AdminCliError):
            review_cli.load_env_config(
                {
                    "BIOVISION_CONTRIBUTIONS_API_URL": "http://contributions.biovision.example",
                    "BIOVISION_ADMIN_TOKEN": "tok",
                }
            )

        with self.assertRaises(review_cli.AdminCliError):
            review_cli.load_env_config(
                {
                    "BIOVISION_CONTRIBUTIONS_API_URL": "https://contributions.biovision.example",
                    "BIOVISION_ADMIN_TOKEN": "   ",
                }
            )

    def test_list_contributions_and_approve_and_reject(self) -> None:
        session = MagicMock()
        cid = "contrib_11111111-2222-3333-4444-555555555555"

        session.get.return_value = _make_mock_response(
            200,
            json_data={
                "status": "pending_review",
                "count": 1,
                "items": [
                    {
                        "submissionId": cid,
                        "speciesScientificName": "Ramphastos toco",
                        "imageSlot": "imagem",
                        "authorName": "Ana Souza",
                        "licenseId": "CC-BY-4.0",
                        "receivedAt": "2026-12-27T12:00:00Z",
                    }
                ],
            },
        )
        out = io.StringIO()
        with redirect_stdout(out):
            rc = review_cli.main(
                ["list-contributions", "--status", "pending_review"],
                environ=self.env,
                session=session,
            )
        self.assertEqual(rc, 0)
        self.assertIn(cid, out.getvalue())
        self.assertIn("CC-BY-4.0", out.getvalue())
        _, kwargs = session.get.call_args
        self.assertEqual(kwargs["headers"]["Authorization"], f"Bearer {self.env['BIOVISION_ADMIN_TOKEN']}")
        self.assertEqual(kwargs["params"], {"status": "pending_review"})

        # Approve contribution
        session.post.return_value = _make_mock_response(
            200,
            json_data={"submissionId": cid, "status": "approved", "imageUrl": "https://example.org/img.jpg"},
        )
        out = io.StringIO()
        with redirect_stdout(out):
            rc = review_cli.main(
                [
                    "--json",
                    "approve-contribution",
                    cid,
                    "--reviewed-by",
                    "Curador Teste",
                    "--note",
                    "Aprovada após conferência.",
                ],
                environ=self.env,
                session=session,
            )
        self.assertEqual(rc, 0)
        parsed = json.loads(out.getvalue())
        self.assertEqual(parsed["status"], "approved")
        called_url = session.post.call_args.args[0]
        self.assertTrue(called_url.endswith(f"/v1/admin/contributions/{cid}/approve"))
        self.assertEqual(
            session.post.call_args.kwargs["json"],
            {"reviewedBy": "Curador Teste", "reviewNote": "Aprovada após conferência."},
        )

        # Reject contribution
        session.post.return_value = _make_mock_response(
            200,
            json_data={"submissionId": cid, "status": "rejected"},
        )
        out = io.StringIO()
        with redirect_stdout(out):
            rc = review_cli.main(
                [
                    "--json",
                    "reject-contribution",
                    cid,
                    "--reviewed-by",
                    "Curador Teste",
                    "--note",
                    "Baixa nitidez.",
                ],
                environ=self.env,
                session=session,
            )
        self.assertEqual(rc, 0)
        self.assertEqual(json.loads(out.getvalue())["status"], "rejected")

    def test_download_media_verifies_sha256_and_detects_mismatch(self) -> None:
        cid = "contrib_aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"
        sample_bytes = b"\xff\xd8\xff\xe0sample-jpeg-bytes"
        expected_sha = hashlib.sha256(sample_bytes).hexdigest()

        with tempfile.TemporaryDirectory() as tmpdir:
            dest = Path(tmpdir) / "review" / "sample.jpg"
            session = MagicMock()
            session.get.return_value = _make_mock_response(
                200,
                content=sample_bytes,
                headers={"Content-Type": "image/jpeg", "X-BioVision-SHA256": expected_sha},
            )
            out = io.StringIO()
            with redirect_stdout(out):
                rc = review_cli.main(
                    ["download-media", cid, "--output", str(dest)],
                    environ=self.env,
                    session=session,
                )
            self.assertEqual(rc, 0)
            self.assertTrue(dest.is_file())
            self.assertEqual(dest.read_bytes(), sample_bytes)
            self.assertIn(expected_sha, out.getvalue())

            # Mismatched checksum must fail and not overwrite file
            bad_dest = Path(tmpdir) / "bad.jpg"
            session.get.return_value = _make_mock_response(
                200,
                content=sample_bytes,
                headers={"Content-Type": "image/jpeg", "X-BioVision-SHA256": "0" * 64},
            )
            err = io.StringIO()
            with redirect_stderr(err):
                rc = review_cli.main(
                    ["download-media", cid, "--output", str(bad_dest)],
                    environ=self.env,
                    session=session,
                )
            self.assertEqual(rc, 1)
            self.assertFalse(bad_dest.exists())
            self.assertNotIn(self.env["BIOVISION_ADMIN_TOKEN"], err.getvalue())

    def test_reports_list_resolve_reject_and_http_error_does_not_leak_token(self) -> None:
        session = MagicMock()
        rid = "report_11111111-2222-3333-4444-555555555555"

        session.get.return_value = _make_mock_response(
            200,
            json_data={
                "status": "pending_review",
                "count": 1,
                "items": [
                    {
                        "reportId": rid,
                        "speciesScientificName": "Panthera onca",
                        "imageSlot": "imagem",
                        "reason": "missing_or_wrong_credit",
                        "imageUrl": "https://example.org/onca.jpg",
                    }
                ],
            },
        )
        out = io.StringIO()
        with redirect_stdout(out):
            rc = review_cli.main(["list-reports"], environ=self.env, session=session)
        self.assertEqual(rc, 0)
        self.assertIn(rid, out.getvalue())

        # Resolve report
        session.post.return_value = _make_mock_response(200, json_data={"reportId": rid, "status": "resolved"})
        out = io.StringIO()
        with redirect_stdout(out):
            rc = review_cli.main(
                ["--json", "resolve-report", rid, "--reviewed-by", "Curador", "--note", "Corrigido."],
                environ=self.env,
                session=session,
            )
        self.assertEqual(rc, 0)
        self.assertEqual(json.loads(out.getvalue())["status"], "resolved")

        # Reject report
        session.post.return_value = _make_mock_response(200, json_data={"reportId": rid, "status": "rejected"})
        out = io.StringIO()
        with redirect_stdout(out):
            rc = review_cli.main(
                ["--json", "reject-report", rid, "--reviewed-by", "Curador", "--note", "Improcedente."],
                environ=self.env,
                session=session,
            )
        self.assertEqual(rc, 0)
        self.assertEqual(json.loads(out.getvalue())["status"], "rejected")

        # HTTP 401 never leaks token
        session.get.return_value = _make_mock_response(
            401, json_data={"error": "unauthorized", "message": "Invalid Bearer token."}
        )
        err = io.StringIO()
        with redirect_stderr(err):
            rc = review_cli.main(["list-reports"], environ=self.env, session=session)
        self.assertEqual(rc, 1)
        self.assertIn("401", err.getvalue())
        self.assertNotIn(self.env["BIOVISION_ADMIN_TOKEN"], err.getvalue())


class SyncApprovedInventoryTests(unittest.TestCase):
    def _create_base_fixtures(self, tmp: Path) -> tuple[Path, Path]:
        inv_csv = tmp / "inventario.csv"
        credits_json = tmp / "creditos-runtime.json"

        existing_url = "https://biovision-images.example.test/especies886/Especie/Accipiter_striatus.jfif"
        existing_row = {
            "image_id": hashlib.sha256(existing_url.encode("utf-8")).hexdigest(),
            "public_url": existing_url,
            "occurrences": "1",
            "fields": "imagem",
            "species": "Accipiter striatus",
            "existing_credit": "Crédito existente preservado",
            "source_type": "WikiAves",
            "source_url_candidate": "https://www.wikiaves.com.br/361464",
            "author_from_source_page": "Dario Sanches",
            "file_author_confirmed": "false",
            "file_identity_confirmed": "false",
            "license_id": "",
            "license_url": "",
            "file_sha256": "",
            "changes": "",
            "permission_evidence": "",
            "verified_at": "",
            "status": "fonte_localizada",
        }
        with inv_csv.open("w", encoding="utf-8", newline="") as stream:
            writer = csv.DictWriter(
                stream,
                fieldnames=sync_approved_inventory.INVENTORY_CSV_HEADERS,
                quoting=csv.QUOTE_ALL,
            )
            writer.writeheader()
            writer.writerow(existing_row)

        credits_payload = {
            existing_url: {
                "credit": "Crédito existente preservado",
                "source": "https://www.wikiaves.com.br/361464",
                "authorCandidate": "Dario Sanches",
                "license": "",
                "licenseUrl": "",
                "changes": "",
                "status": "fonte_localizada",
                "identityConfirmed": False,
            }
        }
        credits_json.write_text(
            json.dumps(credits_payload, ensure_ascii=False, indent=2) + "\n",
            encoding="utf-8",
        )
        return inv_csv, credits_json

    def _sample_manifest(self) -> dict[str, Any]:
        return {
            "schemaVersion": 1,
            "updatedAt": "2026-12-27T15:00:00Z",
            "items": [
                {
                    "submissionId": "contrib_11111111-2222-3333-4444-555555555555",
                    "speciesScientificName": "Ramphastos toco",
                    "imageSlot": "imagem",
                    "imageUrl": "https://contributions.biovision.example/v1/approved-media/ramphastos_toco_imagem_contrib_11111111-2222-3333-4444-555555555555.jpg",
                    "authorName": "Maria Silva",
                    "authorSource": "https://example.org/maria-silva",
                    "imageTitle": "Tucano-toco no cerrado",
                    "licenseId": "CC-BY-4.0",
                    "licenseName": "Creative Commons Attribution 4.0 International",
                    "licenseUrl": "https://creativecommons.org/licenses/by/4.0/",
                    "approvedAt": "2026-12-27T15:00:00Z",
                    "fileSha256": "a" * 64,
                    "changes": "Nenhuma",
                },
                {
                    "submissionId": "contrib_66666666-7777-8888-9999-000000000000",
                    "speciesScientificName": "Panthera onca",
                    "imageSlot": "im_habitat",
                    "imageUrl": "https://contributions.biovision.example/v1/approved-media/panthera_onca_im_habitat_contrib_66666666-7777-8888-9999-000000000000.png",
                    "authorName": "João Pereira",
                    "authorSource": "@joao_campo",
                    "imageTitle": "",
                    "licenseId": "BIOVISION-PERMISSION",
                    "licenseName": "Autorização expressa para uso no BioVision",
                    "licenseUrl": "",
                    "approvedAt": "2026-12-27T15:05:00Z",
                    "fileSha256": "b" * 64,
                    "changes": "Recorte leve",
                },
            ],
        }

    def test_staging_output_dir_preserves_existing_and_records_exact_licenses(self) -> None:
        with tempfile.TemporaryDirectory() as tmpdir:
            tmp = Path(tmpdir)
            inv_csv, credits_json = self._create_base_fixtures(tmp)
            orig_csv_bytes = inv_csv.read_bytes()
            orig_json_bytes = credits_json.read_bytes()

            manifest_file = tmp / "approved-manifest.json"
            manifest_file.write_text(json.dumps(self._sample_manifest()), encoding="utf-8")
            staging_dir = tmp / "staging"

            out = io.StringIO()
            with redirect_stdout(out):
                rc = sync_approved_inventory.main(
                    [
                        "--manifest",
                        str(manifest_file),
                        "--inventory-csv",
                        str(inv_csv),
                        "--credits-json",
                        str(credits_json),
                        "--output-dir",
                        str(staging_dir),
                        "--json",
                    ]
                )
            self.assertEqual(rc, 0)
            summary = json.loads(out.getvalue())
            self.assertEqual(summary["manifestItems"], 2)
            self.assertEqual(summary["added"], 2)
            self.assertEqual(summary["totalCsvRows"], 3)
            self.assertEqual(summary["totalRuntimeCredits"], 3)

            # Original files untouched in --output-dir mode
            self.assertEqual(inv_csv.read_bytes(), orig_csv_bytes)
            self.assertEqual(credits_json.read_bytes(), orig_json_bytes)

            # Validate staged CSV
            staged_csv = staging_dir / "inventario.csv"
            with staged_csv.open("r", encoding="utf-8", newline="") as stream:
                rows = list(csv.DictReader(stream))
            self.assertEqual(len(rows), 3)
            self.assertEqual(rows[0]["species"], "Accipiter striatus")
            self.assertEqual(rows[0]["status"], "fonte_localizada")

            row1 = rows[1]
            self.assertEqual(row1["species"], "Ramphastos toco")
            self.assertEqual(row1["fields"], "imagem")
            self.assertEqual(row1["status"], "direitos_verificados")
            self.assertEqual(row1["file_author_confirmed"], "true")
            self.assertEqual(row1["file_identity_confirmed"], "true")
            self.assertEqual(row1["license_id"], "CC-BY-4.0")
            self.assertEqual(row1["license_url"], "https://creativecommons.org/licenses/by/4.0/")
            self.assertEqual(row1["author_from_source_page"], "Maria Silva")
            self.assertEqual(row1["source_url_candidate"], "https://example.org/maria-silva")
            self.assertEqual(row1["file_sha256"], "a" * 64)
            self.assertIn("declaracao_autor+aprovacao_admin", row1["permission_evidence"])
            self.assertIn("contrib_11111111-2222-3333-4444-555555555555", row1["permission_evidence"])

            row2 = rows[2]
            self.assertEqual(row2["license_id"], "BIOVISION-PERMISSION")
            self.assertEqual(row2["changes"], "Recorte leve")
            self.assertEqual(row2["file_sha256"], "b" * 64)

            # Validate staged runtime JSON
            staged_credits = json.loads((staging_dir / "creditos-runtime.json").read_text(encoding="utf-8"))
            self.assertEqual(len(staged_credits), 3)
            self.assertIn(
                "https://biovision-images.example.test/especies886/Especie/Accipiter_striatus.jfif",
                staged_credits,
            )
            url1 = row1["public_url"]
            entry1 = staged_credits[url1]
            self.assertEqual(entry1["status"], "direitos_verificados")
            self.assertTrue(entry1["identityConfirmed"])
            self.assertEqual(entry1["license"], "CC-BY-4.0")
            self.assertEqual(entry1["author"], "Maria Silva")
            self.assertEqual(entry1["authorCandidate"], "Maria Silva")
            self.assertEqual(entry1["source"], "https://example.org/maria-silva")
            self.assertEqual(entry1["file_sha256"], "a" * 64)
            self.assertIn("declaracao_autor+aprovacao_admin", entry1["permission_evidence"])
            self.assertEqual(entry1["audit"]["fileSha256"], "a" * 64)

    def test_in_place_mode_is_idempotent_and_supports_https_manifest_url(self) -> None:
        with tempfile.TemporaryDirectory() as tmpdir:
            tmp = Path(tmpdir)
            inv_csv, credits_json = self._create_base_fixtures(tmp)

            session = MagicMock()
            session.get.return_value = _make_mock_response(200, json_data=self._sample_manifest())

            manifest_url = "https://contributions.biovision.example/v1/approved-manifest.json"
            for expected_added, expected_updated in [(2, 0), (0, 2)]:
                out = io.StringIO()
                with redirect_stdout(out):
                    rc = sync_approved_inventory.main(
                        [
                            "--manifest",
                            manifest_url,
                            "--inventory-csv",
                            str(inv_csv),
                            "--credits-json",
                            str(credits_json),
                            "--in-place",
                            "--json",
                        ],
                        session=session,
                    )
                self.assertEqual(rc, 0)
                summary = json.loads(out.getvalue())
                self.assertEqual(summary["added"], expected_added)
                self.assertEqual(summary["updated"], expected_updated)
                self.assertEqual(summary["totalCsvRows"], 3)
                self.assertEqual(summary["totalRuntimeCredits"], 3)

    def test_rejects_missing_or_invalid_license_without_assuming_cc0(self) -> None:
        with tempfile.TemporaryDirectory() as tmpdir:
            tmp = Path(tmpdir)
            inv_csv, credits_json = self._create_base_fixtures(tmp)

            bad_manifest = self._sample_manifest()
            bad_manifest["items"][0]["licenseId"] = ""
            manifest_file = tmp / "bad-manifest.json"
            manifest_file.write_text(json.dumps(bad_manifest), encoding="utf-8")

            err = io.StringIO()
            with redirect_stderr(err):
                rc = sync_approved_inventory.main(
                    [
                        "--manifest",
                        str(manifest_file),
                        "--inventory-csv",
                        str(inv_csv),
                        "--credits-json",
                        str(credits_json),
                        "--output-dir",
                        str(tmp / "staging"),
                    ]
                )
            self.assertEqual(rc, 1)
            self.assertIn("licenseId", err.getvalue())
            self.assertFalse((tmp / "staging" / "inventario.csv").exists())

    def test_rejects_insecure_http_manifest_url(self) -> None:
        with self.assertRaises(sync_approved_inventory.ManifestSyncError):
            sync_approved_inventory.load_manifest("http://contributions.biovision.example/v1/approved-manifest.json")


if __name__ == "__main__":
    unittest.main()
