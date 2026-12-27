"""Image download, Pillow decode/resolution verification, and SHA-256 deduplication."""

from __future__ import annotations

import hashlib
import io
import re
from pathlib import Path

from PIL import Image, ImageStat, UnidentifiedImageError

from .config import (
    ALLOWED_IMAGE_MIMES,
    DEFAULT_MAX_ASPECT_RATIO,
    DEFAULT_MAX_IMAGE_BYTES,
    DEFAULT_MIN_ASPECT_RATIO,
    DEFAULT_MIN_HEIGHT,
    DEFAULT_MIN_LONG_EDGE,
    DEFAULT_MIN_WIDTH,
)
from .http_client import PoliteHttpClient
from .models import InventorySlot, ValidatedMedia

FORMAT_TO_MIME_AND_EXT: dict[str, tuple[str, str]] = {
    "JPEG": ("image/jpeg", ".jpg"),
    "PNG": ("image/png", ".png"),
    "WEBP": ("image/webp", ".webp"),
}


class MediaValidationError(Exception):
    """Raised when a downloaded image fails integrity, dimension, or dedup checks."""


def slugify_filename(text: str) -> str:
    cleaned = re.sub(r"[^A-Za-z0-9._-]+", "_", text.strip())
    cleaned = re.sub(r"_+", "_", cleaned).strip("_")
    return cleaned or "unnamed"


def build_media_relative_path(slot: InventorySlot, extension: str) -> Path:
    subdir = "species" if slot.scope == "species" else "taxonomic"
    base = slugify_filename(slot.species)
    suffix = "" if slot.field_name == "imagem" else f"_{slugify_filename(slot.field_name)}"
    return Path("media") / subdir / f"{base}{suffix}{extension}"


def validate_image_bytes(
    data: bytes,
    *,
    min_width: int = DEFAULT_MIN_WIDTH,
    min_height: int = DEFAULT_MIN_HEIGHT,
    min_long_edge: int = DEFAULT_MIN_LONG_EDGE,
    min_aspect_ratio: float = DEFAULT_MIN_ASPECT_RATIO,
    max_aspect_ratio: float = DEFAULT_MAX_ASPECT_RATIO,
    max_bytes: int = DEFAULT_MAX_IMAGE_BYTES,
) -> tuple[int, int, str, str, str]:
    """Validate raw image bytes with Pillow and return (width, height, mime, ext, sha256)."""
    if not data:
        raise MediaValidationError("Empty image payload")
    if len(data) > max_bytes:
        raise MediaValidationError(f"Image exceeds max size ({len(data)} > {max_bytes} bytes)")

    try:
        with Image.open(io.BytesIO(data)) as img:
            img.verify()
    except (UnidentifiedImageError, OSError, ValueError) as exc:
        raise MediaValidationError(f"Corrupted or unreadable image: {exc}") from exc

    try:
        with Image.open(io.BytesIO(data)) as img:
            img.load()
            fmt = (img.format or "").upper()
            if fmt not in FORMAT_TO_MIME_AND_EXT:
                raise MediaValidationError(f"Unsupported image format: {fmt!r}")
            mime_type, ext = FORMAT_TO_MIME_AND_EXT[fmt]
            if mime_type not in ALLOWED_IMAGE_MIMES:
                raise MediaValidationError(f"Disallowed MIME type: {mime_type}")

            width, height = img.size
            if width < min_width or height < min_height:
                raise MediaValidationError(
                    f"Image below minimum resolution ({width}x{height} < {min_width}x{min_height})"
                )
            if max(width, height) < min_long_edge:
                raise MediaValidationError(
                    f"Image long edge too small ({max(width, height)} < {min_long_edge})"
                )
            ratio = width / float(height)
            if ratio < min_aspect_ratio or ratio > max_aspect_ratio:
                raise MediaValidationError(
                    f"Image aspect ratio out of bounds ({ratio:.2f})"
                )

            # Reject solid-color blank placeholders.
            rgb = img.convert("RGB")
            stats = ImageStat.Stat(rgb)
            if max(stats.stddev) < 2.0:
                raise MediaValidationError("Image appears blank or monochromatic")
    except MediaValidationError:
        raise
    except (UnidentifiedImageError, OSError, ValueError) as exc:
        raise MediaValidationError(f"Image decode failed: {exc}") from exc

    sha256 = hashlib.sha256(data).hexdigest()
    return width, height, mime_type, ext, sha256


def download_and_validate_media(
    client: PoliteHttpClient,
    media_url: str,
    slot: InventorySlot,
    staging_dir: Path,
    *,
    seen_hashes: dict[str, str],
    min_width: int = DEFAULT_MIN_WIDTH,
    min_height: int = DEFAULT_MIN_HEIGHT,
    min_long_edge: int = DEFAULT_MIN_LONG_EDGE,
    max_bytes: int = DEFAULT_MAX_IMAGE_BYTES,
    dry_run: bool = False,
) -> ValidatedMedia:
    """Download an image URL, verify integrity/dimensions/dedup, and write atomically."""
    response = client.get(media_url, stream=True)
    chunks: list[bytes] = []
    total = 0
    try:
        content_type = (response.headers.get("Content-Type") or "").split(";")[0].strip().lower()
        if content_type and content_type.startswith("text/"):
            raise MediaValidationError(f"Server returned non-image Content-Type: {content_type}")
        for chunk in response.iter_content(chunk_size=65536):
            if not chunk:
                continue
            total += len(chunk)
            if total > max_bytes:
                raise MediaValidationError(f"Download exceeded max size ({max_bytes} bytes)")
            chunks.append(chunk)
    finally:
        response.close()

    data = b"".join(chunks)
    width, height, mime_type, ext, sha256 = validate_image_bytes(
        data,
        min_width=min_width,
        min_height=min_height,
        min_long_edge=min_long_edge,
        max_bytes=max_bytes,
    )

    existing_owner = seen_hashes.get(sha256)
    if existing_owner is not None and existing_owner != slot.slot_key:
        raise MediaValidationError(
            f"Duplicate SHA-256 ({sha256[:12]}...) already assigned to {existing_owner}"
        )

    rel_path = build_media_relative_path(slot, ext)
    if not dry_run:
        full_path = staging_dir / rel_path
        full_path.parent.mkdir(parents=True, exist_ok=True)
        tmp_path = full_path.with_suffix(full_path.suffix + ".part")
        tmp_path.write_bytes(data)
        tmp_path.replace(full_path)

    return ValidatedMedia(
        local_path=rel_path.as_posix(),
        file_sha256=sha256,
        width=width,
        height=height,
        mime_type=mime_type,
        extension=ext,
        file_size_bytes=len(data),
    )
