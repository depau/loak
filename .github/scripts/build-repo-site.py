#!/usr/bin/env python3
"""Builds repo.loak.app from Lo'ak's GitHub releases: the feeds apps and package managers
read.

    build-repo-site.py OUTDIR

Rebuilt whole on every deploy (the latest release and the `nightly` release are the only
state), so it can be redeployed at any time:

    /altstore/stable.json, /altstore/nightly.json   AltSources (the releases' app-repo.json)
    /flatpak/loak.flatpakrepo, /flatpak/index/static  the Flatpak OCI remote: the latest
                                                   release's index (eu.depau.loak) merged
                                                   with the nightly's (eu.depau.loak.nightly)
    /{stable,nightly}/release.json  {"version", "date", "url"}
    /{stable,nightly}/              302 to the release page

    /stable/<key>                  302 to the matching versioned release asset

Needs the GitHub CLI with GH_TOKEN, and GITHUB_REPOSITORY (default loakapp/loak).
"""

import base64
import json
import os
import pathlib
import shutil
import re
import subprocess
import sys
import tarfile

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


def version_of(rel: dict, altsource: pathlib.Path) -> str:
	if match := re.fullmatch(r"v(\d+\.\d+\.\d+)", rel["tag_name"]):
		return match.group(1)
	# Older nightlies put the version in their installer names; the fixed names do not.
	for asset in rel["assets"]:
		if match := re.fullmatch(r"loak-(\d+\.\d+\.\d+)-.+", asset["name"]):
			return match.group(1)
	# The AltSource is built from the IPA, so its version is the nightly's.
	try:
		source = json.loads(altsource.read_text())
		return source["apps"][0]["versions"][0]["version"]
	except (OSError, ValueError, KeyError, IndexError):
		return ""


def channel(
	out: pathlib.Path, name: str, rel: dict, redirects: list[str], flatpak: pathlib.Path
) -> pathlib.Path | None:
	"""Writes one channel's metadata and returns its Flatpak index, if it has one."""
	(out / name).mkdir(parents=True, exist_ok=True)
	assets = {asset["name"] for asset in rel["assets"]}
	altsource = out / "altstore" / f"{name}.json"
	if "app-repo.json" in assets:
		gh("release", "download", rel["tag_name"], "--repo", REPO, "--pattern", "app-repo.json",
			"--output", str(altsource), "--clobber")

	info = {"version": version_of(rel, altsource), "date": rel["published_at"], "url": rel["html_url"]}
	(out / name / "release.json").write_text(json.dumps(info, indent=2) + "\n")

	if name == "stable":
		version = version_of(rel, altsource)
		# the key is the asset name without its version: Loak-V-x86_64.AppImage, loak_V_amd64.deb
		# and loak-V-<release>.x86_64.rpm become Loak-x86_64.AppImage, loak_amd64.deb, loak.x86_64.rpm
		v = re.escape(version)
		for asset in rel["assets"]:
			filename = asset["name"]
			key = re.sub(rf"-{v}-[^.]+(?=\.[^.]+\.rpm$)|_{v}(?=_)|-{v}", "", filename, count=1)
			if key != filename:
				redirects.append(f"/stable/{key} {asset['browser_download_url']} 302")
	redirects += [f"/{name} {rel['html_url']} 302", f"/{name}/ {rel['html_url']} 302"]

	if "flatpak-index.json" not in assets:
		return None
	if "flatpak-signatures.tar" in assets:
		archive = flatpak / f"{name}-signatures.tar"
		gh("release", "download", rel["tag_name"], "--repo", REPO, "--pattern", "flatpak-signatures.tar",
			"--output", str(archive), "--clobber")
		with tarfile.open(archive) as signatures:
			for member in signatures:
				if member.isdir():
					continue
				if not member.isfile() or not re.fullmatch(r"sigs/[a-z0-9._/-]+@sha256=[0-9a-f]{64}/signature-1", member.name) or ".." in member.name.split("/"):
					raise SystemExit(f"invalid signature archive entry: {member.name}")
				destination = out / "flatpak" / member.name
				destination.parent.mkdir(parents=True, exist_ok=True)
				with signatures.extractfile(member) as source, destination.open("wb") as target:
					shutil.copyfileobj(source, target)
		archive.unlink()
	index = flatpak / f"{name}.json"
	gh("release", "download", rel["tag_name"], "--repo", REPO, "--pattern", "flatpak-index.json",
		"--output", str(index), "--clobber")
	return index


