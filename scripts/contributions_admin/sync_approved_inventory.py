#!/usr/bin/env python3
"""Synchronize approved BioVision image contributions into the credits inventory.

Reads an `approved-manifest.json` (local file path or HTTPS URL) generated ONLY
by administrative approvals in the Contributions Worker, and updates the existing
`inventario.csv` and `creditos-runtime.json` format while preserving 100% of
existing entries.

Supports:
  - `--output-dir <dir>` for safe staging (recommended default workflow)
  - `--in-place` explicit flag for atomic in-place updates
"""

from __future__ import annotations

import argparse
import csv
import hashlib
import json
import re
import sys
from pathlib import Path
from typing import Any, Sequence
from urllib.parse import urlparse

import requests

ALLOWED_LICENSE_IDS = frozenset(
    {
        "CC-BY-4.0",
        "CC-BY-SA-4.0",
        "CC0-1.0",
        "BIOVISION-PERMISSION",
    }
)

ALLOWED_CONTRIBUTION_SLOTS = frozenset(
    {
        "imagem",
        "im_morfologia",
        "im_habitat",
        "im_conservacao",
    }
)

SHA256_HEX_RE = re.compile(r"^[0-9a-f]{64}$")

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

RUNTIME_STATUS_VERIFIED = "direitos_verificados"
DEFAULT_INVENTORY_CSV = Path("politicas/app/Fotos/inventario.csv")
DEFAULT_CREDITS_JSON = Path("politicas/app/Fotos/creditos-runtime.json")


class ManifestSyncError(ValueError):
    """Raised when the manifest or inventory inputs fail validation."""


def _is_url(value: str) -> bool:
    parsed = urlparse(value)
    return parsed.scheme in {"http", "https"} and bool(parsed.netloc)


def load_manifest(
    manifest_source: str,
    *,
    session: requests.Session | None = None,
    allow_insecure_local: bool = False,
    timeout: float = 30.0,
) -> dict[str, Any]:
    """Load approved-manifest.json from a local file path or HTTPS URL."""
    if _is_url(manifest_source):
        parsed = urlparse(manifest_source)
        if parsed.scheme != "https":
            if not (allow_insecure_local and parsed.hostname in {"localhost", "127.0.0.1"}):
                raise ManifestSyncError(
                    f"URL do manifesto deve usar https:// (recebido: {manifest_source!r})."
                )
        http = session or requests.Session()
        resp = http.get(
            manifest_source,
            headers={"Accept": "application/json", "User-Agent": "BioVision-Inventory-Sync/1.0"},
            timeout=timeout,
        )
        if resp.status_code >= 400:
            raise ManifestSyncError(
                f"Falha ao baixar manifesto ({resp.status_code}): {manifest_source}"
            )
        try:
            data = resp.json()
        except ValueError as exc:
            raise ManifestSyncError("Manifesto remoto não contém JSON válido.") from exc
    else:
        path = Path(manifest_source)
        if not path.is_file():
            raise ManifestSyncError(f"Arquivo de manifesto não encontrado: {path}")
        try:
            data = json.loads(path.read_text(encoding="utf-8-sig"))
        except json.JSONDecodeError as exc:
            raise ManifestSyncError(f"Manifesto local inválido ({path}): {exc}") from exc

    if not isinstance(data, dict):
        raise ManifestSyncError("Manifesto deve ser um objeto JSON.")
    if data.get("schemaVersion") != 1:
        raise ManifestSyncError(
            f"schemaVersion não suportada no manifesto: {data.get('schemaVersion')!r}"
        )
    items = data.get("items")
    if not isinstance(items, list):
        raise ManifestSyncError("Campo 'items' do manifesto deve ser uma lista.")
    return data


