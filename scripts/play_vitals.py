#!/usr/bin/env python3
"""Read Android vitals (crashes and ANRs) from the Play Developer Reporting API.

Same service account as play_upload.py (needs "View app information" in Play Console and the
Play Developer Reporting API enabled in its Google Cloud project). Run with the play venv:

  ~/.local/share/play-venv/bin/python scripts/play_vitals.py issues [--days 7]
  ~/.local/share/play-venv/bin/python scripts/play_vitals.py reports ISSUE_ID [--n 3]
  ~/.local/share/play-venv/bin/python scripts/play_vitals.py rates [--days 14]
"""
import argparse, json, os, sys
from datetime import date, timedelta

import requests
from google.auth.transport.requests import Request
from google.oauth2 import service_account

PACKAGE = os.environ.get("PLAY_PACKAGE", "app.korvy.launcher")
KEY = os.path.expanduser(os.environ.get("PLAY_KEY", "~/.config/play/piano-notes-play.json"))
API = "https://playdeveloperreporting.googleapis.com/v1beta1"
APP = f"apps/{PACKAGE}"


def session():
    creds = service_account.Credentials.from_service_account_file(
        KEY, scopes=["https://www.googleapis.com/auth/playdeveloperreporting"])
    creds.refresh(Request())
    s = requests.Session()
    s.headers["Authorization"] = f"Bearer {creds.token}"
    return s


def ok(r):
    if r.status_code >= 300:
        sys.exit(f"Reporting API error {r.status_code}: {r.text[:800]}")
    return r.json()


def interval(days):
    end = date.today()
    start = end - timedelta(days=days)
    return {"interval.startTime.year": start.year, "interval.startTime.month": start.month,
            "interval.startTime.day": start.day, "interval.endTime.year": end.year,
            "interval.endTime.month": end.month, "interval.endTime.day": end.day}


def issues(s, days):
    params = {"pageSize": 50, **interval(days)}
    out = ok(s.get(f"{API}/{APP}/errorIssues:search", params=params))
    for i in out.get("errorIssues", []):
        print(json.dumps({k: i.get(k) for k in ("name", "type", "cause", "location", "errorReportCount",
                                                "distinctUsers", "firstAppVersion", "lastAppVersion",
                                                "lastErrorReportTime", "firstOsVersion", "lastOsVersion")}))
    if not out.get("errorIssues"):
        print("No error issues in the last", days, "days.")


def reports(s, issue, n):
    params = {"pageSize": n, "filter": f"errorIssueId = {issue}", **interval(30)}
    out = ok(s.get(f"{API}/{APP}/errorReports:search", params=params))
    for r in out.get("errorReports", []):
        print("=" * 80)
        print(r.get("type"), r.get("eventTime"), json.dumps(r.get("deviceModel")), r.get("osVersion"),
              "appVersion", r.get("appVersion"))
        print(r.get("reportText", "")[:6000])


def rates(s, days):
    end = date.today() - timedelta(days=1)
    start = end - timedelta(days=days)
    for metric_set, metrics in (("crashRateMetricSet", ["crashRate", "userPerceivedCrashRate", "distinctUsers"]),
                                ("anrRateMetricSet", ["anrRate", "userPerceivedAnrRate", "distinctUsers"])):
        body = {"timelineSpec": {"aggregationPeriod": "DAILY",
                                 "startTime": {"year": start.year, "month": start.month, "day": start.day,
                                               "timeZone": {"id": "America/Los_Angeles"}},
                                 "endTime": {"year": end.year, "month": end.month, "day": end.day,
                                             "timeZone": {"id": "America/Los_Angeles"}}},
                "dimensions": ["versionCode"], "metrics": metrics, "pageSize": 200}
        out = ok(s.post(f"{API}/{APP}/{metric_set}:query", json=body))
        print(f"--- {metric_set}")
        for row in out.get("rows", []):
            t = row["startTime"]
            dims = {d["dimension"]: d.get("stringValue", d.get("int64Value")) for d in row.get("dimensions", [])}
            vals = {m["metric"]: m.get("decimalValue", {}).get("value") for m in row.get("metrics", [])}
            print(f"{t['year']}-{t['month']:02d}-{t['day']:02d} v{dims.get('versionCode')} {vals}")


if __name__ == "__main__":
    p = argparse.ArgumentParser()
    sub = p.add_subparsers(dest="cmd", required=True)
    a = sub.add_parser("issues"); a.add_argument("--days", type=int, default=7)
    b = sub.add_parser("reports"); b.add_argument("issue"); b.add_argument("--n", type=int, default=3)
    c = sub.add_parser("rates"); c.add_argument("--days", type=int, default=14)
    args = p.parse_args()
    s = session()
    if args.cmd == "issues":
        issues(s, args.days)
    elif args.cmd == "reports":
        reports(s, args.issue, args.n)
    else:
        rates(s, args.days)
