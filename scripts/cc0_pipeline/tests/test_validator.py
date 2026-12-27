"""Unit tests for image validation, Pillow decoding, and SHA-256 deduplication."""

from __future__ import annotations

import io
import tempfile
import unittest
from pathlib import Path

from PIL import Image

from scripts.cc0_pipeline.models import InventorySlot
from scripts.cc0_pipeline.validator import (
    MediaValidationError,
    download_and_validate_media,
    validate_image_bytes,
)


def make_patterned_image(width: int, height: int, fmt: str = "JPEG", seed: int = 1) -> bytes:
    img = Image.new("RGB", (width, height))
    pixels = img.load()
    for y in range(height):
        for x in range(width):
            pixels[x, y] = (
                (x * 3 + seed * 17) % 256,
                (y * 5 + seed * 29) % 256,
                ((x + y) * 7 + seed * 43) % 256,
            )
    buf = io.BytesIO()
    img.save(buf, format=fmt)
    return buf.getvalue()


class _FakeResponse:
    def __init__(self, payload: bytes, content_type: str = "image/jpeg") -> None:
        self._payload = payload
        self.headers = {"Content-Type": content_type}

    def iter_content(self, chunk_size: int = 65536):
        yield self._payload

    def close(self) -> None:
        pass


class _FakeClient:
    def __init__(self, payload: bytes, content_type: str = "image/jpeg") -> None:
        self.payload = payload
        self.content_type = content_type

    def get(self, url: str, **kwargs):
        return _FakeResponse(self.payload, self.content_type)


def _sample_slot(slot_key: str = "species|Aburria jacutinga|imagem") -> InventorySlot:
    return InventorySlot(
        slot_key=slot_key,
        scope="species",
        field_name="imagem",
        species="Aburria jacutinga",
        species_list=("Aburria jacutinga",),
        occurrences=1,
        original_image_id="id1",
        original_url="https://example.com/old.jpg",
        original_status="pendente",
        original_source_type="not_identified",
        original_credit="",
        original_source_url="",
        original_author="",
        original_license_id="",
        original_license_url="",
        original_identity_confirmed=False,
        original_author_confirmed=False,
    )


class TestValidator(unittest.TestCase):
    def test_valid_jpeg_passes_validation(self) -> None:
        data = make_patterned_image(640, 480, "JPEG", seed=1)
        width, height, mime, ext, sha = validate_image_bytes(data)
        self.assertEqual((width, height), (640, 480))
        self.assertEqual(mime, "image/jpeg")
        self.assertEqual(ext, ".jpg")
        self.assertEqual(len(sha), 64)

    def test_rejects_corrupted_bytes(self) -> None:
        with self.assertRaises(MediaValidationError):
            validate_image_bytes(b"not-an-image-at-all")

    def test_rejects_low_resolution(self) -> None:
        data = make_patterned_image(200, 150, "JPEG", seed=2)
        with self.assertRaises(MediaValidationError):
            validate_image_bytes(data)

    def test_rejects_monochromatic_placeholder(self) -> None:
        img = Image.new("RGB", (600, 400), color=(255, 255, 255))
        buf = io.BytesIO()
        img.save(buf, format="PNG")
        with self.assertRaises(MediaValidationError):
            validate_image_bytes(buf.getvalue())

    def test_rejects_extreme_aspect_ratio(self) -> None:
        data = make_patterned_image(1600, 320, "JPEG", seed=3)
        with self.assertRaises(MediaValidationError):
            validate_image_bytes(data)

    def test_deduplication_rejects_duplicate_sha256_across_slots(self) -> None:
        data = make_patterned_image(640, 480, "JPEG", seed=5)
        client = _FakeClient(data)
        slot1 = _sample_slot("species|Aburria jacutinga|imagem")
        slot2 = _sample_slot("species|Aburria jacutinga|im_morfologia")

        with tempfile.TemporaryDirectory() as tmpdir:
            staging_dir = Path(tmpdir)
            seen_hashes: dict[str, str] = {}
            res = download_and_validate_media(
                client, "https://cdn.example/img.jpg", slot1, staging_dir, seen_hashes=seen_hashes
            )
            self.assertTrue((staging_dir / res.local_path).exists())
            seen_hashes[res.file_sha256] = slot1.slot_key

            with self.assertRaises(MediaValidationError):
                download_and_validate_media(
                    client, "https://cdn.example/img.jpg", slot2, staging_dir, seen_hashes=seen_hashes
                )


if __name__ == "__main__":
    unittest.main()
