#!/usr/bin/env python3
"""Administrative CLI for reviewing BioVision image contributions and reports.

Configuration is read EXCLUSIVELY from environment variables:
  - BIOVISION_CONTRIBUTIONS_API_URL: Base HTTPS URL of the contributions Worker
  - BIOVISION_ADMIN_TOKEN: Bearer token configured via `wrangler secret put ADMIN_TOKEN`
"""

from __future__ import annotations

import argparse
import hashlib
import json
import os
import re
import sys
from pathlib import Path
from typing import Any, Mapping, Sequence
from urllib.parse import urlparse

import requests

ENV_API_URL = "BIOVISION_CONTRIBUTIONS_API_URL"
ENV_ADMIN_TOKEN = "BIOVISION_ADMIN_TOKEN"

CONTRIB_ID_RE = re.compile(r"^contrib_[0-9a-fA-F-]{8,64}$")
REPORT_ID_RE = re.compile(r"^report_[0-9a-fA-F-]{8,64}$")

CONTRIBUTION_STATUSES = ("pending_review", "approved", "rejected")
REPORT_STATUSES = ("pending_review", "resolved", "rejected")


class AdminCliError(RuntimeError):
    """Raised on configuration, validation, or HTTP errors."""


def validate_api_base_url(raw_url: str, *, allow_insecure_local: bool = False) -> str:
    url = raw_url.strip().rstrip("/")
    if not url:
        raise AdminCliError(f"Variável de ambiente {ENV_API_URL} não definida ou vazia.")
    parsed = urlparse(url)
    if parsed.scheme == "https" and parsed.netloc:
        return url
    if (
        allow_insecure_local
        and parsed.scheme == "http"
        and parsed.hostname in {"localhost", "127.0.0.1"}
    ):
        return url
    raise AdminCliError(
        f"{ENV_API_URL} deve usar https:// (recebido esquema {parsed.scheme!r})."
    )


def load_env_config(
    environ: Mapping[str, str] | None = None,
    *,
    allow_insecure_local: bool = False,
) -> tuple[str, str]:
    env = os.environ if environ is None else environ
    base_url = validate_api_base_url(
        env.get(ENV_API_URL, ""),
        allow_insecure_local=allow_insecure_local,
    )
    token = (env.get(ENV_ADMIN_TOKEN) or "").strip()
    if not token:
        raise AdminCliError(f"Variável de ambiente {ENV_ADMIN_TOKEN} não definida ou vazia.")
    return base_url, token


def _validate_id(value: str, pattern: re.Pattern[str], label: str) -> str:
    cleaned = value.strip()
    if not pattern.match(cleaned):
        raise AdminCliError(f"{label} inválido: {value!r}")
    return cleaned


