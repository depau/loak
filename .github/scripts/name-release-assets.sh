#!/usr/bin/env bash
# Rename Nucleus outputs before generating update manifests. Keep block maps beside installers.
set -euo pipefail
dir="${1:?usage: name-release-assets.sh DIR}"
version="${LOAK_VERSION:?}"
channel="${LOAK_CHANNEL:?}"
case "$channel" in stable) label="$version" ;; nightly|dev) label="$channel" ;; *) exit 1 ;; esac
shopt -s nullglob
for path in "$dir"/*; do
	[ -f "$path" ] || continue
	base=${path##*/}
	name=""
	case "$base" in
		*.deb)
			pkg=$(dpkg-deb -f "$path" Package); ver=$(dpkg-deb -f "$path" Version); arch=$(dpkg-deb -f "$path" Architecture)
			if [[ $channel == stable ]]; then name="${pkg}_${ver}_${arch}.deb"; else name="${pkg}_${arch}.deb"; fi ;;
		*.rpm)
			IFS=' ' read -r pkg ver release arch <<< "$(rpm -qp --queryformat '%{NAME} %{VERSION} %{RELEASE} %{ARCH}' "$path")"
			if [[ $channel == stable ]]; then name="${pkg}-${ver}-${release}.${arch}.rpm"; else name="${pkg}.${arch}.rpm"; fi ;;
		Loak-X64-Linux.tar.gz) name="loak-${label}-linux-x86_64.tar.gz" ;;
		Loak-ARM64-Linux.tar.gz) name="loak-${label}-linux-aarch64.tar.gz" ;;
		Loak-X64-Windows.zip) name="Loak-${label}-win-x64.zip" ;;
		Loak-ARM64-Windows.zip) name="Loak-${label}-win-arm64.zip" ;;
		*)
			suffix=""
			stem=$base
			if [[ $stem == *.blockmap ]]; then suffix=.blockmap; stem=${stem%.blockmap}
			elif [[ $stem == *.AppImage.asc ]]; then suffix=.asc; stem=${stem%.asc}; fi
			if [[ $stem =~ ^[Ll]oak(-?[Nn]ightly|-?[Dd]ev)?-${version//./\.}-linux-(x86_64|x64|amd64|arm64|aarch64)\.(AppImage|flatpak)$ ]]; then
				arch=${BASH_REMATCH[2]}; format=${BASH_REMATCH[3]}
				case $arch in x64|amd64) arch=x86_64 ;; arm64) arch=aarch64 ;; esac
				name="Loak-${label}-${arch}.${format}${suffix}"
			elif [[ $stem =~ ^[Ll]oak(-?[Nn]ightly|-?[Dd]ev)?-${version//./\.}-mac-(x64|x86_64|arm64|aarch64)\.(dmg|zip)$ ]]; then
				arch=${BASH_REMATCH[2]}; format=${BASH_REMATCH[3]}
				case $arch in x64) arch=x86_64 ;; aarch64) arch=arm64 ;; esac
				name="Loak-${label}-${arch}.${format}${suffix}"
			elif [[ $stem =~ ^[Ll]oak(-?[Nn]ightly|-?[Dd]ev)?-${version//./\.}-win-(x64|x86_64|arm64|aarch64)\.(exe|msi)$ ]]; then
				arch=${BASH_REMATCH[2]}; format=${BASH_REMATCH[3]}
				case $arch in x86_64) arch=x64 ;; aarch64) arch=arm64 ;; esac
				if [[ $format == exe ]]; then name="Loak-Setup-${label}-${arch}.exe${suffix}"; else name="Loak-${label}-${arch}.msi${suffix}"; fi
			fi ;;
	esac
	[[ -n $name && $name != "$base" ]] || continue
	[[ ! -e $dir/$name ]] || { echo "error: $dir/$name already exists" >&2; exit 1; }
	mv "$path" "$dir/$name"
	echo "$base -> $name"
done
