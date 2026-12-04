#!/usr/bin/env bash
# Prints the download-table release description for GitHub releases.
#
# Usage: generate-release-notes.sh TITLE TAG [CHANNEL]
#   TITLE    first line of the description (user-facing, e.g. the version label)
#   TAG      release tag (nightly links use the fixed tag)
#   CHANNEL  "stable" (tags) or "nightly" (the fixed nightly tag): picks the
#            asset names and mobile package-manager deep links. Defaults to "stable".
#
# Rendered as HTML so the Android row can span both arch columns.
set -euo pipefail

title="$1"
tag="$2"
channel="${3:-stable}"

if [[ "$channel" == "stable" ]]; then
	dl_base="https://repo.loak.app/stable"
else
	dl_base="https://github.com/loakapp/loak/releases/download/$tag"
fi
dl() {
	local name="$1"
	if [[ "$channel" == "nightly" ]]; then
		case "$name" in
			Loak-Setup-*) name="Loak-Setup-nightly-${name#Loak-Setup-}" ;;
			Loak-*) name="Loak-nightly-${name#Loak-}" ;;
			Loak.*) name="Loak-nightly.${name#Loak.}" ;;
			loak_*) name="loaknightly${name#loak}" ;;
			loak.*.rpm) name="loaknightly${name#loak}" ;;
			loak*) name="loak-nightly${name#loak}" ;;
		esac
	fi
	printf '<a href="%s/%s">%s</a>' "$dl_base" "$name" "$2"
}

urlencode() {
	jq -rn --arg value "$1" '$value | @uri'
}

obtainium_link() {
	local config

	config="$(
		jq -cn \
			--arg id "$1" \
			--arg name "$2" \
			--arg apk_regex "$3" \
			--argjson prereleases "$4" \
			'{
				id: $id,
				url: "https://github.com/loakapp/loak",
				author: "depau",
				name: $name,
				additionalSettings: ({
					includePrereleases: $prereleases,
					fallbackToOlderReleases: true,
					verifyLatestTag: false,
					sortMethodChoice: "date",
					versionDetection: true,
					apkFilterRegEx: $apk_regex
				} | tojson)
			}'
	)"

	printf '<a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%s">Obtainium</a>' \
		"$(urlencode "$config")"
}

altsource_link() {
	printf '<a href="https://altdirect.app/?url=%s&amp;r=%s">%s</a>' \
		"$(urlencode "$altsource")" "$1" "$2"
}

# GitHub strips custom URL schemes, so iOS links use AltDirect HTTPS redirects.
# Nightly is a separate app/package (eu.depau.loak.nightly), with its own source
# and an Obtainium filter that selects only nightly APKs (the nightly release is a
# pre-release; releases are not).
if [[ "$channel" == "nightly" ]]; then
	apk="Loak.apk"
	ipa="Loak.ipa"
	obtainium="$(obtainium_link "eu.depau.loak.nightly" "Lo'ak Nightly" '^Loak-nightly\.apk$' true)"
	altsource='https://repo.loak.app/altstore/nightly.json'
else
	apk="Loak.apk"
	ipa="Loak.ipa"
	obtainium="$(obtainium_link "eu.depau.loak" "Lo'ak" '^Loak-[0-9.]+\.apk$' false)"
	altsource='https://repo.loak.app/altstore/stable.json'
fi
cat <<EOF
$title

<table>
<thead>
<tr><th align="left">Platform</th><th align="left">x86-64</th><th align="left">arm64</th></tr>
</thead>
<tbody>
<tr>
<td><strong>Linux</strong></td>
<td>$(dl "Loak-x86_64.AppImage" "AppImage") · $(dl "loak_amd64.deb" "DEB") · $(dl "loak.x86_64.rpm" "RPM") · $(dl "Loak-x86_64.flatpak" "Flatpak") · $(dl "loak-linux-x86_64.tar.gz" "tar.gz")</td>
<td>$(dl "Loak-aarch64.AppImage" "AppImage") · $(dl "loak_arm64.deb" "DEB") · $(dl "loak.aarch64.rpm" "RPM") · $(dl "Loak-aarch64.flatpak" "Flatpak") · $(dl "loak-linux-aarch64.tar.gz" "tar.gz")</td>
</tr>
<tr>
<td><strong>macOS</strong></td>
<td>$(dl "Loak-x86_64.dmg" "DMG") · $(dl "Loak-x86_64.zip" "ZIP")</td>
<td>$(dl "Loak-arm64.dmg" "DMG") · $(dl "Loak-arm64.zip" "ZIP")</td>
</tr>
<tr>
<td><strong>Windows</strong></td>
<td>$(dl "Loak-Setup-x64.exe" "EXE") · $(dl "Loak-x64.msi" "MSI") · $(dl "Loak-win-x64.zip" "zip")</td>
<td>$(dl "Loak-Setup-arm64.exe" "EXE") · $(dl "Loak-arm64.msi" "MSI") · $(dl "Loak-win-arm64.zip" "zip")</td>
</tr>
<tr>
<td><strong>Android</strong></td>
<td colspan="2">$(dl "$apk" "APK") · Add to: $obtainium</td>
</tr>
<tr>
<td><strong>iOS</strong></td>
<td colspan="2">$(dl "$ipa" "IPA") · Add to: $(altsource_link altstore "AltStore Classic"), $(altsource_link sidestore "SideStore"), $(altsource_link livecontainer "LiveContainer")</td>
</tr>
</tbody>
</table>

Nucleus installers auto-update; the .flatpak bundle is a one-file install; portable
builds (tar.gz/zip) don't. \`.blockmap\` and channel \`.yml\` files are auto-update
metadata, not downloads.
EOF

# Stable and nightly are separate apps in one Flatpak remote, so each `flatpak update`
# follows its own app id; the remote itself is the same.
if [[ "$channel" == "nightly" ]]; then
	app_id=eu.depau.loak.nightly
else
	app_id=eu.depau.loak
fi
cat <<EOF

**Flatpak repository** (updates with releases and nightlies; Flathub provides the runtime):

\`\`\`
flatpak remote-add --user --if-not-exists flathub https://dl.flathub.org/repo/flathub.flatpakrepo
flatpak remote-add --user --if-not-exists loak https://repo.loak.app/flatpak/loak.flatpakrepo
flatpak install --user loak $app_id
\`\`\`
EOF
