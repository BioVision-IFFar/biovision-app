"""Offline unit tests for iNaturalist, Wikimedia Commons, and GBIF providers."""

from __future__ import annotations

import unittest
from typing import Any

from scripts.cc0_pipeline.models import InventorySlot
from scripts.cc0_pipeline.providers.gbif import GbifProvider
from scripts.cc0_pipeline.providers.inaturalist import INaturalistProvider
from scripts.cc0_pipeline.providers.wikimedia import WikimediaCommonsProvider


class _MockJsonClient:
    def __init__(self, responses: list[dict[str, Any]]) -> None:
        self._responses = list(responses)
        self.calls: list[tuple[str, dict[str, Any] | None]] = []

    def get_json(self, url: str, *, params=None, headers=None) -> dict[str, Any]:
        self.calls.append((url, params))
        return self._responses.pop(0)


def _species_slot(species: str = "Aburria jacutinga", field_name: str = "imagem") -> InventorySlot:
    return InventorySlot(
        slot_key=f"species|{species}|{field_name}",
        scope="species",
        field_name=field_name,
        species=species,
        species_list=(species,),
        occurrences=1,
        original_image_id="id",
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


class TestProviders(unittest.TestCase):
    def test_inaturalist_filters_strictly_per_photo_license(self) -> None:
        taxa_payload = {
            "results": [{"id": 2042, "name": "Aburria jacutinga", "rank": "species"}]
        }
        obs_payload = {
            "results": [
                {
                    "id": 999,
                    "uri": "https://www.inaturalist.org/observations/999",
                    "quality_grade": "research",
                    "faves_count": 5,
                    "user": {"name": "Joao Observador"},
                    "photos": [
                        {
                            "id": 101,
                            "license_code": "cc-by-nc",
                            "url": "https://static.inaturalist.org/photos/101/square.jpg",
                            "original_dimensions": {"width": 1200, "height": 800},
                        },
                        {
                            "id": 102,
                            "license_code": "cc0",
                            "url": "https://static.inaturalist.org/photos/102/square.jpg",
                            "original_dimensions": {"width": 1200, "height": 800},
                        },
                    ],
                }
            ]
        }
        client = _MockJsonClient([taxa_payload, obs_payload])
        provider = INaturalistProvider(client)
        candidates = provider.search(_species_slot(), allow_cc_by=False)

        self.assertEqual(len(candidates), 1)
        self.assertEqual(candidates[0].license.license_id, "CC0-1.0")
        self.assertEqual(
            candidates[0].media_url,
            "https://static.inaturalist.org/photos/102/large.jpg",
        )
        self.assertEqual(candidates[0].author, "Joao Observador")

    def test_wikimedia_validates_extmetadata_and_excludes_maps_and_nonfree(self) -> None:
        commons_payload = {
            "query": {
                "pages": [
                    {
                        "pageid": 1,
                        "title": "File:Aburria jacutinga distribution map.png",
                        "imageinfo": [
                            {
                                "mime": "image/png",
                                "width": 1000,
                                "height": 800,
                                "url": "https://upload.wikimedia.org/map.png",
                                "descriptionurl": "https://commons.wikimedia.org/wiki/File:map.png",
                                "extmetadata": {
                                    "LicenseShortName": {"value": "CC0"},
                                    "LicenseUrl": {
                                        "value": "https://creativecommons.org/publicdomain/zero/1.0/"
                                    },
                                },
                            }
                        ],
                    },
                    {
                        "pageid": 2,
                        "title": "File:Aburria jacutinga cc-by-sa.jpg",
                        "imageinfo": [
                            {
                                "mime": "image/jpeg",
                                "width": 1200,
                                "height": 900,
                                "url": "https://upload.wikimedia.org/sa.jpg",
                                "descriptionurl": "https://commons.wikimedia.org/wiki/File:sa.jpg",
                                "extmetadata": {
                                    "LicenseShortName": {"value": "CC BY-SA 4.0"},
                                    "LicenseUrl": {
                                        "value": "https://creativecommons.org/licenses/by-sa/4.0/"
                                    },
                                },
                            }
                        ],
                    },
                    {
                        "pageid": 3,
                        "title": "File:Aburria jacutinga perched.jpg",
                        "imageinfo": [
                            {
                                "mime": "image/jpeg",
                                "width": 1600,
                                "height": 1200,
                                "url": "https://upload.wikimedia.org/jacutinga.jpg",
                                "thumburl": "https://upload.wikimedia.org/thumb/jacutinga.jpg",
                                "descriptionurl": "https://commons.wikimedia.org/wiki/File:jacutinga.jpg",
                                "extmetadata": {
                                    "LicenseShortName": {"value": "CC0"},
                                    "LicenseUrl": {
                                        "value": "https://creativecommons.org/publicdomain/zero/1.0/"
                                    },
                                    "Artist": {"value": '<a href="#">Ana Fotografa</a>'},
                                    "Copyrighted": {"value": "False"},
                                },
                            }
                        ],
                    },
                ]
            }
        }
        client = _MockJsonClient([commons_payload])
        provider = WikimediaCommonsProvider(client)
        candidates = provider.search(_species_slot(), allow_cc_by=False)

        self.assertEqual(len(candidates), 1)
        self.assertEqual(candidates[0].author, "Ana Fotografa")
        self.assertEqual(candidates[0].license.license_id, "CC0-1.0")
        self.assertEqual(
            candidates[0].media_url,
            "https://upload.wikimedia.org/thumb/jacutinga.jpg",
        )

    def test_gbif_requires_explicit_per_media_license_and_skips_preserved_specimen_for_hero(self) -> None:
        match_payload = {
            "matchType": "FUZZY",
            "confidence": 96,
            "rank": "SPECIES",
            "usageKey": 2498070,
            "canonicalName": "Anas georgica",
        }
        occ_payload = {
            "results": [
                {
                    "key": 111,
                    "basisOfRecord": "PRESERVED_SPECIMEN",
                    "media": [
                        {
                            "type": "StillImage",
                            "identifier": "https://cdn.gbif.org/specimen.jpg",
                            "license": "http://creativecommons.org/publicdomain/zero/1.0/legalcode",
                        }
                    ],
                },
                {
                    "key": 222,
                    "basisOfRecord": "HUMAN_OBSERVATION",
                    "recordedBy": "Carlos Campo",
                    "media": [
                        {
                            "type": "StillImage",
                            "identifier": "https://cdn.gbif.org/no-license.jpg",
                            "license": "",
                        },
                        {
                            "type": "StillImage",
                            "identifier": "https://cdn.gbif.org/valid-cc0.jpg",
                            "license": "http://creativecommons.org/publicdomain/zero/1.0/legalcode",
                        },
                    ],
                },
            ]
        }
        client = _MockJsonClient([match_payload, occ_payload])
        provider = GbifProvider(client)
        candidates = provider.search(_species_slot("Anas georgicas", "imagem"), allow_cc_by=False)

        self.assertEqual(len(candidates), 1)
        self.assertEqual(candidates[0].resolved_scientific_name, "Anas georgica")
        self.assertEqual(candidates[0].media_url, "https://cdn.gbif.org/valid-cc0.jpg")
        self.assertEqual(candidates[0].author, "Carlos Campo")
        self.assertEqual(candidates[0].license.license_id, "CC0-1.0")


if __name__ == "__main__":
    unittest.main()
