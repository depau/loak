#!/usr/bin/env bash
# Prints the description of a GitHub release: the changelog since the previous v-tag, then
# a download table linking only files staged in release-files/ (the files the release carries).
#
# Usage: generate-release-notes.sh TITLE TAG
#   TITLE  first line of the description
#   TAG    release tag: a vYY.M.N release, or the fixed `nightly` tag
#
# The changelog lists the feat/fix/perf commits (Conventional Commits) between the previous
# v-tag and HEAD, the commit being released; other types and website changes stay out.
# The table is HTML so the mobile rows can span both arch columns.
set -euo pipefail

title="$1"
tag="$2"
if [[ "$tag" == nightly ]]; then
	label=nightly
	download_page="https://loak.app/download/#nightly"
else
	label="${tag#v}"
	download_page="https://loak.app/download/"
fi
base="https://github.com/loakapp/loak/releases/download/$tag"

# One cell: a link per "glob|label" whose file the release carries, joined by " · ".
cell() {
	local out="" spec file
	for spec; do
		file=$(compgen -G "release-files/${spec%%|*}" | head -n1) || continue
		out+="${out:+ · }<a href=\"$base/${file##*/}\">${spec#*|}</a>"
	done
	printf '%s' "${out:-—}"
}

printf '%s\n' "$title"

if previous=$(git describe --tags --abbrev=0 --match 'v*' HEAD^ 2>/dev/null); then
	features="" fixes="" performance=""
	while IFS=' ' read -r hash subject; do
		[[ "$subject" =~ ^([a-z]+)(\(([^\)]+)\))?(!)?:\ (.+)$ ]] || continue
		[[ "${BASH_REMATCH[3]}" != website ]] || continue
		line="- ${BASH_REMATCH[3]:+**${BASH_REMATCH[3]}:** }${BASH_REMATCH[4]:+**Breaking:** }${BASH_REMATCH[5]} ($hash)"$'\n'
		case "${BASH_REMATCH[1]}" in
			feat) features+="$line" ;;
			fix) fixes+="$line" ;;
			perf) performance+="$line" ;;
		esac
	done < <(git log --no-merges --reverse --format='%h %s' "$previous..HEAD")
	printf '\n## Changes since %s\n' "$previous"
	[[ -z "$features" ]] || printf '\n### Features\n\n%s' "$features"
	[[ -z "$fixes" ]] || printf '\n### Fixes\n\n%s' "$fixes"
	[[ -z "$performance" ]] || printf '\n### Performance\n\n%s' "$performance"
	[[ -n "$features$fixes$performance" ]] || printf '\nNo user-facing changes.\n'
fi

cat <<EOF

## Downloads

<table>
<thead>
<tr><th align="left">Platform</th><th align="left">x86-64</th><th align="left">Arm64</th></tr>
</thead>
<tbody>
<tr>
<td><strong>Android</strong></td>
<td colspan="2">$(cell "Loak-$label.apk|APK")</td>
</tr>
<tr>
<td><strong>iPhone and iPad</strong></td>
<td colspan="2">$(cell "Loak-$label.ipa|IPA")</td>
</tr>
<tr>
<td><strong>Linux</strong></td>
<td>$(cell "Loak-$label-x86_64.AppImage|AppImage" "loak*_amd64.deb|DEB" "loak*.x86_64.rpm|RPM" \
	"Loak-$label-x86_64.flatpak|Flatpak bundle" "loak-$label-linux-x86_64.tar.gz|tar.gz")</td>
<td>$(cell "Loak-$label-aarch64.AppImage|AppImage" "loak*_arm64.deb|DEB" "loak*.aarch64.rpm|RPM" \
	"Loak-$label-aarch64.flatpak|Flatpak bundle" "loak-$label-linux-aarch64.tar.gz|tar.gz")</td>
</tr>
<tr>
<td><strong>macOS</strong></td>
<td>Intel: $(cell "Loak-$label-x86_64.dmg|DMG" "Loak-$label-x86_64.zip|ZIP")</td>
<td>Apple Silicon: $(cell "Loak-$label-arm64.dmg|DMG" "Loak-$label-arm64.zip|ZIP")</td>
</tr>
<tr>
<td><strong>Windows</strong></td>
<td>$(cell "Loak-Setup-$label-x64.exe|Installer (.exe)" "Loak-$label-x64.msi|MSI" \
	"Loak-$label-win-x64.zip|Portable .zip")</td>
<td>$(cell "Loak-Setup-$label-arm64.exe|Installer (.exe)" "Loak-$label-arm64.msi|MSI" \
	"Loak-$label-win-arm64.zip|Portable .zip")</td>
</tr>
</tbody>
</table>

Obtainium, sideloaders, the Flatpak repository and the web app: see the
[download page]($download_page).

\`.blockmap\` and \`.yml\` files are update metadata, not downloads.
EOF
