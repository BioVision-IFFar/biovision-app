"""Strict license normalization and filtering (CC0 / Public Domain by default)."""

from __future__ import annotations

import re

from .models import NormalizedLicense

CC0_URL = "https://creativecommons.org/publicdomain/zero/1.0/"
PDM_URL = "https://creativecommons.org/publicdomain/mark/1.0/"

CC_BY_URLS: dict[str, str] = {
    "4.0": "https://creativecommons.org/licenses/by/4.0/",
    "3.0": "https://creativecommons.org/licenses/by/3.0/",
    "2.5": "https://creativecommons.org/licenses/by/2.5/",
    "2.0": "https://creativecommons.org/licenses/by/2.0/",
    "1.0": "https://creativecommons.org/licenses/by/1.0/",
}

# Tokens that immediately disqualify a license under both CC0-only and --allow-cc-by.
FORBIDDEN_LICENSE_PATTERNS = (
    re.compile(r"\bnon[-\s]?commercial\b", re.IGNORECASE),
    re.compile(r"\bno[-\s]?derivatives?\b", re.IGNORECASE),
    re.compile(r"\bshare[-\s]?alike\b", re.IGNORECASE),
    re.compile(r"(?:^|[\s/_-])(?:nc|nd|sa)(?:$|[\s/_0-9.-])", re.IGNORECASE),
    re.compile(r"\bgfdl\b|\bgnu\b|\bgpl\b|\blgpl\b|\bfal\b", re.IGNORECASE),
    re.compile(r"\ball\s+rights?\s+reserved\b|\bcopyrighted\b|\bfair\s+use\b|\bnon[-\s]?free\b", re.IGNORECASE),
    re.compile(r"\battribution[-\s]+sharealike\b", re.IGNORECASE),
)

CC0_PATTERNS = (
    re.compile(r"\bcc[\s_-]*0\b", re.IGNORECASE),
    re.compile(r"creativecommons\.org/publicdomain/zero/1\.0", re.IGNORECASE),
    re.compile(r"\bcc0_1_0\b", re.IGNORECASE),
    re.compile(r"\bzero/1\.0\b", re.IGNORECASE),
)

PD_PATTERNS = (
    re.compile(r"creativecommons\.org/publicdomain/mark/1\.0", re.IGNORECASE),
    re.compile(r"\bpdm[\s_-]*1\.0\b", re.IGNORECASE),
    re.compile(r"\bpublic\s+domain\s+mark\b", re.IGNORECASE),
    re.compile(r"^\s*public\s+domain\s*$", re.IGNORECASE),
    re.compile(r"^\s*pd(?:[-_\s](?:old|us|usgov|self|art|ineligible|author|scan|1923|1996|brazil)[a-z0-9_-]*)?\s*$", re.IGNORECASE),
    re.compile(r"\bno\s+known\s+copyright\s+restrictions\b", re.IGNORECASE),
)

CC_BY_URL_RE = re.compile(
    r"creativecommons\.org/licenses/by/(?P<ver>[1-4]\.[05])/?",
    re.IGNORECASE,
)
CC_BY_LABEL_RE = re.compile(
    r"^\s*cc[\s_-]*by(?:[\s_-]*(?P<ver>[1-4]\.[05]))?(?:\s+(?:international|generic|unported|deed))?\s*$",
    re.IGNORECASE,
)


def _clean(value: str | None) -> str:
    if not value:
        return ""
    return re.sub(r"\s+", " ", value).strip()


def normalize_license(
    license_label: str | None = None,
    license_url: str | None = None,
    usage_terms: str | None = None,
    *,
    allow_cc_by: bool = False,
    copyrighted_flag: str | None = None,
    non_free_flag: str | None = None,
) -> NormalizedLicense | None:
    """Strictly parse and validate a media license.

    Returns a NormalizedLicense if and only if the license unambiguously matches:
    - CC0 1.0 or Public Domain (always allowed), OR
    - Pure CC-BY (no NC/ND/SA) when ``allow_cc_by=True``.

    Returns ``None`` for any restrictive, ambiguous, missing, or non-free license.
    """
    if non_free_flag and _clean(non_free_flag).lower() in {"true", "1", "yes"}:
        return None

    label = _clean(license_label)
    url = _clean(license_url)
    terms = _clean(usage_terms)
    combined = " | ".join(part for part in (label, url, terms) if part)
    if not combined:
        return None

    # Disqualify any restrictive token anywhere in label/url/terms.
    for pattern in FORBIDDEN_LICENSE_PATTERNS:
        if pattern.search(combined):
            return None

    # 1. Explicit CC0 1.0
    if any(p.search(combined) for p in CC0_PATTERNS):
        return NormalizedLicense(
            license_id="CC0-1.0",
            license_url=CC0_URL,
            is_cc0_or_pd=True,
            requires_attribution=False,
            raw_label=label or url or terms,
        )

    # 2. Explicit Public Domain (reject if Wikimedia explicitly says Copyrighted=True)
    if copyrighted_flag and _clean(copyrighted_flag).lower() in {"true", "1", "yes"}:
        pd_allowed = False
    else:
        pd_allowed = True

    if pd_allowed and (
        any(p.search(url) for p in PD_PATTERNS if url)
        or any(p.search(label) for p in PD_PATTERNS if label)
        or any(p.search(terms) for p in PD_PATTERNS if terms)
    ):
        resolved_url = PDM_URL
        if url.lower().startswith("https://") and (
            "creativecommons.org/publicdomain/" in url.lower()
            or "wikimedia.org" in url.lower()
            or "wikipedia.org" in url.lower()
        ):
            resolved_url = url
        return NormalizedLicense(
            license_id="PDM-1.0",
            license_url=resolved_url,
            is_cc0_or_pd=True,
            requires_attribution=False,
            raw_label=label or terms or url,
        )

    # 3. Optional pure CC-BY fallback (strictly opt-in)
    if allow_cc_by:
        url_match = CC_BY_URL_RE.search(url) if url else None
        label_match = CC_BY_LABEL_RE.match(label) if label else None
        terms_match = CC_BY_LABEL_RE.match(terms) if terms else None
        gbif_cc_by = label.upper().startswith("CC_BY_") and not any(
            bad in label.upper() for bad in ("NC", "ND", "SA")
        )
        version = None
        if url_match:
            version = url_match.group("ver")
        elif label_match:
            version = label_match.group("ver") or "4.0"
        elif terms_match:
            version = terms_match.group("ver") or "4.0"
        elif gbif_cc_by:
            m = re.search(r"([1-4])_([05])", label)
            version = f"{m.group(1)}.{m.group(2)}" if m else "4.0"

        if version and version in CC_BY_URLS:
            return NormalizedLicense(
                license_id=f"CC-BY-{version}",
                license_url=CC_BY_URLS[version],
                is_cc0_or_pd=False,
                requires_attribution=True,
                raw_label=label or url or terms,
            )

    return None


def format_credit_text(author: str, provider: str, license_info: NormalizedLicense) -> str:
    """Format a clear, consistent credit string for BioVision's runtime UI."""
    provider_labels = {
        "inaturalist": "iNaturalist",
        "wikimedia": "Wikimedia Commons",
        "gbif": "GBIF",
    }
    provider_display = provider_labels.get(provider, provider)
    clean_author = _clean(author) or "Autor não informado"
    return f"{clean_author} — {provider_display} ({license_info.license_id})"