def merge_flatpak(out: pathlib.Path, indexes: list[pathlib.Path]) -> None:
	"""Serves one Flatpak remote carrying every channel's app, keyed by its Flatpak ref."""
	if not indexes:
		return

	signed = (out / "flatpak" / "sigs").exists()
	results: dict[str, dict[tuple[str, str], dict]] = {}
	for path in indexes:
		index = json.loads(path.read_text())
		current = index.get("Registry")
		if current not in ("https://ghcr.io", SITE):
			raise SystemExit(f"error: unsupported registry {current!r} in {path}")
		for result in index.get("Results") or []:
			name = result.get("Name") or ""
			images = results.setdefault(name, {})
			for image in result.get("Images") or []:
				if signed:
					digest = image.get("Digest", "")
					if not re.fullmatch(r"sha256:[0-9a-f]{64}", digest):
						raise SystemExit(f"invalid image digest: {digest}")
					signature = out / "flatpak" / "sigs" / f"{name}@sha256={digest[7:]}" / "signature-1"
					if not signature.is_file():
						raise SystemExit(f"missing signature: {signature}")
				labels = image.get("Labels") or {}
				key = (image.get("Architecture", ""), labels.get("org.flatpak.ref", ""))
				images.setdefault(key, image)

	merged = {
		"Registry": SITE if signed else "https://ghcr.io",
		"Results": [
			{"Name": name, "Images": [results[name][key] for key in sorted(results[name])]}
			for name in sorted(results)
		],
	}
	(out / "flatpak" / "index").mkdir(parents=True, exist_ok=True)
	(out / "flatpak" / "index" / "static").write_text(json.dumps(merged, indent=2) + "\n")
	key = ""
	if signed:
		public_key = pathlib.Path(__file__).resolve().parents[2] / "packaging/signing/loak-release-signing.asc"
		binary = subprocess.run(["gpg", "--dearmor"], input=public_key.read_bytes(), capture_output=True, check=True).stdout
		key = f"GPGKey={base64.b64encode(binary).decode()}\nSignatureLookaside={SITE}/flatpak/sigs\n"
	(out / "flatpak" / "loak.flatpakrepo").write_text(
		"[Flatpak Repo]\n"
		"Title=Lo'ak\n"
		"Comment=Lo'ak releases and nightlies\n"
		"Description=The official Flatpak repository of Lo'ak, a music player for "
		"(Open)Subsonic servers\n"
		"Homepage=https://loak.app\n"
		f"Url=oci+{SITE}/flatpak\n"
		+ key
	)
	refs = {ref for images in results.values() for _, ref in images}
	for app_id, title in (("eu.depau.loak", "Lo'ak"), ("eu.depau.loak.nightly", "Lo'ak Nightly")):
		if not any(re.fullmatch(rf"app/{re.escape(app_id)}/[^/]+/stable", ref) for ref in refs):
			continue
		# A ref must carry the same key and lookaside as the remote.
		(out / "flatpak" / f"{app_id}.flatpakref").write_text(
			"[Flatpak Ref]\n"
			f"Name={app_id}\n"
			"Branch=stable\n"
			f"Title={title}\n"
			f"Url=oci+{SITE}/flatpak\n"
			"SuggestRemoteName=loak\n"
			"RuntimeRepo=https://dl.flathub.org/repo/flathub.flatpakrepo\n"
			"IsRuntime=false\n"
			"Homepage=https://loak.app\n"
			"Comment=Lo'ak releases and nightlies\n"
			"Description=The official Flatpak repository of Lo'ak, a music player for "
			"(Open)Subsonic servers\n"
			+ key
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
<li>Flatpak: <code>https://repo.loak.app/flatpak/loak.flatpakrepo</code>
(stable <code>eu.depau.loak</code>, nightly <code>eu.depau.loak.nightly</code>)</li>
<li>Latest release notes: <a href="/stable/">stable</a>, <a href="/nightly/">nightly</a></li>
</ul>
</body>
</html>
"""

# the website reads release.json from loak.app; feeds are read by apps, never cached long
HEADERS = """/*
  Access-Control-Allow-Origin: *
  Cache-Control: public, max-age=300

/flatpak/*.flatpakref
  Content-Type: application/vnd.flatpak.ref

/flatpak/*.flatpakrepo
  Content-Type: application/vnd.flatpak.repo
"""


def main() -> None:
	out = pathlib.Path(sys.argv[1])
	(out / "altstore").mkdir(parents=True, exist_ok=True)
	shutil.copyfile(pathlib.Path(__file__).resolve().parents[2] / "packaging/signing/loak-release-signing.asc", out / "loak.gpg")
	flatpak = out / "flatpak"
	(flatpak / "index").mkdir(parents=True, exist_ok=True)
	redirects: list[str] = []
	indexes: list[pathlib.Path] = []
	for name, tag in (("stable", None), ("nightly", "nightly")):
		if rel := release(tag):
			if index := channel(out, name, rel, redirects, flatpak):
				indexes.append(index)
		else:
			print(f"no {name} release yet", file=sys.stderr)
	merge_flatpak(out, indexes)
	for index in indexes:
		index.unlink()
	if redirects:
		(out / "_redirects").write_text("\n".join(redirects) + "\n")
	(out / "_headers").write_text(HEADERS)
	(out / "index.html").write_text(INDEX)
	for path in sorted(out.rglob("*")):
		if path.is_file():
			print(path.relative_to(out))


if __name__ == "__main__":
	main()