def validate_manifest_item(item: Any, index: int) -> dict[str, str]:
    """Validate a single approved manifest item strictly (never assuming CC0)."""
    if not isinstance(item, dict):
        raise ManifestSyncError(f"Item #{index} do manifesto não é um objeto JSON.")

    def _req_str(field: str) -> str:
        val = item.get(field)
        if not isinstance(val, str) or not val.strip():
            raise ManifestSyncError(f"Item #{index}: campo obrigatório ausente ou vazio: {field!r}")
        return val.strip()

    def _opt_str(field: str) -> str:
        val = item.get(field)
        if val is None:
            return ""
        if not isinstance(val, str):
            raise ManifestSyncError(f"Item #{index}: campo {field!r} deve ser string.")
        return val.strip()

    submission_id = _req_str("submissionId")
    species = _req_str("speciesScientificName")
    image_slot = _req_str("imageSlot")
    if image_slot not in ALLOWED_CONTRIBUTION_SLOTS:
        raise ManifestSyncError(f"Item #{index} ({submission_id}): imageSlot inválido: {image_slot!r}")

    image_url = _req_str("imageUrl")
    parsed_img = urlparse(image_url)
    if parsed_img.scheme != "https" or not parsed_img.netloc:
        raise ManifestSyncError(
            f"Item #{index} ({submission_id}): imageUrl deve ser HTTPS válido: {image_url!r}"
        )

    author_name = _req_str("authorName")
    author_source = _opt_str("authorSource")
    if author_source.lower().startswith("http://"):
        raise ManifestSyncError(
            f"Item #{index} ({submission_id}): authorSource não pode usar http:// inseguro."
        )

    image_title = _opt_str("imageTitle")
    license_id = _req_str("licenseId")
    if license_id not in ALLOWED_LICENSE_IDS:
        raise ManifestSyncError(
            f"Item #{index} ({submission_id}): licenseId inválido ou não permitido: {license_id!r}. "
            "Nunca assuma CC0 automaticamente."
        )

    license_name = _opt_str("licenseName") or license_id
    license_url = _opt_str("licenseUrl")
    if license_url:
        parsed_lic = urlparse(license_url)
        if parsed_lic.scheme != "https" or not parsed_lic.netloc:
            raise ManifestSyncError(
                f"Item #{index} ({submission_id}): licenseUrl deve ser vazio ou HTTPS válido."
            )

    approved_at = _req_str("approvedAt")
    file_sha256 = _req_str("fileSha256").lower()
    if not SHA256_HEX_RE.match(file_sha256):
        raise ManifestSyncError(
            f"Item #{index} ({submission_id}): fileSha256 inválido (esperado 64 hex chars)."
        )

    changes = _opt_str("changes") or "Nenhuma"

    return {
        "submissionId": submission_id,
        "speciesScientificName": species,
        "imageSlot": image_slot,
        "imageUrl": image_url,
        "authorName": author_name,
        "authorSource": author_source,
        "imageTitle": image_title,
        "licenseId": license_id,
        "licenseName": license_name,
        "licenseUrl": license_url,
        "approvedAt": approved_at,
        "fileSha256": file_sha256,
        "changes": changes,
    }


def format_credit_text(item: dict[str, str]) -> str:
    """Build deterministic attribution text from author, title, and exact chosen license."""
    license_label = item["licenseId"]
    if item["imageTitle"]:
        return f"{item['imageTitle']} — {item['authorName']} ({license_label})"
    return f"{item['authorName']} ({license_label})"


def build_permission_evidence(item: dict[str, str]) -> str:
    """Reference both the author's rights declaration and administrative approval."""
    return (
        f"declaracao_autor+aprovacao_admin:"
        f"{item['submissionId']}@{item['approvedAt']}"
    )


def _atomic_write_text(path: Path, text: str) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    tmp_path = path.with_suffix(path.suffix + ".tmp")
    tmp_path.write_text(text, encoding="utf-8", newline="")
    tmp_path.replace(path)


