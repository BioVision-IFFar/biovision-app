"""Unit tests for strict license normalization and filtering."""

from __future__ import annotations

import unittest

from scripts.cc0_pipeline.licenses import CC0_URL, PDM_URL, format_credit_text, normalize_license


class TestLicenses(unittest.TestCase):
    def test_accepts_cc0_variants(self) -> None:
        for label, url in [
            ("cc0", None),
            ("CC0 1.0", "https://creativecommons.org/publicdomain/zero/1.0/"),
            ("CC0_1_0", "http://creativecommons.org/publicdomain/zero/1.0/legalcode"),
            ("", "https://creativecommons.org/publicdomain/zero/1.0/deed.en"),
        ]:
            result = normalize_license(label, url)
            self.assertIsNotNone(result, f"Expected CC0 match for {(label, url)}")
            assert result is not None
            self.assertEqual(result.license_id, "CC0-1.0")
            self.assertEqual(result.license_url, CC0_URL)
            self.assertTrue(result.is_cc0_or_pd)
            self.assertFalse(result.requires_attribution)

    def test_accepts_public_domain_when_not_copyrighted(self) -> None:
        result = normalize_license(
            license_label="Public domain",
            license_url="https://creativecommons.org/publicdomain/mark/1.0/",
            copyrighted_flag="False",
        )
        self.assertIsNotNone(result)
        assert result is not None
        self.assertEqual(result.license_id, "PDM-1.0")
        self.assertEqual(result.license_url, PDM_URL)
        self.assertTrue(result.is_cc0_or_pd)

    def test_rejects_pd_when_copyrighted_or_nonfree_flag_true(self) -> None:
        self.assertIsNone(
            normalize_license("Public domain", copyrighted_flag="True")
        )
        self.assertIsNone(
            normalize_license("CC0", non_free_flag="true")
        )

    def test_rejects_cc_by_and_restrictive_licenses_by_default(self) -> None:
        for label, url in [
            ("cc-by", "https://creativecommons.org/licenses/by/4.0/"),
            ("CC BY 4.0", "https://creativecommons.org/licenses/by/4.0/"),
            ("CC_BY_4_0", None),
            ("cc-by-sa", "https://creativecommons.org/licenses/by-sa/4.0/"),
            ("cc-by-nc", "https://creativecommons.org/licenses/by-nc/4.0/"),
            ("cc-by-nd", "https://creativecommons.org/licenses/by-nd/4.0/"),
            ("CC BY-NC-SA 4.0", None),
            ("GFDL", None),
            ("All rights reserved", None),
            ("Copyrighted", None),
            ("", ""),
            (None, None),
        ]:
            self.assertIsNone(
                normalize_license(label, url, allow_cc_by=False),
                f"Should reject {(label, url)} under strict CC0/PD mode",
            )

    def test_allow_cc_by_accepts_pure_cc_by_only(self) -> None:
        accepted = normalize_license(
            "cc-by",
            "https://creativecommons.org/licenses/by/4.0/",
            allow_cc_by=True,
        )
        self.assertIsNotNone(accepted)
        assert accepted is not None
        self.assertEqual(accepted.license_id, "CC-BY-4.0")
        self.assertFalse(accepted.is_cc0_or_pd)
        self.assertTrue(accepted.requires_attribution)

        # Even with allow_cc_by=True, NC/ND/SA/GFDL must still be rejected.
        for forbidden in [
            "cc-by-sa",
            "CC BY-SA 4.0",
            "cc-by-nc",
            "cc-by-nd",
            "CC_BY_NC_4_0",
            "GFDL",
            "All rights reserved",
        ]:
            self.assertIsNone(
                normalize_license(forbidden, allow_cc_by=True),
                f"Should still reject {forbidden} even with allow_cc_by=True",
            )

    def test_format_credit_text(self) -> None:
        lic = normalize_license("cc0")
        assert lic is not None
        self.assertEqual(
            format_credit_text("Maria Silva", "inaturalist", lic),
            "Maria Silva — iNaturalist (CC0-1.0)",
        )
        self.assertEqual(
            format_credit_text("", "gbif", lic),
            "Autor não informado — GBIF (CC0-1.0)",
        )


if __name__ == "__main__":
    unittest.main()
