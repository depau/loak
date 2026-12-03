#!/usr/bin/env python3
"""Builds repo.loak.app from Lo'ak's GitHub releases: the feeds apps and package managers
read, and stable download links for the website.

    build-repo-site.py OUTDIR

Rebuilt whole on every deploy (the latest release and the `nightly` release are the only
state), so it can be redeployed at any time:

    /altstore/stable.json, /altstore/nightly.json   AltSources (the releases' app-repo.json)
    /flatpak/loak.flatpakrepo, /flatpak/index/static  the Flatpak OCI remote (stable only)
    /{stable,nightly}/<key>       302 to that release's asset, e.g. /stable/android.apk
    /{stable,nightly}/            302 to the release page
    /{stable,nightly}/release.json  {"version", "date", "url"}

Needs the GitHub CLI with GH_TOKEN, and GITHUB_REPOSITORY (default loakapp/loak).
"""

import json
import os
import pathlib
import re
import subprocess
import sys

REPO = os.environ.get("GITHUB_REPOSITORY", "loakapp/loak")
SITE = "https://repo.loak.app"


def gh(*args: str) -> str:
	return subprocess.run(["gh", *args], check=True, capture_output=True, text=True).stdout


def release(tag: str | None) -> dict | None:
	"""The release (the latest one when tag is None), or None if there's none yet."""
	path = f"repos/{REPO}/releases/" + (f"tags/{tag}" if tag else "latest")
	try:
		return json.loads(gh("api", path))
	except subprocess.CalledProcessError as error:
		if "404" in error.stderr:
			return None
		raise


def asset_key(name: str) -> str | None:
	"""The stable name a download goes by on repo.loak.app, or None for metadata files."""
	if name.endswith(".blockmap"):
		return None
	if name.endswith(".apk"):
		return "android.apk"
	if name.endswith(".ipa"):
		return "ios.ipa"
	# installers and Flatpak bundles: loak-<version>-linux-x86_64.AppImage -> linux-x86_64.AppImage
	if match := re.fullmatch(r"loak-\d+\.\d+\.\d+-(.+)", name):
		return match.group(1)
	# portable archives: Loak-[nightly-<date>-<sha>-]X64-Linux.tar.gz -> X64-Linux.tar.gz
	if match := re.fullmatch(r"Loak-(?:nightly-\d+-[0-9a-f]+-)?((?:X64|ARM64)-\w+\.(?:tar\.gz|zip))", name):
		return match.group(1)
	return None


def version_of(rel: dict) -> str:
	if match := re.fullmatch(r"v(\d+\.\d+\.\d+)", rel["tag_name"]):
		return match.group(1)
	# the nightly's tag is `nightly`: its installers carry the version
	for asset in rel["assets"]:
		if match := re.fullmatch(r"loak-(\d+\.\d+\.\d+)-.+", asset["name"]):
			return match.group(1)
	return ""


def channel(out: pathlib.Path, name: str, rel: dict, redirects: list[str]) -> None:
	(out / name).mkdir(parents=True, exist_ok=True)
	info = {"version": version_of(rel), "date": rel["published_at"], "url": rel["html_url"]}
	(out / name / "release.json").write_text(json.dumps(info, indent=2) + "\n")
	keys = {}
	for asset in rel["assets"]:
		key = asset_key(asset["name"])
		if key and key not in keys:
			keys[key] = asset["browser_download_url"]
	redirects += [f"/{name}/{key} {url} 302" for key, url in sorted(keys.items())]
	redirects += [f"/{name} {rel['html_url']} 302", f"/{name}/ {rel['html_url']} 302"]

	assets = {asset["name"] for asset in rel["assets"]}
	if "app-repo.json" in assets:
		gh("release", "download", rel["tag_name"], "--repo", REPO, "--pattern", "app-repo.json",
			"--output", str(out / "altstore" / f"{name}.json"), "--clobber")
	if name == "stable" and "flatpak-index.json" in assets:
		gh("release", "download", rel["tag_name"], "--repo", REPO, "--pattern", "flatpak-index.json",
			"--output", str(out / "flatpak" / "index" / "static"), "--clobber")
		(out / "flatpak" / "loak.flatpakrepo").write_text(
			"[Flatpak Repo]\n"
			"Title=Lo'ak\n"
			"Comment=Lo'ak releases\n"
			"Description=The official Flatpak repository of Lo'ak, a music player for "
			"(Open)Subsonic servers\n"
			"Homepage=https://loak.app\n"
			f"Url=oci+{SITE}/flatpak\n"
		)


INDEX = """<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Lo'ak repository</title>
<style>
body { font: 16px/1.6 system-ui, sans-serif; max-width: 40rem; margin: 4rem auto; padding: 0 1.25rem;
	color: #1f2d51; background: #f6f6ff; }
@media (prefers-color-scheme: dark) { body { color: #dee5ff; background: #000c2c; } a { color: #aec6ff; } }
code { font-size: .9em; overflow-wrap: anywhere; }
</style>
</head>
<body>
<h1>Lo'ak repository</h1>
<p>Feeds for <a href="https://loak.app">Lo'ak</a>'s releases. To install Lo'ak, head to
<a href="https://loak.app/download/">loak.app/download</a>.</p>
<ul>
<li>AltStore, SideStore, LiveContainer: <code>https://repo.loak.app/altstore/stable.json</code>
(nightly: <code>https://repo.loak.app/altstore/nightly.json</code>)</li>
<li>Flatpak: <code>https://repo.loak.app/flatpak/loak.flatpakrepo</code></li>
<li>Latest downloads: <a href="/stable/">stable</a>, <a href="/nightly/">nightly</a></li>
</ul>
</body>
</html>
"""

# the website reads release.json from loak.app; feeds are read by apps, never cached long
HEADERS = """/*
  Access-Control-Allow-Origin: *
  Cache-Control: public, max-age=300
"""


def main() -> None:
	out = pathlib.Path(sys.argv[1])
	(out / "altstore").mkdir(parents=True, exist_ok=True)
	(out / "flatpak" / "index").mkdir(parents=True, exist_ok=True)
	redirects: list[str] = []
	for name, tag in (("stable", None), ("nightly", "nightly")):
		if rel := release(tag):
			channel(out, name, rel, redirects)
		else:
			print(f"no {name} release yet", file=sys.stderr)
	(out / "_redirects").write_text("\n".join(redirects) + "\n")
	(out / "_headers").write_text(HEADERS)
	(out / "index.html").write_text(INDEX)
	for path in sorted(out.rglob("*")):
		if path.is_file():
			print(path.relative_to(out))


if __name__ == "__main__":
	main()
