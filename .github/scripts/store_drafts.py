"""Prepare Google Play and submit the matching RuStore draft for moderation."""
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
RUSTORE_SIGNING_DRAFT = "Aftersum RuStore compatibility APK"
PLAY_CERT = "a39b25d55c8dd87cdbacd357d219dece94ab5f8fad628b488da14f0effe63318"
RU = "https://public-api-m.rustore.ru/public"
VERSIONS = f"/v1/application/{PACKAGE}/version"


def check_google(response):
    if not response.ok:
        raise RuntimeError(f"Google Play HTTP {response.status_code}: {response.text[:1200]}")
    return response


def play_apk(aab, version, apk, track_name):
    credentials = Credentials.from_service_account_info(
        json.loads(os.environ["PLAY_SERVICE_ACCOUNT_JSON"]),
        scopes=["https://www.googleapis.com/auth/androidpublisher"],
    )
    session = AuthorizedSession(credentials)
    base = GOOGLE + PUBLISHER
    edit = check_google(session.post(base + "/edits", json={}, timeout=45)).json()["id"]
    url = f"{base}/edits/{edit}"
    track_url = f"{url}/tracks/{track_name}"
    track = check_google(session.get(track_url, timeout=45)).json()
    technical_upload = track_name == "internal"
    version_code = str(version)
    releases = track.get("releases", [])
    if technical_upload:
        # Replace only the draft created by an earlier RuStore-only run.
        releases = [
            release for release in releases
            if not (release["status"] == "draft"
                    and release.get("name") == RUSTORE_SIGNING_DRAFT
                    and version_code not in release["versionCodes"])
        ]
    already_on_track = any(version_code in release["versionCodes"] for release in releases)
    if not already_on_track and any(release["status"] == "draft" for release in releases):
        check_google(session.delete(url, timeout=45))
        raise RuntimeError(f"Google Play {track_name} already has a draft for another version.")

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

    if not already_on_track:
        draft = {"versionCodes": [version_code], "status": "draft"}
        if technical_upload:
            draft["name"] = RUSTORE_SIGNING_DRAFT
        updated_track = check_google(session.put(
            track_url, json={"track": track_name, "releases": [*releases, draft]}, timeout=45,
        )).json()
        if not any(
            release.get("status") == "draft" and release.get("versionCodes") == [version_code]
            for release in updated_track.get("releases", [])
        ):
            check_google(session.delete(url, timeout=45))
            raise RuntimeError("Google Play did not confirm the Production draft.")
        check_google(session.post(
            url + ":commit", params={"changesInReviewBehavior": "ERROR_IF_IN_REVIEW"}, timeout=120,
        ))
        print(f"Google Play saved versionCode {version} as a draft on {track_name}")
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
    try:
        result = response.json()
    except ValueError:
        response.raise_for_status()
        raise RuntimeError("RuStore returned an invalid JSON response") from None
    if not response.ok or result.get("code") != "OK":
        raise RuntimeError(f"RuStore HTTP {response.status_code}: {result.get('message') or response.reason}")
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


def manual_version(draft, headers):
    detail = ru_request("GET", f"/v2/application/{PACKAGE}/version/{draft}", headers=headers)
    if int(detail["versionId"]) != draft or detail.get("publishType") != "MANUAL":
        raise RuntimeError("Expected the selected RuStore version with manual publication")
    return detail


def upload_ru(draft, file, version):
    headers = ru_headers()
    detail = manual_version(draft, headers)
    if detail["versionStatus"] != "DRAFT":
        raise RuntimeError("The selected RuStore version is no longer a draft")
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


def submit_for_moderation(draft):
    headers = ru_headers()
    status = manual_version(draft, headers)["versionStatus"]
    if status == "DRAFT":
        ru_request("POST", f"{VERSIONS}/{draft}/commit", headers=headers,
                   params={"priorityUpdate": 0})
        for delay in (0, 3, 5, 8, 13):
            time.sleep(delay)
            status = manual_version(draft, headers)["versionStatus"]
            if status != "DRAFT":
                break

    if status not in {"AUTO_CHECK", "TAKEN_FOR_MODERATION", "MODERATION", "READY_FOR_PUBLICATION"}:
        raise RuntimeError(f"RuStore version {draft} did not enter moderation: {status}")
    print(f"RuStore version {draft}: {status} (manual publication)")
    with open(os.environ["GITHUB_STEP_SUMMARY"], "a") as summary:
        print(f"RuStore version ID: {draft}. Status: {status}. Publication: manual.", file=summary)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=["play", "create-draft", "upload-aab", "upload-apk", "moderate"])
    parser.add_argument("--draft", type=int)
    parser.add_argument("--track", choices=["production", "internal"], default="production")
    args = parser.parse_args()
    if args.action in {"upload-aab", "upload-apk", "moderate"} and not args.draft:
        parser.error("--draft is required")

    if args.action == "create-draft":
        create_draft()
    elif args.action == "moderate":
        submit_for_moderation(args.draft)
    else:
        aab, = Path("release-files").glob("*.aab")
        suffix = "" if args.action == "play" else "-rustore"
        match = re.fullmatch(rf"SimpleDebtBook-v[\d.]+\((\d+)\){suffix}-release\.aab", aab.name)
        if not match:
            parser.error(f"Unexpected AAB filename: {aab.name}")
        version = int(match[1])
        apk = aab.with_name(f"Aftersum-{version}-play.apk")
        if args.action == "play":
            play_apk(aab, version, apk, args.track)
            verify_apk(apk, version)
        elif args.action == "upload-aab":
            upload_ru(args.draft, aab, version)
        else:
            verify_apk(apk, version)
            upload_ru(args.draft, apk, version)
