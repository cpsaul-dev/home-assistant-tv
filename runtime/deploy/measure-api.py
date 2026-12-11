#!/usr/bin/env python3
"""Measure authenticated Home Assistant API availability at fixed intervals."""
import argparse
import getpass
import ipaddress
import json
import sys
import time
from datetime import datetime, timezone
from urllib.error import URLError
from urllib.parse import urlsplit
from urllib.request import HTTPRedirectHandler, ProxyHandler, Request, build_opener


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        return None


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("url", help="Base URL of Home Assistant")
    parser.add_argument("--hours", type=float, default=72)
    parser.add_argument("--interval", type=float, default=30)
    parser.add_argument("--allow-http", action="store_true", help="Use only on an isolated test LAN")
    args = parser.parse_args()
    base = urlsplit(args.url)
    schemes = {"https", "http"} if args.allow_http else {"https"}
    if (base.scheme not in schemes or not base.hostname or base.username is not None
            or base.path not in ("", "/") or base.query or base.fragment):
        parser.error("Provide a base HTTPS URL without credentials or path.")
    if not (0 < args.hours <= 168 and 0 < args.interval <= args.hours * 3600):
        parser.error("Hours must be between 0 and 168; interval must fit within that duration.")

    if base.scheme == "http":
        try:
            address = ipaddress.IPv4Address(base.hostname)
        except ValueError:
            parser.error("HTTP requires a private IPv4 address.")
        labs = ("10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16", "127.0.0.0/8")
        if not any(address in ipaddress.IPv4Network(cidr) for cidr in labs):
            parser.error("HTTP requires a private IPv4 address.")
    if not sys.stdin.isatty():
        parser.error("Use an interactive terminal for the access token.")

    credential = getpass.getpass("Home Assistant access token: ")
    request = Request(args.url.rstrip("/") + "/api/", headers={"Authorization": "Bearer " + credential})
    opener = build_opener(ProxyHandler({}), NoRedirect)
    start = time.monotonic()
    stop = start + args.hours * 3600
    due = start
    checks = successes = 0

    while due < stop:
        time.sleep(max(0, due - time.monotonic()))
        try:
            with opener.open(request, timeout=min(5, args.interval)) as response:
                available = response.status == 200 and json.loads(response.read(4096)).get("message") == "API running."
        except (URLError, OSError, ValueError, AttributeError):
            available = False
        checks += 1
        successes += int(available)
        print(f"{datetime.now(timezone.utc).isoformat()} {'OK' if available else 'FAIL'}", flush=True)
        due = start + checks * args.interval

    percentage = 100.0 * successes / checks
    print(f"{successes}/{checks} successful ({percentage:.4f}%)")
    return 0 if percentage >= 99.9 else 1


if __name__ == "__main__":
    sys.exit(main())
