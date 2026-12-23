#!/usr/bin/env python3
"""Check Aftersum resources and Google Play copy. Run from any directory."""
import argparse
import collections
from pathlib import Path
import re
import struct
import subprocess
import sys
import xml.etree.ElementTree as ET
import zipfile

ROOT = Path(__file__).resolve().parents[1]
LANGUAGES = "en ru de fr es pl pt tr kk uk it in hi vi".split()
REGIONS = {"en-rUS": "en", "pt-rPT": "pt"}
PLAY = "es-419 es-ES pt-BR pt-PT tr-TR kk uk pl-PL it-IT id hi-IN vi".split()
ARG = re.compile(r"%(?:(\d+)\$)?[-#+ 0,(<]*\d*(?:\.\d+)?([tT]?.)")
REF = re.compile(r"@(string|array|plurals)/([\w.]+)")
MARKUP = re.compile(r'</?(?:u|a|b|i)(?:\s[^>]*)?>')
TECH = re.compile(r"₽|Storage/Documents/DebtBookFiles|UTF-8|\b(?:RUB|EUR|CSV|Robokassa|Aftersum)\b")
TYPES = {"string", "plurals", "string-array"}


def technical_tokens(text):
    # A placeholder can supply the space before a name, e.g. Reklamsız%1$sAftersum.
    return TECH.findall(ARG.sub(" ", text))


def parts(node):
    return list(node) if node.tag != "string" else [node]


def content(node):
    return "".join(node.itertext()).strip()


def args(text):
    implicit = 0
    result = []
    for match in ARG.finditer(text):
        index, kind = match.groups()
        if index is None and kind not in ("%", "n"):
            implicit += 1
            index = str(implicit)
        result.append((index or "", kind))
    return sorted(result)


def load(path, errors):
    """A source set may replace a resource in a lower-priority set."""
    configs = collections.defaultdict(dict)
    for file in sorted(path.glob("**/*.xml")):
        try:
            tree = ET.parse(file)
        except ET.ParseError as exc:
            errors.append(f"{file}: {exc}")
            continue
        if not file.parent.name.startswith("values"):
            continue
        config = file.parent.name.removeprefix("values").lstrip("-")
        for item in tree.getroot():
            if item.tag in TYPES:
                if not item.get("name"):
                    errors.append(f"{file}: unnamed resource")
                    continue
                key = (item.tag, item.attrib["name"])
                if key in configs[config]:
                    errors.append(f"{file}: duplicate {key}")
                configs[config][key] = item
    return configs


def translated(node):
    return node.get("translatable") != "false" and not all(
        REF.fullmatch(content(part)) for part in parts(node)
    )


# Preserve XLIFF ids, the associated format arguments and inline styles.
def inline(node):
    return sorted((child.tag, sorted(child.attrib.items()), args(content(child)))
                  for child in node.iter() if child is not node)


def compare(base, item, loc, label, errors, warnings):
    if not parts(item):
        errors.append(f"{label}: empty collection")
    if base.get("translatable", "true") != item.get("translatable", "true"):
        errors.append(f"{label}: translatable attribute")
    if base.get("formatted", "true") != item.get("formatted", "true"):
        errors.append(f"{label}: formatted attribute")
    if base.tag == "plurals":
        quantities = [x.get("quantity") for x in item]
        required = {"other"}
        if loc not in ("in", "vi"):
            required.add("one")
        if loc in ("pt", "es", "it"):
            required.add("many")
        if loc in ("pl", "uk", "ru"):
            required.update(("few", "many"))
        if not required.issubset(quantities) or len(set(quantities)) != len(quantities):
            errors.append(f"{label}: quantities {quantities}")
        pairs = [(base.find("item[@quantity='other']"), part) for part in item]
    else:
        if len(parts(base)) != len(parts(item)):
            errors.append(f"{label}: array length")
        pairs = zip(parts(base), parts(item))
    for before, after in pairs:
        if before is None:
            continue
        src, dst = content(before), content(after)
        if not dst:
            errors.append(f"{label}: empty")
        if inline(before) != inline(after):
            errors.append(f"{label}: inline markup")
        if args(src) != args(dst) or src.count('%') != dst.count('%'):
            errors.append(f"{label}: arguments {args(src)} -> {args(dst)}")
        if REF.findall(src) != REF.findall(dst):
            errors.append(f"{label}: changed reference")
        if loc not in ("en", "ru", "fr", "de"):
            src, dst = src.replace(r"\n", "\n"), dst.replace(r"\n", "\n")
            for tokens in (technical_tokens, MARKUP.findall):
                original, localized = tokens(src), tokens(dst)
                if sorted(original) != sorted(localized):
                    errors.append(f"{label}: {original} -> {localized}")
            if src.count("\n") != dst.count("\n"):
                errors.append(f"{label}: line breaks")
        if loc != "en" and not REF.fullmatch(src) and (src == dst and re.search("[a-zA-Z]{3}", ARG.sub("", src))
                            or len(dst) > max(45, 2 * len(src))
                            or loc not in ("ru", "uk", "kk") and re.search("[а-яА-Я]{2}", dst)
                            or re.search(r"\b(?:your|choose|record the|the |you |purchase terms)\b", dst, re.I)):
            warnings.add(f"{label}: {dst}")


