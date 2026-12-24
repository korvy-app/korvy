#!/usr/bin/env python3
"""List recent Google Play reviews with text (the API only returns the last 7 days) and any developer reply.

  ~/.local/share/play-venv/bin/python scripts/play_reviews.py

Read-only. Replying is done in Play Console (or reviews.reply, only when the owner asks).
"""
import os, sys
from datetime import datetime, timezone

sys.path.insert(0, os.path.dirname(__file__))
from play_upload import API, ok, session  # noqa: E402


def main():
    s = session()
    token, n = None, 0
    while True:
        params = {"maxResults": 100, **({"token": token} if token else {})}
        out = ok(s.get(f"{API}/reviews", params=params))
        for r in out.get("reviews", []):
            n += 1
            for c in r.get("comments", []):
                if "userComment" in c:
                    u = c["userComment"]
                    t = datetime.fromtimestamp(int(u["lastModified"]["seconds"]), timezone.utc)
                    print("=" * 70)
                    print(f"{r['reviewId']}  {r.get('authorName', '?')}  {u.get('starRating')}*  {t:%Y-%m-%d %H:%M}Z  "
                          f"v{u.get('appVersionName', '?')}  {u.get('deviceMetadata', {}).get('productName', u.get('device', ''))}"
                          f"  lang={u.get('reviewerLanguage', '?')}")
                    print(u.get("text", "").strip())
                if "developerComment" in c:
                    print("  -> reply:", c["developerComment"].get("text", "").strip())
        token = out.get("tokenPagination", {}).get("nextPageToken")
        if not token:
            break
    print(f"\n{n} reviews with text in the last 7 days.")


if __name__ == "__main__":
    main()