def _atomic_write_csv(path: Path, rows: list[dict[str, str]]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    tmp_path = path.with_suffix(path.suffix + ".tmp")
    with tmp_path.open("w", encoding="utf-8", newline="") as stream:
        writer = csv.DictWriter(stream, fieldnames=INVENTORY_CSV_HEADERS, quoting=csv.QUOTE_ALL)
        writer.writeheader()
        for row in rows:
            writer.writerow({col: row.get(col, "") for col in INVENTORY_CSV_HEADERS})
    tmp_path.replace(path)


def sync_inventory(
    *,
    manifest: dict[str, Any],
    inventory_csv: Path,
    credits_json: Path,
    dest_inventory_csv: Path,
    dest_credits_json: Path,
) -> dict[str, Any]:
    """Merge approved manifest items into inventario.csv and creditos-runtime.json.

    Preserves 100% of existing rows/keys and writes updated outputs atomically.
    """
    if not inventory_csv.is_file():
        raise ManifestSyncError(f"Arquivo inventario.csv não encontrado: {inventory_csv}")
    if not credits_json.is_file():
        raise ManifestSyncError(f"Arquivo creditos-runtime.json não encontrado: {credits_json}")

    validated_items = [
        validate_manifest_item(raw_item, idx)
        for idx, raw_item in enumerate(manifest.get("items", []))
    ]

    # Load existing CSV preserving exact order and every existing row.
    existing_rows: list[dict[str, str]] = []
    row_index_by_url: dict[str, int] = {}
    with inventory_csv.open("r", encoding="utf-8-sig", newline="") as stream:
        reader = csv.DictReader(stream)
        if reader.fieldnames != INVENTORY_CSV_HEADERS:
            raise ManifestSyncError(
                f"Cabeçalho inesperado em {inventory_csv}: {reader.fieldnames}"
            )
        for row in reader:
            row_dict = {col: row.get(col, "") for col in INVENTORY_CSV_HEADERS}
            url = row_dict["public_url"].strip()
            if url:
                row_index_by_url[url] = len(existing_rows)
            existing_rows.append(row_dict)

    # Load existing runtime JSON preserving exact insertion order and every existing entry.
    credits_data = json.loads(credits_json.read_text(encoding="utf-8-sig"))
    if not isinstance(credits_data, dict):
        raise ManifestSyncError(f"{credits_json} deve conter um objeto JSON.")
    updated_credits: dict[str, Any] = dict(credits_data)

    added_count = 0
    updated_count = 0

    for item in validated_items:
        image_url = item["imageUrl"]
        credit_text = format_credit_text(item)
        source_value = item["authorSource"] or image_url
        permission_evidence = build_permission_evidence(item)
        image_id = hashlib.sha256(image_url.encode("utf-8")).hexdigest()

        csv_row = {
            "image_id": image_id,
            "public_url": image_url,
            "occurrences": "1",
            "fields": item["imageSlot"],
            "species": item["speciesScientificName"],
            "existing_credit": credit_text,
            "source_type": "community_contribution",
            "source_url_candidate": source_value,
            "author_from_source_page": item["authorName"],
            "file_author_confirmed": "true",
            "file_identity_confirmed": "true",
            "license_id": item["licenseId"],
            "license_url": item["licenseUrl"],
            "file_sha256": item["fileSha256"],
            "changes": item["changes"],
            "permission_evidence": permission_evidence,
            "verified_at": item["approvedAt"],
            "status": RUNTIME_STATUS_VERIFIED,
        }

        if image_url in row_index_by_url:
            existing_rows[row_index_by_url[image_url]] = csv_row
            updated_count += 1
        else:
            row_index_by_url[image_url] = len(existing_rows)
            existing_rows.append(csv_row)
            added_count += 1

        updated_credits[image_url] = {
            "credit": credit_text,
            "source": source_value,
            "authorCandidate": item["authorName"],
            "author": item["authorName"],
            "license": item["licenseId"],
            "licenseUrl": item["licenseUrl"],
            "changes": item["changes"],
            "file_sha256": item["fileSha256"],
            "permission_evidence": permission_evidence,
            "status": RUNTIME_STATUS_VERIFIED,
            "identityConfirmed": True,
            "audit": {
                "auditStatus": "verified_community_contribution",
                "sourceApi": "community_contribution",
                "collectedAt": item["approvedAt"],
                "fileSha256": item["fileSha256"],
                "slotKey": f"species|{item['speciesScientificName']}|{item['imageSlot']}",
                "species": item["speciesScientificName"],
                "resolvedScientificName": item["speciesScientificName"],
                "sourceRecordId": item["submissionId"],
                "permissionEvidence": permission_evidence,
            },
        }

    _atomic_write_csv(dest_inventory_csv, existing_rows)
    _atomic_write_text(
        dest_credits_json,
        json.dumps(updated_credits, ensure_ascii=False, indent=2) + "\n",
    )

    return {
        "manifestItems": len(validated_items),
        "added": added_count,
        "updated": updated_count,
        "totalCsvRows": len(existing_rows),
        "totalRuntimeCredits": len(updated_credits),
        "outputInventoryCsv": str(dest_inventory_csv),
        "outputCreditsJson": str(dest_credits_json),
    }


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(
        prog="sync_approved_inventory",
        description=(
            "Sincroniza contribuições aprovadas (approved-manifest.json) para o formato de "
            "politicas/app/Fotos/inventario.csv e politicas/app/Fotos/creditos-runtime.json."
        ),
    )
    parser.add_argument(
        "--manifest",
        required=True,
        help="Caminho local para approved-manifest.json ou URL HTTPS (/v1/approved-manifest.json).",
    )
    parser.add_argument(
        "--inventory-csv",
        type=Path,
        default=DEFAULT_INVENTORY_CSV,
        help=f"Caminho do inventario.csv base (padrão: {DEFAULT_INVENTORY_CSV}).",
    )
    parser.add_argument(
        "--credits-json",
        type=Path,
        default=DEFAULT_CREDITS_JSON,
        help=f"Caminho do creditos-runtime.json base (padrão: {DEFAULT_CREDITS_JSON}).",
    )

    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument(
        "--output-dir",
        type=Path,
        help="Diretório de staging seguro onde os arquivos atualizados serão gravados.",
    )
    mode.add_argument(
        "--in-place",
        action="store_true",
        help="Sobrescreve atomicamente --inventory-csv e --credits-json após validação.",
    )

    parser.add_argument(
        "--allow-insecure-local",
        action="store_true",
        help="Permite http://localhost ou http://127.0.0.1 apenas para testes locais.",
    )
    parser.add_argument(
        "--json",
        action="store_true",
        dest="as_json",
        help="Imprime resumo da sincronização em JSON.",
    )
    return parser


def main(
    argv: Sequence[str] | None = None,
    *,
    session: requests.Session | None = None,
) -> int:
    parser = build_parser()
    args = parser.parse_args(argv)

    try:
        manifest = load_manifest(
            args.manifest,
            session=session,
            allow_insecure_local=args.allow_insecure_local,
        )

        if args.in_place:
            dest_csv = args.inventory_csv
            dest_json = args.credits_json
        else:
            dest_csv = args.output_dir / "inventario.csv"
            dest_json = args.output_dir / "creditos-runtime.json"

        summary = sync_inventory(
            manifest=manifest,
            inventory_csv=args.inventory_csv,
            credits_json=args.credits_json,
            dest_inventory_csv=dest_csv,
            dest_credits_json=dest_json,
        )

        if args.as_json:
            print(json.dumps(summary, ensure_ascii=False, indent=2))
        else:
            print(
                f"Sincronização concluída: {summary['manifestItems']} itens no manifesto "
                f"({summary['added']} adicionados, {summary['updated']} atualizados). "
                f"CSV={summary['outputInventoryCsv']} ({summary['totalCsvRows']} linhas), "
                f"JSON={summary['outputCreditsJson']} ({summary['totalRuntimeCredits']} entradas)."
            )
        return 0
    except (ManifestSyncError, requests.RequestException) as exc:
        print(f"Erro: {exc}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