def check(root, errors, warnings):
    paths = root / "app/src"
    layers = {s: load(paths / s / "res", errors) for s in ("main", "debug", "release", "play", "rustore")}
    # Only Kotlin sources are added for the distribution in app/build.gradle.
    for store in ("play", "rustore"):
        if layers[store]:
            errors.append(f"{store}: res directory is not wired into the Gradle source set")
    for source in ("main", "debug", "release"):
        configs = layers[source]
        if not configs and source == "release":
            continue
        default = layers["main"][""] | configs[""]
        required = {k for k, node in configs[""].items() if translated(node)}
        print(source, dict(collections.Counter(k[0] for k in required)))
        if not required:
            errors.append(f"missing {source} resources")
        if source == "main":
            # Lint requires explicit English in complete files and the consent alias for each locale.
            for key in required:
                if key[1].startswith("preset_") and key not in configs["en"]:
                    errors.append(f"main/en: missing {key}")
            if ("string", "remove_ads_purchase_consent") in default:
                required.add(("string", "remove_ads_purchase_consent"))
        for loc in LANGUAGES:
            if loc == "en":
                continue
            missing = required - configs[loc].keys()
            if source == "debug" and loc in ("de", "fr"):
                known = root / "docs/localization/wave-1/debug-gaps.txt"
                missing = {k for k in missing if k[1] not in known.read_text().splitlines()}
            if missing:
                errors.append(f"{source}/{loc}: missing {len(missing)}: {sorted(missing)[:4]}")
        for config, values in configs.items():
            loc = REGIONS.get(config, config) or "en"
            for key, item in values.items():
                label = f"{source}/{config or 'default'}/{key[1]}"
                if key not in default:
                    errors.append(f"{label}: no base key")
                    continue
                base = default[key]
                if config and base.get("translatable") == "false":
                    errors.append(f"{label}: non-translatable")
                if config and not translated(base) and base.tag == "string-array":
                    errors.append(f"{label}: reference-only array")
                if not translated(base) and base.tag == "string" and config and loc == "ru":
                    # Legacy consent overrides inline the link instead of using the alias.
                    base = default.get(("string", content(base).removeprefix("@string/")), base)
                compare(base, item, loc, label, errors, warnings)
                for part in parts(item):
                    for typ, name in REF.findall(content(part)):
                        if ("string-array" if typ == "array" else typ, name) not in default:
                            errors.append(f"{label}: broken reference {name}")
    main = layers["main"]
    if not main["pt-rPT"] or any(layer["id"] or layer["id-rID"] for layer in layers.values()):
        errors.append("expected pt-rPT overrides and only values-in for Indonesian")

    namespace = "{http://schemas.android.com/apk/res/android}"
    try:
        manifest = ET.parse(paths / "main/AndroidManifest.xml").find("application")
        if manifest is None or manifest.get(namespace + "localeConfig") != "@xml/locales_config":
            errors.append("missing localeConfig in AndroidManifest.xml")
        config = ET.parse(paths / "main/res/xml/locales_config.xml")
        tags = [node.get(namespace + "name", "") for node in config.findall("locale")]
        expected = (set(LANGUAGES) - {"pt", "in"}) | {"pt-BR", "pt-PT", "id"}
        if sorted(tags) != sorted(expected):
            errors.append(f"unexpected localeConfig: {tags}")
    except (OSError, ET.ParseError) as exc:
        errors.append(str(exc))


