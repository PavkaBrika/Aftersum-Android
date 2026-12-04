"""Prepare store drafts using the signed bundle from the same release run."""
import argparse
import base64
import hashlib
import json
import os
import re
import subprocess
import time
from datetime import datetime, timezone
from pathlib import Path
from urllib.parse import quote

import requests
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import padding
from google.auth.transport.requests import AuthorizedSession
from google.oauth2.service_account import Credentials

PACKAGE = "com.breckneck.debtbook"
GOOGLE = "https://androidpublisher.googleapis.com"
PUBLISHER = f"/androidpublisher/v3/applications/{PACKAGE}"
PLAY_CERT = "a39b25d55c8dd87cdbacd357d219dece94ab5f8fad628b488da14f0effe63318"
RU = "https://public-api-m.rustore.ru/public"
VERSIONS = f"/v1/application/{PACKAGE}/version"


def check_google(response):
    if not response.ok:
        raise RuntimeError(f"Google Play HTTP {response.status_code}: {response.text[:1200]}")
    return response


def play_apk(aab, version, apk):
    credentials = Credentials.from_service_account_info(
        json.loads(os.environ["PLAY_SERVICE_ACCOUNT_JSON"]),
        scopes=["https://www.googleapis.com/auth/androidpublisher"],
    )
    session = AuthorizedSession(credentials)
    base = GOOGLE + PUBLISHER
    edit = check_google(session.post(base + "/edits", json={}, timeout=45)).json()["id"]
    url = f"{base}/edits/{edit}"
    with aab.open("rb") as binary:
        checksum = hashlib.file_digest(binary, "sha256").hexdigest()
    bundles = check_google(session.get(url + "/bundles", timeout=45)).json()
    bundle = next((b for b in bundles.get("bundles", []) if b["versionCode"] == version), None)
    if bundle is None:
        with aab.open("rb") as file:
            bundle = check_google(session.post(
                f"{GOOGLE}/upload{PUBLISHER}/edits/{edit}/bundles",
                params={"uploadType": "media"}, headers={"Content-Type": "application/octet-stream"},
                data=file, timeout=300,
            )).json()
    if bundle["versionCode"] != version or bundle["sha256"].lower() != checksum:
        raise RuntimeError("Play has a different AAB for this versionCode.")

    track_url = url + "/tracks/internal"
    track = check_google(session.get(track_url, timeout=45)).json()
    releases = track.get("releases", [])
    if not any(str(version) in release["versionCodes"] for release in releases):
        if any(release["status"] == "draft" for release in releases):
            raise RuntimeError("Internal track already has another draft. Resolve it in Play Console.")
        releases.append({"versionCodes": [str(version)], "status": "draft"})
        check_google(session.put(track_url, json={"track": "internal", "releases": releases}, timeout=45))
        check_google(session.post(url + ":commit", timeout=120))
    else:
        check_google(session.delete(url, timeout=45))  # Discard our read-only edit.

    generated = f"{base}/generatedApks/{version}"
    for attempt in range(60):
        response = session.get(generated, timeout=45)
        if response.status_code not in (404, 429, 500, 502, 503, 504):
            groups = check_google(response).json().get("generatedApks", [])
            for group in groups:
                fingerprint = group["certificateSha256Hash"]
                if (fingerprint.replace(":", "").lower() != PLAY_CERT
                        and fingerprint != base64.b64encode(bytes.fromhex(PLAY_CERT)).decode()):
                    continue
                download = group.get("generatedUniversalApk", {}).get("downloadId")
                if download:
                    link = f"{generated}/downloads/{quote(download, safe='')}:download"
                    with session.get(link, params={"alt": "media"}, stream=True, timeout=180) as binary:
                        check_google(binary)
                        with apk.open("wb") as out:
                            for chunk in binary.iter_content(1024 * 1024):
                                out.write(chunk)
                    return
        if attempt < 59:
            time.sleep(15)
    raise RuntimeError("Play has not returned a universal APK with the expected certificate; rerun failed jobs.")


