#!/usr/bin/env python3
"""Download a stock Gboard APK (full APK, not a bundle) of one exact variant from APKMirror.

usage: fetch_gboard.py <variant version> <out.apk>
  e.g. fetch_gboard.py 18.5.4.993608717-release-arm64-v8a apk/gboard.apk

APKMirror lists one release per Gboard version (18.5.4.993608717) with many variants
(release / lite_release, per arch, APK / BUNDLE). Only the row whose version is exactly
<variant version> and that is a full nodpi APK is taken. Prints the saved path on success,
exit code 1 when it isn't found.
"""
import http.cookiejar
import re
import sys
import urllib.parse
import urllib.request

from bs4 import BeautifulSoup

APP_PAGE = "https://www.apkmirror.com/apk/google-inc/gboard/"
RELEASE_PREFIXES = ("gboard-the-google-keyboard", "gboard")
UA = "Mozilla/5.0 (X11; Linux x86_64; rv:108.0) Gecko/20100101 Firefox/108.0"
jar = http.cookiejar.CookieJar()
opener = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(jar))


def get(url, binary=False):
    req = urllib.request.Request(url, headers={"User-Agent": UA, "Accept-Language": "en-US,en;q=0.9"})
    with opener.open(req, timeout=60) as r:
        data = r.read()
    return data if binary else data.decode("utf-8", "replace")


def soup(url):
    return BeautifulSoup(get(url), "html.parser")


def fail(msg):
    print(msg, file=sys.stderr)
    sys.exit(1)


def release_pages(base_version):
    """Release page URLs to try: the ones linked from the app page first, then guesses."""
    dashed = base_version.replace(".", "-")
    found = []
    try:
        for a in soup(APP_PAGE).select("a[href]"):
            href = a["href"]
            if re.search(rf"/{re.escape(dashed)}-release/$", href) or re.search(rf"-{re.escape(dashed)}-release/$", href):
                url = urllib.parse.urljoin(APP_PAGE, href)
                if url not in found:
                    found.append(url)
    except Exception as e:
        print(f"apkmirror: app page not readable ({e})", file=sys.stderr)
    for prefix in RELEASE_PREFIXES:
        url = f"{APP_PAGE}{prefix}-{dashed}-release/"
        if url not in found:
            found.append(url)
    return found


def main():
    variant, out = sys.argv[1], sys.argv[2]
    m = re.match(r"^(\d+(?:\.\d+)+)-", variant)
    if not m:
        fail(f"unexpected Gboard version: {variant}")
    base = m.group(1)

    pick = None
    for page in release_pages(base):
        try:
            s = soup(page)
        except Exception as e:
            print(f"apkmirror: {page} not found ({e})", file=sys.stderr)
            continue
        for row in s.select("div.table-row.headerFont"):
            link = row.select_one("a.accent_color[href]") or row.select_one("a[href]")
            if not link or "-download" not in link["href"]:
                continue
            tokens = [t.strip() for t in row.get_text("\n").split("\n") if t.strip()]
            # Full APK only: a bundle would have to be merged and re-signed, losing Google's signature
            if variant in tokens and "APK" in tokens and "BUNDLE" not in tokens and "nodpi" in tokens:
                pick = urllib.parse.urljoin("https://www.apkmirror.com", link["href"])
                break
        if pick:
            break
    if not pick:
        fail(f"apkmirror: no full nodpi APK of {variant}")

    s = soup(pick)
    btn = s.select_one("a.downloadButton[href]") or s.select_one("a.btn[href]")
    if not btn:
        fail("apkmirror: download button not found")
    s = soup(urllib.parse.urljoin("https://www.apkmirror.com", btn["href"]))
    final = s.select_one('a[rel="nofollow"][href*="download.php"]') or s.select_one('span > a[rel="nofollow"][href]')
    if not final:
        fail("apkmirror: final download link not found")
    data = get(urllib.parse.urljoin("https://www.apkmirror.com", final["href"]), binary=True)
    if data[:2] != b"PK":
        fail(f"apkmirror: not a zip file (got {len(data)} bytes, probably a block page)")
    with open(out, "wb") as f:
        f.write(data)
    print(out)


if __name__ == "__main__":
    try:
        main()
    except SystemExit:
        raise
    except Exception as e:
        fail(f"apkmirror: {e}")