def apk(root, artifact, aapt, errors):
    """Check compiled debug resources, including qualifiers normalized by AAPT2."""
    def dump(*args):
        return subprocess.check_output([aapt, "dump", *args], text=True)

    table = collections.defaultdict(set)
    current = None
    for line in dump("resources", artifact).splitlines():
        resource = re.match(r"    resource \S+ (\S+)", line)
        if resource:
            current = resource[1]
        config = re.match(r"      \(([^)]*)\) ", line)
        if config and current:
            table[current].add(config[1])
    manifest = dump("xmltree", artifact, "--file", "AndroidManifest.xml")
    xml = dump("xmltree", artifact, "--file", "res/xml/locales_config.xml")
    if ":localeConfig(" not in manifest:
        errors.append(f"{artifact}: missing manifest localeConfig")
    config = root / "app/src/main/res/xml/locales_config.xml"
    for node in ET.parse(config).findall("locale"):
        name = node.get("{http://schemas.android.com/apk/res/android}name")
        if f'="{name}"' not in xml:
            errors.append(f"{artifact}: missing locale {name}")
    for layer in ("main", "debug"):
        checked = 0
        for loc, items in load(root / "app/src" / layer / "res", errors).items():
            for typ, key in items:
                entry = ("array" if typ == "string-array" else typ) + "/" + key
                if loc not in table[entry]:
                    errors.append(f"{artifact}: no compiled {loc or 'default'} {entry}")
                checked += 1
        print(artifact, layer, checked, "configurations checked")


def gallery(folder, code, errors):
    expected = ["01-month.png", "02-expense.png", "03-goal.png", "04-debt.png", "05-year.png"]
    shots = folder / "screenshots"
    try:
        with zipfile.ZipFile(shots / f"aftersum-{code}.zip") as archive:
            if sorted(archive.namelist()) != expected:
                errors.append(f"{code}: wrong gallery contents")
                return
            for file in expected:
                png = (shots / file).read_bytes()
                if png[:8] != b"\x89PNG\r\n\x1a\n" or png[16:24] != struct.pack(">II", 1080, 1920):
                    errors.append(f"{code}/{file}: expected 1080x1920 PNG")
                if archive.read(file) != png:
                    errors.append(f"{code}/{file}: stale zip")
    except (OSError, zipfile.BadZipFile) as exc:
        errors.append(f"{code}: {exc}")


def play(root, errors):
    for code in PLAY:
        folder = root / "docs/localization/wave-1" / code
        for field, limit in dict(title=30, short=80, full=4000, release=500, captions=500).items():
            file = folder / (field + ".txt")
            text = file.read_text().strip() if file.exists() else ""
            if not 0 < len(text) <= limit or field == "title" and "Aftersum" not in text:
                errors.append(f"{file}: {len(text)} characters")
            if field == "captions" and (len(text.splitlines()) != 5 or not all(map(str.strip, text.splitlines()))):
                errors.append(f"{code}: expected five captions")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--play", action="store_true")
    parser.add_argument("--galleries", action="store_true", help="Verify locally exported screenshots in build/wave-1")
    parser.add_argument("--warnings", action="store_true")
    parser.add_argument("--apk", action="append", default=[], help="debug APK to verify (repeatable)")
    parser.add_argument("--aapt2", default="aapt2")
    options = parser.parse_args()
    errors, warnings = [], set()
    check(ROOT, errors, warnings)
    if options.play:
        play(ROOT, errors)
    if options.galleries:
        for code in PLAY:
            gallery(ROOT / "build/wave-1" / code, code, errors)
    if not errors:
        for artifact in options.apk:
            apk(ROOT, artifact, options.aapt2, errors)
    if options.warnings:
        for warning in sorted(warnings):
            print("review", warning)
    for error in errors:
        print("ERROR", error)
    print(f"{len(errors)} errors, {len(warnings)} review items (--warnings)")
    sys.exit(bool(errors))
