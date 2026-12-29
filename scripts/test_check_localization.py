"""Run with python3 -m unittest discover -s scripts -p test_check_localization.py."""
import contextlib
import io
import tempfile
import unittest
import zipfile
from pathlib import Path

from check_localization import (
    LANGUAGES, PLAY_FIELDS, ROOT, check, check_chinese_fallback, check_listing,
    compiled_resources, gallery, play,
)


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

    def test_brand_with_korean_particle(self):
        from check_localization import technical_tokens
        self.assertEqual(["Aftersum"], technical_tokens("Aftersum에 오신 걸 환영합니다!"))
        self.assertEqual([], technical_tokens("Aftersumm에"))

    def test_new_locales_and_formats(self):
        self.put("nb", '<string name="sum">%2$d</string>')
        self.put("b+zh+Hant", "", "debug")
        self.put("ar", '<string name="debt">%1$d</string>')
        result = self.errors()
        for message in ("main/nb: missing", "main/nb/sum: arguments", "debug/b+zh+Hant: missing",
                        "main/ar/debt: arguments"):
            self.assertIn(message, result)

    def test_arabic_requires_all_forms_and_cjk_only_other(self):
        def body(forms):
            items = "".join(f'<item quantity="{q}">%d</item>' for q in forms)
            return self.body + f'<plurals name="days">{items}</plurals>'
        self.put("", body(["one", "other"]))
        for loc in ("ja", "ko", "b+zh+Hant"):
            self.put(loc, body(["other"]))
            self.assertNotIn(f"main/{loc}/days:", self.errors())
        forms = set("zero one two few many other".split())
        self.put("ar", body(forms))
        self.assertNotIn("main/ar/", self.errors())
        for missing in forms:
            self.put("ar", body(forms - {missing}))
            self.assertIn("main/ar/days: quantities", self.errors())

    def test_wave_two_listing_limits_without_captions(self):
        def problems():
            errors = []
            check_listing(self.root, PLAY_FIELDS, errors)
            return errors
        for field in ("title", "short", "full", "release"):
            (self.root / f"{field}.txt").write_text("Aftersum")
        self.assertEqual([], problems())
        for field, limit in dict(title=30, short=80, full=4000, release=500).items():
            file = self.root / f"{field}.txt"
            file.unlink()
            self.assertIn(str(file), str(problems()))
            file.write_text("Aftersum".ljust(limit + 1, "界"))
            self.assertIn(str(file), str(problems()))
            file.write_text("Aftersum".ljust(limit, "界"))
            self.assertEqual([], problems())

    def test_system_locale_tags_are_distinct_from_store_codes(self):
        config = self.root / "app/src/main/res/xml/locales_config.xml"
        original = config.read_text()
        for tag, invalid in [("nb", "no-NO"), ("zh-Hant", "zh-TW"), ("zh-Hant", "zh")]:
            config.write_text(original.replace(f'"{tag}"', f'"{invalid}"'))
            self.assertIn("unexpected localeConfig", self.errors())
        config.write_text(original)
        manifest = self.root / "app/src/main/AndroidManifest.xml"
        manifest.write_text(manifest.read_text().replace('supportsRtl="true"', 'supportsRtl="false"'))
        self.assertIn("missing supportsRtl", self.errors())

    def test_chinese_fallback_preserves_scripts_and_plural_values(self):
        defaults = '(plurals) size=1\n        other="days"'
        hant = '(plurals) size=1\n        other="天"'
        dump = f"""    resource 0x7f10000d plurals/days
      () {defaults}
      (b+zh+Hant) {hant}
      (b+zh+Hant+CN) {defaults}
      (b+zh+Hant+SG) {defaults}
      (b+zh+Hant+CN-v24) {hant}
      (b+zh+Hant+SG-v24) {hant}"""

        def errors(text):
            result = []
            values = compiled_resources(text)["plurals/days"]
            check_chinese_fallback(values, "days", result)
            return result

        self.assertEqual([], errors(dump))
        for region in ("CN", "SG"):
            key = f"b+zh+Hant+{region}"
            fallback = f"      ({key}) {defaults}"
            override = f"      ({key}-v24) {hant}"
            self.assertIn("API 23", str(errors(dump.replace(fallback, ""))))
            self.assertIn("API 23", str(errors(dump.replace(fallback, fallback.replace("days", "天")))))
            self.assertIn("API 24+", str(errors(dump.replace(override, ""))))
            self.assertEqual([], errors(dump.replace(override, "").replace(defaults, hant)))

    def test_arabic_bidi_scopes_cannot_leak_into_following_text(self):
        for scoped in [r"\u2066%1$s\u2069", "\u2068%1$s\u2069"]:
            self.put("ar", self.body.replace("%1$s", scoped))
            self.assertEqual("", self.errors())
        for broken in [r"\u2066%1$s", "\u2069%1$s\u2068", r"%1$s\u2069"]:
            self.put("ar", self.body.replace("%1$s", broken))
            self.assertIn("unbalanced bidi isolates", self.errors())