def verify_apk(apk, version):
    tools = Path(os.environ["ANDROID_HOME"]) / "build-tools/36.0.0"
    certs = subprocess.check_output([tools / "apksigner", "verify", "--print-certs", apk], text=True)
    signers = re.findall(r"^Signer #\d+ certificate SHA-256 digest: (\w+)$", certs, re.M)
    if signers != [PLAY_CERT]:
        raise RuntimeError("Downloaded APK signature does not match the RuStore 5.x certificate.")
    manifest = subprocess.check_output([tools / "aapt", "dump", "badging", apk], text=True)
    if not manifest.startswith(f"package: name='{PACKAGE}' versionCode='{version}' "):
        raise RuntimeError("Downloaded APK has a different package or versionCode.")


def ru_request(method, path, **kwargs):
    # The -m API serves a chain rooted in the CA linked by RuStore.
    ca = Path(__file__).with_name("rustore-root.pem")
    response = requests.request(method, RU + path, timeout=300, verify=str(ca),
                                allow_redirects=False, **kwargs)
    response.raise_for_status()
    result = response.json()
    if result.get("code") != "OK":
        raise RuntimeError(f"RuStore: {result.get('message', 'unknown error')}")
    return result.get("body")


def ru_headers():
    key_id = os.environ["RUSTORE_KEY_ID"]
    stamp = datetime.now(timezone.utc).isoformat(timespec="milliseconds")
    key = serialization.load_der_private_key(base64.b64decode(os.environ["RUSTORE_PRIVATE_KEY"]), None)
    signature = key.sign((key_id + stamp).encode(), padding.PKCS1v15(), hashes.SHA512())
    token = ru_request("POST", "/auth/", json={
        "keyId": key_id, "timestamp": stamp, "signature": base64.b64encode(signature).decode(),
    })
    return {"Public-Token": token["jwe"]}


def create_draft():
    headers = ru_headers()
    drafts = ru_request("GET", VERSIONS, headers=headers,
                        params={"versionStatuses": "DRAFT", "page": 0, "size": 1})
    if drafts["totalElements"] != 0:
        raise RuntimeError("RuStore already has a draft. Creating another may delete it. Resolve it in the console.")
    draft = int(ru_request("POST", VERSIONS, headers=headers, json={"publishType": "MANUAL"}))
    print(f"RuStore draft {draft}", flush=True)
    with open(os.environ["GITHUB_OUTPUT"], "a") as out:
        print(f"draft={draft}", file=out)


def upload_ru(draft, file, version):
    headers = ru_headers()
    detail = ru_request("GET", f"/v2/application/{PACKAGE}/version/{draft}", headers=headers)
    if detail["versionStatus"] != "DRAFT" or int(detail["versionId"]) != draft:
        raise RuntimeError("The selected RuStore version is no longer the expected draft.")
    main = file.suffix == ".aab"
    for item in detail.get("packages") or []:
        if item.get("fileName") == file.name:
            if (int(item["verCode"]) == version and int(item["size"]) == file.stat().st_size
                    and item.get("isMainApk") is main):
                print(f"Already uploaded: {file.name}")
                return
            raise RuntimeError(f"Conflicting package in RuStore: {file.name}")
    with file.open("rb") as binary:
        ru_request("POST", f"{VERSIONS}/{draft}/{file.suffix[1:]}", headers=headers,
                   params={} if main else {"isMainApk": "false", "servicesType": "Unknown"},
                   files={"file": (file.name, binary, "application/octet-stream")})
    print(f"RuStore accepted {file.name} for draft {draft}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=["play", "create-draft", "upload"])
    parser.add_argument("--draft", type=int)
    parser.add_argument("--distribution", choices=["play", "rustore"], default="play")
    args = parser.parse_args()
    if args.action == "create-draft":
        create_draft()
    else:
        aab, = Path("release-files").glob("*.aab")
        suffix = "-rustore" if args.action == "upload" and args.distribution == "rustore" else ""
        match = re.fullmatch(rf"SimpleDebtBook-v[\d.]+\((\d+)\){suffix}-release\.aab", aab.name)
        if not match:
            parser.error(f"Unexpected AAB filename: {aab.name}")
        version = int(match[1])
        apk = aab.with_name(f"Aftersum-{version}-play.apk")
        if args.action == "play":
            play_apk(aab, version, apk)
            verify_apk(apk, version)
        else:
            if not args.draft:
                parser.error("--draft is required for upload")
            verify_apk(apk, version)
            upload_ru(args.draft, aab, version)
            upload_ru(args.draft, apk, version)
