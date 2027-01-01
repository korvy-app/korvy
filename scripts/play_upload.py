#!/usr/bin/env python3
"""Upload an .aab to a Google Play track with the Android Publisher API.

Key: ~/.config/play/piano-notes-play.json (the same service account as Piano Notes; never committed).
Runs in the venv at ~/.local/share/play-venv (google-auth, requests); use scripts/play-upload.sh.

  play_upload.py check                          # can the key reach the app? lists tracks
  play_upload.py upload AAB --track TRACK --notes FILE [--draft]
  play_upload.py upload AAB --track TRACK --notes-dir fastlane/metadata/android --code 51   # notes in every language
  play_upload.py listing [--text docs/play/listing.md] [--images fastlane/metadata/android/en-US/images]

TRACK: one or more, comma-separated (e.g. internal,alpha,production): internal, alpha (closed testing), beta (open testing), production, or a custom closed track name.
--draft leaves the release as a draft to review and roll out in Play Console.
"""
import argparse, os, sys

import requests
from google.auth.transport.requests import Request
from google.oauth2 import service_account

PACKAGE = os.environ.get("PLAY_PACKAGE", "app.korvy.launcher")
KEY = os.path.expanduser(os.environ.get("PLAY_KEY", "~/.config/play/piano-notes-play.json"))
API = f"https://androidpublisher.googleapis.com/androidpublisher/v3/applications/{PACKAGE}"
UPLOAD = f"https://androidpublisher.googleapis.com/upload/androidpublisher/v3/applications/{PACKAGE}"


def session():
    creds = service_account.Credentials.from_service_account_file(
        KEY, scopes=["https://www.googleapis.com/auth/androidpublisher"])
    creds.refresh(Request())
    s = requests.Session()
    s.headers["Authorization"] = f"Bearer {creds.token}"
    return s


def ok(r):
    if r.status_code >= 300:
        try:
            msg = r.json()["error"]["message"]
        except Exception:
            msg = r.text[:500]
        sys.exit(f"Play API error {r.status_code}: {msg}")
    return r.json() if r.content else {}


def check(s):
    edit = ok(s.post(f"{API}/edits"))["id"]
    try:
        for t in ok(s.get(f"{API}/edits/{edit}/tracks")).get("tracks", []):
            rel = [f"{r.get('name', '?')} {r.get('versionCodes', [])} {r['status']}" for r in t.get("releases", [])]
            print(f"{t['track']:<12} {'; '.join(rel) or '(empty)'}")
    finally:
        s.delete(f"{API}/edits/{edit}")
    print("Key works: the service account can read the app.")


# fastlane changelog folder -> the Play listing languages that use it
NOTES_LANGS = {"en-US": ["en-US"], "es": ["es-419", "es-US", "es-ES"], "fr": ["fr-FR", "fr-CA"],
               "de": ["de-DE"], "pt-BR": ["pt-BR"]}


def release_notes(notes_file, notes_dir, code):
    """[{language, text}] from one English file, or from fastlane/metadata/android/<lang>/changelogs/<code>.txt."""
    if notes_dir:
        out = []
        for folder, langs in NOTES_LANGS.items():
            path = os.path.join(notes_dir, folder, "changelogs", f"{code}.txt")
            if not os.path.exists(path):
                sys.exit(f"Missing release notes: {path}")
            out += [{"language": lg, "text": open(path).read().strip()} for lg in langs]
    else:
        out = [{"language": "en-US", "text": open(notes_file).read().strip()}]
    for n in out:
        if len(n["text"]) > 500:
            sys.exit(f"Release notes ({n['language']}) are {len(n['text'])} characters; Play allows 500.")
    return out


def upload(s, aab, track, notes_file, draft, notes_dir=None, code_hint=None):
    if code_hint is not None:
        release_notes(notes_file, notes_dir, code_hint)  # fail before the slow upload
    edit = ok(s.post(f"{API}/edits"))["id"]
    try:
        print(f"Uploading {os.path.basename(aab)} ({os.path.getsize(aab) // 1_000_000} MB)…")
        with open(aab, "rb") as f:
            bundle = ok(s.post(f"{UPLOAD}/edits/{edit}/bundles", params={"uploadType": "media"},
                               headers={"Content-Type": "application/octet-stream"}, data=f, timeout=900))
        code = bundle["versionCode"]
        print(f"Uploaded version code {code}")
        release = {"versionCodes": [str(code)], "status": "draft" if draft else "completed",
                   "releaseNotes": release_notes(notes_file, notes_dir, code)}
        for t in track.split(","):
            ok(s.put(f"{API}/edits/{edit}/tracks/{t}", json={"track": t, "releases": [release]}))
        ok(s.post(f"{API}/edits/{edit}:commit"))
        edit = None
        print(f"Committed to '{track}' as {'a draft' if draft else 'a release (sent for review)'}.")
    finally:
        if edit:
            s.delete(f"{API}/edits/{edit}")