class ContributionsAdminClient:
    """HTTP client for the BioVision contributions admin endpoints."""

    def __init__(
        self,
        base_url: str,
        admin_token: str,
        *,
        session: requests.Session | None = None,
        timeout: float = 30.0,
    ) -> None:
        self.base_url = base_url.rstrip("/")
        self._admin_token = admin_token
        self.session = session or requests.Session()
        self.timeout = timeout

    def _headers(self, *, json_body: bool = False) -> dict[str, str]:
        headers = {
            "Authorization": f"Bearer {self._admin_token}",
            "Accept": "application/json",
            "User-Agent": "BioVision-Contributions-Admin-CLI/1.0",
        }
        if json_body:
            headers["Content-Type"] = "application/json"
        return headers

    def _handle_json_response(self, response: requests.Response) -> dict[str, Any]:
        if response.status_code >= 400:
            detail = ""
            try:
                err_json = response.json()
                detail = err_json.get("message") or err_json.get("error") or ""
            except ValueError:
                detail = (response.text or "").strip()[:200]
            raise AdminCliError(f"Erro HTTP {response.status_code}: {detail or 'falha na requisição'}")
        try:
            data = response.json()
        except ValueError as exc:
            raise AdminCliError("Resposta do servidor não é um JSON válido.") from exc
        if not isinstance(data, dict):
            raise AdminCliError("Resposta JSON inesperada do servidor.")
        return data

    def list_contributions(self, status: str = "pending_review") -> dict[str, Any]:
        if status not in CONTRIBUTION_STATUSES:
            raise AdminCliError(f"Status inválido: {status!r}. Use um de {CONTRIBUTION_STATUSES}.")
        resp = self.session.get(
            f"{self.base_url}/v1/admin/contributions",
            params={"status": status},
            headers=self._headers(),
            timeout=self.timeout,
        )
        return self._handle_json_response(resp)

    def download_media(self, submission_id: str, output_path: Path) -> dict[str, Any]:
        cid = _validate_id(submission_id, CONTRIB_ID_RE, "submission_id")
        resp = self.session.get(
            f"{self.base_url}/v1/admin/contributions/{cid}/media",
            headers={"Authorization": f"Bearer {self._admin_token}", "User-Agent": "BioVision-Contributions-Admin-CLI/1.0"},
            timeout=self.timeout,
        )
        if resp.status_code >= 400:
            self._handle_json_response(resp)
        content = resp.content
        if not content:
            raise AdminCliError("Arquivo de mídia retornado está vazio.")

        sha256 = hashlib.sha256(content).hexdigest()
        expected_sha256 = (resp.headers.get("X-BioVision-SHA256") or "").strip().lower()
        if expected_sha256 and expected_sha256 != sha256:
            raise AdminCliError(
                f"Falha de integridade SHA-256 ao baixar mídia: esperado {expected_sha256}, obtido {sha256}."
            )

        output_path.parent.mkdir(parents=True, exist_ok=True)
        tmp_path = output_path.with_suffix(output_path.suffix + ".tmp")
        tmp_path.write_bytes(content)
        tmp_path.replace(output_path)

        return {
            "submissionId": cid,
            "outputPath": str(output_path),
            "bytes": len(content),
            "contentType": resp.headers.get("Content-Type", ""),
            "sha256": sha256,
        }

    def approve_contribution(
        self,
        submission_id: str,
        *,
        reviewed_by: str,
        review_note: str = "",
        changes: str | None = None,
    ) -> dict[str, Any]:
        cid = _validate_id(submission_id, CONTRIB_ID_RE, "submission_id")
        payload: dict[str, Any] = {
            "reviewedBy": reviewed_by.strip(),
            "reviewNote": review_note.strip(),
        }
        if changes is not None and changes.strip():
            payload["changes"] = changes.strip()
        resp = self.session.post(
            f"{self.base_url}/v1/admin/contributions/{cid}/approve",
            headers=self._headers(json_body=True),
            json=payload,
            timeout=self.timeout,
        )
        return self._handle_json_response(resp)

    def reject_contribution(
        self,
        submission_id: str,
        *,
        reviewed_by: str,
        review_note: str = "",
    ) -> dict[str, Any]:
        cid = _validate_id(submission_id, CONTRIB_ID_RE, "submission_id")
        payload = {
            "reviewedBy": reviewed_by.strip(),
            "reviewNote": review_note.strip(),
        }
        resp = self.session.post(
            f"{self.base_url}/v1/admin/contributions/{cid}/reject",
            headers=self._headers(json_body=True),
            json=payload,
            timeout=self.timeout,
        )
        return self._handle_json_response(resp)

    def list_reports(self, status: str = "pending_review") -> dict[str, Any]:
        if status not in REPORT_STATUSES:
            raise AdminCliError(f"Status inválido: {status!r}. Use um de {REPORT_STATUSES}.")
        resp = self.session.get(
            f"{self.base_url}/v1/admin/reports",
            params={"status": status},
            headers=self._headers(),
            timeout=self.timeout,
        )
        return self._handle_json_response(resp)

    def resolve_report(
        self,
        report_id: str,
        *,
        reviewed_by: str,
        review_note: str = "",
    ) -> dict[str, Any]:
        rid = _validate_id(report_id, REPORT_ID_RE, "report_id")
        payload = {
            "reviewedBy": reviewed_by.strip(),
            "reviewNote": review_note.strip(),
        }
        resp = self.session.post(
            f"{self.base_url}/v1/admin/reports/{rid}/resolve",
            headers=self._headers(json_body=True),
            json=payload,
            timeout=self.timeout,
        )
        return self._handle_json_response(resp)

    def reject_report(
        self,
        report_id: str,
        *,
        reviewed_by: str,
        review_note: str = "",
    ) -> dict[str, Any]:
        rid = _validate_id(report_id, REPORT_ID_RE, "report_id")
        payload = {
            "reviewedBy": reviewed_by.strip(),
            "reviewNote": review_note.strip(),
        }
        resp = self.session.post(
            f"{self.base_url}/v1/admin/reports/{rid}/reject",
            headers=self._headers(json_body=True),
            json=payload,
            timeout=self.timeout,
        )
        return self._handle_json_response(resp)


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(
        prog="review_cli",
        description=(
            "CLI administrativa para revisar contribuições e relatos de imagens do BioVision. "
            f"Lê {ENV_API_URL} e {ENV_ADMIN_TOKEN} exclusivamente de variáveis de ambiente."
        ),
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
        help="Imprime a saída em JSON bruto.",
    )

    sub = parser.add_subparsers(dest="command", required=True)

    p_list_c = sub.add_parser("list-contributions", help="Lista contribuições por status.")
    p_list_c.add_argument(
        "--status",
        choices=CONTRIBUTION_STATUSES,
        default="pending_review",
        help="Status da fila (padrão: pending_review).",
    )

    p_dl = sub.add_parser("download-media", help="Baixa a imagem de uma contribuição para inspeção.")
    p_dl.add_argument("submission_id", help="ID da contribuição (contrib_<uuid>).")
    p_dl.add_argument("--output", required=True, type=Path, help="Caminho local de destino do arquivo.")

    p_app = sub.add_parser("approve-contribution", help="Aprova uma contribuição pendente.")
    p_app.add_argument("submission_id", help="ID da contribuição (contrib_<uuid>).")
    p_app.add_argument("--reviewed-by", required=True, help="Nome/identificador de quem revisou.")
    p_app.add_argument("--note", default="", help="Nota de revisão opcional.")
    p_app.add_argument("--changes", default=None, help="Descrição opcional de alterações realizadas na imagem.")

    p_rej = sub.add_parser("reject-contribution", help="Rejeita uma contribuição e apaga o binário pendente.")
    p_rej.add_argument("submission_id", help="ID da contribuição (contrib_<uuid>).")
    p_rej.add_argument("--reviewed-by", required=True, help="Nome/identificador de quem revisou.")
    p_rej.add_argument("--note", default="", help="Motivo da rejeição.")

    p_list_r = sub.add_parser("list-reports", help="Lista relatos de imagem por status.")
    p_list_r.add_argument(
        "--status",
        choices=REPORT_STATUSES,
        default="pending_review",
        help="Status dos relatos (padrão: pending_review).",
    )

    p_res_r = sub.add_parser("resolve-report", help="Marca um relato pendente como resolvido.")
    p_res_r.add_argument("report_id", help="ID do relato (report_<uuid>).")
    p_res_r.add_argument("--reviewed-by", required=True, help="Nome/identificador de quem revisou.")
    p_res_r.add_argument("--note", default="", help="Nota sobre a resolução aplicada.")

    p_rej_r = sub.add_parser("reject-report", help="Marca um relato pendente como rejeitado.")
    p_rej_r.add_argument("report_id", help="ID do relato (report_<uuid>).")
    p_rej_r.add_argument("--reviewed-by", required=True, help="Nome/identificador de quem revisou.")
    p_rej_r.add_argument("--note", default="", help="Motivo da rejeição do relato.")

    return parser


