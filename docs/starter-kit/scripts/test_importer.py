import json
import tempfile
import unittest
from pathlib import Path

from import_upstream import import_examples, import_themes, parse_debloat


class ImporterTests(unittest.TestCase):
    def test_parse_debloat_ignores_comments_and_invalid_lines(self):
        with tempfile.TemporaryDirectory() as temp:
            path = Path(temp) / "debloat.txt"
            path.write_text("# Model / firmware\ncom.vendor.ads\n# leave this\nnot-a-package\ncom.vendor.keep # note\n", encoding="utf-8")
            packages, headers = parse_debloat(path)
            self.assertEqual(packages, ["com.vendor.ads", "com.vendor.keep"])
            self.assertEqual(headers, ["Model / firmware", "leave this"])

    def test_import_never_approves_device_automatically(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            src = root / "source"
            example = src / "examples" / "sample-tv"
            example.mkdir(parents=True)
            (example / "tv.json").write_text(json.dumps({"tv": "Sample TV", "brand": "Acme", "os": "Android TV 12", "notes": "test"}), encoding="utf-8")
            (example / "debloat.txt").write_text("# Sample TV, firmware build-123\ncom.vendor.ads\n", encoding="utf-8")
            out = root / "out"
            records = import_examples(src, out, "commit-sha")
            self.assertEqual(len(records), 1)
            self.assertEqual(records[0]["approvalStatus"], "REVIEW_REQUIRED")
            self.assertEqual(records[0]["firmwareReview"], "REVIEW_REQUIRED")
            self.assertFalse((out / "approved_profiles.json").exists())

    def test_theme_import_requires_config_and_keeps_source_assets(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            theme = root / "themes" / "simple"
            theme.mkdir(parents=True)
            (theme / "config.json").write_text('{"columns": 6}', encoding="utf-8")
            (theme / "CREDITS.md").write_text("credits", encoding="utf-8")
            items = import_themes(root, root / "out")
            self.assertEqual(len(items), 1)
            self.assertTrue((root / "out" / "themes" / "simple" / "CREDITS.md").exists())
            self.assertEqual(items[0]["applyStatus"], "REQUIRES_LAUNCHER_SCHEMA_VALIDATION")


if __name__ == "__main__":
    unittest.main(verbosity=2)