def parse_listing(md_path):
    """Title, short and full description from docs/play/listing.md (the repo is the source of truth)."""
    import re
    md = open(md_path).read()
    title = re.search(r"\*\*App name \(30\):\*\* (.+)", md).group(1).strip()
    short = re.search(r"\*\*Short description \(80\):\*\* (.+)", md).group(1).strip()
    full = md.split("**Full description (4000):**", 1)[1].split("**Category:**", 1)[0].strip()
    for name, text, limit in (("title", title, 30), ("short description", short, 80), ("full description", full, 4000)):
        if len(text) > limit:
            sys.exit(f"The {name} is {len(text)} characters; Play allows {limit}.")
    return title, short, full


def listing(s, md_path, images_dir, langs=("en-US",), images=True):
    """Uploads the store text and the screenshots to each of [langs], plus the icon and feature graphic when
    [images_dir] has them, in one edit. Translations without their own images show the default-language ones."""
    title, short, full = parse_listing(md_path)
    edit = ok(s.post(f"{API}/edits"))["id"]
    lang = langs[0]
    try:
        for lg in langs:
            ok(s.put(f"{API}/edits/{edit}/listings/{lg}", json={"language": lg, "title": title,
                "shortDescription": short, "fullDescription": full}))
            print(f"Listing text {lg}: “{title}” ({len(short)} + {len(full)} characters)")
        if not images:
            ok(s.post(f"{API}/edits/{edit}:commit")); edit = None
            print("Store listing saved."); return
        def put_images(lg, kind, files):
            ok(s.delete(f"{API}/edits/{edit}/listings/{lg}/{kind}"))
            for f in files:
                with open(f, "rb") as fh:
                    ok(s.post(f"{UPLOAD}/edits/{edit}/listings/{lg}/{kind}", params={"uploadType": "media"},
                              headers={"Content-Type": "image/png"}, data=fh, timeout=300))
            print(f"{lg} {kind}: {len(files)} uploaded")
        # Icon and feature graphic only where the folder has them (the default language); screenshots go to every
        # listing in the group, so a translated folder (e.g. es → es-419, es-US, es-ES) gets its captioned shots.
        for kind in ("icon", "featureGraphic"):
            f = os.path.join(images_dir, f"{kind}.png")
            if os.path.exists(f): put_images(lang, kind, [f])
        shots = sorted(os.path.join(images_dir, "phoneScreenshots", f) for f in os.listdir(os.path.join(images_dir, "phoneScreenshots")) if f.endswith(".png"))
        if len(shots) > 8: sys.exit(f"{len(shots)} screenshots; Play allows 8.")
        for lg in langs: put_images(lg, "phoneScreenshots", shots)
        ok(s.post(f"{API}/edits/{edit}:commit"))
        edit = None
        print("Store listing saved.")
    finally:
        if edit:
            s.delete(f"{API}/edits/{edit}")


def main():
    p = argparse.ArgumentParser()
    sub = p.add_subparsers(dest="cmd", required=True)
    sub.add_parser("check")
    u = sub.add_parser("upload")
    u.add_argument("aab")
    u.add_argument("--track", required=True)
    g = u.add_mutually_exclusive_group(required=True)
    g.add_argument("--notes", help="one English release-notes file")
    g.add_argument("--notes-dir", help="fastlane/metadata/android: <lang>/changelogs/<versionCode>.txt per language")
    u.add_argument("--code", type=int, help="expected version code, to check --notes-dir before uploading")
    u.add_argument("--draft", action="store_true")
    l = sub.add_parser("listing")
    l.add_argument("--text", default="docs/play/listing.md")
    l.add_argument("--images", default="fastlane/metadata/android/en-US/images")
    l.add_argument("--lang", default="en-US", help="comma-separated Play language codes, e.g. es-419,es-US,es-ES")
    l.add_argument("--no-images", action="store_true", help="text only (translations use the default images)")
    a = p.parse_args()
    s = session()
    if a.cmd == "check":
        check(s)
    elif a.cmd == "listing":
        listing(s, a.text, a.images, tuple(a.lang.split(",")), images=not a.no_images)
    else:
        upload(s, a.aab, a.track, a.notes, a.draft, a.notes_dir, a.code)


if __name__ == "__main__":
    main()
