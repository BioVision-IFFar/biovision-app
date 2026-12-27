"""Configuration constants and defaults for the BioVision CC0 media pipeline."""

from __future__ import annotations

import os
from pathlib import Path

PACKAGE_DIR = Path(__file__).resolve().parent
REPO_ROOT = PACKAGE_DIR.parents[1]

DEFAULT_INVENTORY_CSV = REPO_ROOT / "politicas" / "app" / "Fotos" / "inventario.csv"
DEFAULT_SOURCE_DB = (
    REPO_ROOT
    / "mobile"
    / "android"
    / "app"
    / "src"
    / "main"
    / "assets"
    / "databases"
    / "biovision_species.db"
)
DEFAULT_STAGING_DIR = PACKAGE_DIR / "staging"
DEFAULT_MEDIA_DIR = DEFAULT_STAGING_DIR / "media"
DEFAULT_CHECKPOINT_PATH = DEFAULT_STAGING_DIR / "checkpoint.jsonl"
DEFAULT_MANIFEST_PATH = DEFAULT_STAGING_DIR / "manifest.json"

DEFAULT_PUBLIC_BASE_URL = "https://biovision-images.pedrohenriquetoazza.workers.dev"
DEFAULT_R2_PREFIX = "/cc0"

# Must match scripts/build_species_room_db.py and Room schema v1.
ROOM_IDENTITY_HASH = "b272546df124d77068d08520d05639bc"
ROOM_USER_VERSION = 1
EXPECTED_SPECIES_COUNT = 876

DEFAULT_USER_AGENT = os.environ.get(
    "BIOVISION_USER_AGENT",
    "BioVision-CC0-MediaPipeline/1.0 (IFFar BioVision; CC0 catalog audit; https://github.com/IFFar-BioVision) python-requests",
)

# Friendly per-host minimum intervals in seconds.
DEFAULT_HOST_MIN_INTERVALS: dict[str, float] = {
    "api.inaturalist.org": 1.05,
    "commons.wikimedia.org": 1.05,
    "upload.wikimedia.org": 0.5,
    "api.gbif.org": 0.5,
}
DEFAULT_FALLBACK_HOST_INTERVAL = 0.25

# Image validation constraints.
DEFAULT_MIN_WIDTH = 400
DEFAULT_MIN_HEIGHT = 300
DEFAULT_MIN_LONG_EDGE = 500
DEFAULT_MIN_ASPECT_RATIO = 0.33
DEFAULT_MAX_ASPECT_RATIO = 3.0
DEFAULT_MAX_IMAGE_BYTES = 25 * 1024 * 1024  # 25 MB
ALLOWED_IMAGE_MIMES = frozenset({"image/jpeg", "image/png", "image/webp"})

# Inventory field classification.
SPECIES_FIELDS = frozenset({"imagem", "im_morfologia"})
TAXONOMIC_FIELDS = frozenset(
    {"im_reino", "im_filo", "im_classe", "im_ordem", "im_habitat", "im_conservacao"}
)
FIELD_TO_TITLE_COLUMN: dict[str, str] = {
    "imagem": "title_imagem",
    "im_morfologia": "title_im_morfologia",
    "im_habitat": "title_im_habitat",
}
TAXONOMIC_FIELD_TO_COLUMN: dict[str, str] = {
    "im_reino": "reino",
    "im_filo": "filo",
    "im_classe": "classe",
    "im_ordem": "ordem",
}

OWN_PHOTO_SOURCE_TYPES = frozenset(
    {"own_photo", "biovision_own", "equipe_biovision", "autoral_propria"}
)

STATUS_VERIFIED_CC0 = "verified_cc0"
STATUS_VERIFIED_CC_BY = "verified_cc_by"
STATUS_MANUAL_REVIEW = "manual_review_needed"
STATUS_PRESERVED_VERIFIED = "preserved_verified"

VERIFIED_AUDIT_STATUSES = frozenset(
    {STATUS_VERIFIED_CC0, STATUS_VERIFIED_CC_BY, STATUS_PRESERVED_VERIFIED}
)

RUNTIME_STATUS_VERIFIED = "direitos_verificados"
