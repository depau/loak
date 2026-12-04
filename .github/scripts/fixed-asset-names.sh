#!/usr/bin/env bash
# Gives the desktop installers, Flatpak bundles and their block maps the version-free
# names the website links directly from GitHub releases, e.g.
#
#   loak-26.12.0-linux-x86_64.AppImage        -> Loak-linux-x86_64.AppImage
#   LoakNightly-26.12.0-mac-arm64.zip.blockmap -> Loak-mac-arm64.zip.blockmap
#   loak-26.12.0-linux-aarch64.flatpak        -> Loak-linux-aarch64.flatpak
#
# The desktop package is named Loak (stable), LoakNightly or LoakDev, and Nucleus puts
# that name in the artifact's, so the prefix is whichever of those the build produced.
#
# Usage: fixed-asset-names.sh DIR
#
# Nucleus' updater reads the manifest's file name verbatim (GitHubProvider.getDownloadUrl)
# and appends ".blockmap" for a standalone block map (UpdateProvider.getBlockMapUrl), so a
# fixed name keeps both full and differential updates working across releases. Rename asset
# and companion together, before generate-update-yml writes the manifest.
set -euo pipefail

dir="${1:?usage: fixed-asset-names.sh DIR}"
[ -d "$dir" ] || { echo "error: $dir is not a directory" >&2; exit 1; }

shopt -s nullglob
for path in "$dir"/[Ll]oak*; do
	base="${path##*/}"
	name="$(printf '%s' "$base" |
		sed -E 's/^[Ll]oak([Nn]ightly|[Dd]ev)?-[0-9]+\.[0-9]+\.[0-9]+-/Loak-/')"
	[ "$name" != "$base" ] || continue
	[ ! -e "$dir/$name" ] || { echo "error: $dir/$name already exists" >&2; exit 1; }
	mv "$path" "$dir/$name"
	echo "$base -> $name"
done
