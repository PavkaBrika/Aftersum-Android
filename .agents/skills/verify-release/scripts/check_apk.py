"""Verify an Android APK against independent release metadata, without installing it."""
import argparse
import hashlib
from pathlib import Path
import re
import subprocess
import sys


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("--tools", type=Path, required=True, help="SDK build-tools version directory")
    parser.add_argument("--package", required=True)
    parser.add_argument("--code", type=int, required=True)
    parser.add_argument("--name", required=True)
    parser.add_argument("--certificate", required=True, help="Expected signer SHA-256")
    args = parser.parse_args()
    expected = args.certificate.replace(":", "").lower()
    if not re.fullmatch("[0-9a-f]{64}", expected):
        parser.error("Supply a SHA-256 certificate fingerprint in hex")
    apk = args.apk.resolve()

    def run(tool, *command):
        return subprocess.run([str(args.tools.resolve() / tool), *command, str(apk)],
                              capture_output=True, text=True, timeout=90, check=True).stdout

    try:
        digest = hashlib.sha256()
        with apk.open("rb") as stream:
            for chunk in iter(lambda: stream.read(1024 * 1024), b""):
                digest.update(chunk)
        print("APK SHA-256:", digest.hexdigest())
        manifest = run("aapt", "dump", "badging")
        signatures = run("apksigner", "verify", "--print-certs")
    except (OSError, subprocess.SubprocessError, UnicodeError) as error:
        parser.error(f"Could not verify APK ({type(error).__name__}). Check tools, file and signature.")
    fields = re.search(r"^package: name='([^']+)' versionCode='([0-9]+)' versionName='([^']*)'", manifest, re.M)
    signers = re.findall(r"^Signer #\d+ certificate SHA-256 digest: ([0-9a-fA-F]{64})$", signatures, re.M)
    if not fields or not signers:
        parser.error("Missing package metadata or signer")
    package, code, name = fields.groups()
    print(f"package={package} versionCode={code} versionName={name}")
    checks = {
        "package": package == args.package,
        "code": int(code) == args.code,
        "name": name == args.name,
        "not_debuggable": "application-debuggable" not in manifest.splitlines(),
        "signer": [s.lower() for s in signers] == [expected],
    }
    for key, passed in checks.items():
        print(key, "OK" if passed else "FAILED")
    return int(not all(checks.values()))


if __name__ == "__main__":
    sys.exit(main())