def _format_summary(command: str, data: dict[str, Any]) -> str:
    if command == "list-contributions":
        items = data.get("items", [])
        lines = [f"Contribuições ({data.get('status')}): {len(items)}"]
        for item in items:
            lines.append(
                f"  - {item.get('submissionId')} | {item.get('speciesScientificName')} "
                f"[{item.get('imageSlot')}] | autor={item.get('authorName')} "
                f"| licença={item.get('licenseId')} | recebido={item.get('receivedAt')}"
            )
        return "\n".join(lines)

    if command == "list-reports":
        items = data.get("items", [])
        lines = [f"Relatos ({data.get('status')}): {len(items)}"]
        for item in items:
            lines.append(
                f"  - {item.get('reportId')} | {item.get('speciesScientificName')} "
                f"[{item.get('imageSlot')}] | motivo={item.get('reason')} "
                f"| url={item.get('imageUrl')}"
            )
        return "\n".join(lines)

    if command == "download-media":
        return (
            f"Mídia salva em {data['outputPath']} "
            f"({data['bytes']} bytes, {data['contentType']}, sha256={data['sha256']})"
        )

    return json.dumps(data, ensure_ascii=False, indent=2)


def main(
    argv: Sequence[str] | None = None,
    *,
    environ: Mapping[str, str] | None = None,
    session: requests.Session | None = None,
) -> int:
    parser = build_parser()
    args = parser.parse_args(argv)

    try:
        base_url, admin_token = load_env_config(
            environ=environ,
            allow_insecure_local=args.allow_insecure_local,
        )
        client = ContributionsAdminClient(base_url, admin_token, session=session)

        if args.command == "list-contributions":
            result = client.list_contributions(status=args.status)
        elif args.command == "download-media":
            result = client.download_media(args.submission_id, args.output)
        elif args.command == "approve-contribution":
            result = client.approve_contribution(
                args.submission_id,
                reviewed_by=args.reviewed_by,
                review_note=args.note,
                changes=args.changes,
            )
        elif args.command == "reject-contribution":
            result = client.reject_contribution(
                args.submission_id,
                reviewed_by=args.reviewed_by,
                review_note=args.note,
            )
        elif args.command == "list-reports":
            result = client.list_reports(status=args.status)
        elif args.command == "resolve-report":
            result = client.resolve_report(
                args.report_id,
                reviewed_by=args.reviewed_by,
                review_note=args.note,
            )
        elif args.command == "reject-report":
            result = client.reject_report(
                args.report_id,
                reviewed_by=args.reviewed_by,
                review_note=args.note,
            )
        else:
            raise AdminCliError(f"Comando desconhecido: {args.command}")

        if args.as_json:
            print(json.dumps(result, ensure_ascii=False, indent=2))
        else:
            print(_format_summary(args.command, result))
        return 0
    except (AdminCliError, requests.RequestException) as exc:
        print(f"Erro: {exc}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
