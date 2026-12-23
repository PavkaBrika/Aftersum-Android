"""Run with python3 -m unittest discover -s scripts -p test_check_localization.py."""
import contextlib
import io
import tempfile
import unittest
import zipfile
from pathlib import Path

from check_localization import LANGUAGES, ROOT, check, gallery, play


class LocalizationTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)
        for name in ("app/src/main/AndroidManifest.xml", "app/src/main/res/xml/locales_config.xml",
                     "docs/localization/wave-1/debug-gaps.txt"):
            dest = self.root / name
            dest.parent.mkdir(parents=True, exist_ok=True)
            dest.write_bytes((ROOT / name).read_bytes())
        self.body = '<string name="debt">%1$s</string><string name="sum">%1$d</string>'
        for layer in ("main", "debug"):
            for tag in ["", *LANGUAGES]:
                self.put(tag, self.body, layer)
        self.put("pt-rPT", '<string name="debt">%1$s</string>')

    def put(self, tag, body, layer="main"):
        folder = self.root / "app/src" / layer / "res" / ("values-" + tag if tag else "values")
        folder.mkdir(parents=True, exist_ok=True)
        (folder / "strings.xml").write_text("<resources>" + body + "</resources>")

    def errors(self):
        errors = []
        with contextlib.redirect_stdout(io.StringIO()):
            check(self.root, errors, set())
        return "\n".join(errors)

    def test_region_inherits_and_sources_overlay(self):
        self.assertEqual("", self.errors())

    def test_missing_and_wrong_arguments(self):
        self.put("es", '<string name="debt">%1$d</string>')
        result = self.errors()
        self.assertIn("main/es: missing 1", result)
        self.assertIn("main/es/debt: arguments", result)

    def test_debug_and_legacy_gaps(self):
        self.put("fr", "", "debug")
        self.assertIn("debug/fr: missing 2", self.errors())

    def test_invalid_arrays_plurals_and_references(self):
        self.put("", self.body + '<string-array name="list"><item>A</item><item>B</item></string-array>'
                 '<plurals name="days"><item quantity="one">A</item><item quantity="other">B</item></plurals>')
        self.put("pl", self.body + '<string-array name="list"><item>@string/gone</item></string-array>'
                 '<plurals name="days"><item quantity="one">A</item></plurals>')
        result = self.errors()
        for message in ("array length", "broken reference", "quantities"):
            self.assertIn(message, result)

    def test_technical_duplicate_empty_and_malformed(self):
        technical = '<string name="constant" translatable="false">RUB</string>'
        self.put("", self.body + technical)
        self.put("vi", self.body + technical + '<string name="sum"> </string>')
        self.put("it", "<string>")
        result = self.errors()
        for message in ("non-translatable", "duplicate", "empty", "mismatched tag"):
            self.assertIn(message, result)

    def test_inline_markup_and_technical_tokens(self):
        self.put("", self.body + '<string name="price"><b>%1$s</b> ₽</string>')
        self.put("vi", self.body + '<string name="price">%1$s ₫</string>')
        result = self.errors()
        self.assertIn("inline markup", result)
        self.assertIn("₽", result)

    def test_brand_after_formatted_separator(self):
        from check_localization import technical_tokens
        self.assertEqual(["Aftersum"], technical_tokens("Reklamsız%1$sAftersum"))
        self.assertEqual([], technical_tokens("Reklamsız%1$sAftersumm"))

    def test_gallery_rejects_stale_archive_and_non_png(self):
        folder = self.root / "screenshots"
        folder.mkdir()
        with zipfile.ZipFile(folder / "aftersum-hi-IN.zip", "w") as archive:
            for name in ("01-month", "02-expense", "03-goal", "04-debt", "05-year"):
                file = folder / (name + ".png")
                file.write_bytes(b"not a picture")
                archive.writestr(file.name, b"stale")
        errors = []
        gallery(self.root, "hi-IN", errors)
        self.assertIn("stale zip", str(errors))
        self.assertIn("expected 1080x1920 PNG", str(errors))

    def test_store_texts_do_not_require_screenshots(self):
        errors = []
        play(ROOT, errors)
        self.assertEqual([], errors)
