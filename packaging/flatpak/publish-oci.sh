#!/usr/bin/env bash
# Publish the release's Flatpak bundles as OCI images and add them to the static
# OCI index Flatpak remotes read.
#
# Usage:
#   packaging/flatpak/publish-oci.sh --bundles DIR --version VERSION \
#       --repository OWNER/REPO [--registry ghcr.io] [--index-dir DIR] \
#       [--app-id ID] [--branch BRANCH] [--tag-prefix PREFIX] \
#       [--arches "x86_64 aarch64"] [--skip-push]
#
# Each `Loak-<version or channel>-<arch>.flatpak` bundle is imported into a
# throwaway OSTree repository and exported as a
# single-image OCI layout with `flatpak build-bundle --oci`. The image is pushed
# with skopeo (already logged in) to
# `docker://<registry>/<repository>:<prefix><version>-<arch>`, with dots in
# version replaced by underscores for Flatpak's signature identity check. The
# stored manifest and config are read back, then the manifest is signed for
# `repo.loak.app/<repository>:<tag>` and indexed under that proxy registry.
# The lookaside signatures go in `<index-dir>/sigs`.
#
# `--app-id` and `--branch` are the bundle's Flatpak ref (`app/<id>/<arch>/<branch>`).
# Stable and nightly are separate app ids sharing one image repository: the index
# is merged by ref, so `update-index.py` keeps both apps side by side.
#
# The index is written to `<index-dir>/index/static`; `--skip-push` keeps it local
# (useful to test the layout and the index without a registry).
set -euo pipefail
trap 'echo "publish-oci.sh: line $LINENO: \"$BASH_COMMAND\" failed (exit $?)" >&2' ERR

APP_ID=eu.depau.loak
BRANCH=stable
TAG_PREFIX=""
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

BUNDLES=""
VERSION=""
REPOSITORY=""
REGISTRY=ghcr.io
INDEX_DIR=""
ARCHES="x86_64 aarch64"
PUSH=1
while [ $# -gt 0 ]; do
	case "$1" in
		--bundles) BUNDLES="${2:?--bundles needs a value}"; shift 2 ;;
		--version) VERSION="${2:?--version needs a value}"; shift 2 ;;
		--repository) REPOSITORY="${2:?--repository needs a value}"; shift 2 ;;
		--registry) REGISTRY="${2:?--registry needs a value}"; shift 2 ;;
		--index-dir) INDEX_DIR="${2:?--index-dir needs a value}"; shift 2 ;;
		--app-id) APP_ID="${2:?--app-id needs a value}"; shift 2 ;;
		--branch) BRANCH="${2:?--branch needs a value}"; shift 2 ;;
		--tag-prefix) TAG_PREFIX="${2:?--tag-prefix needs a value}"; shift 2 ;;
		--arches) ARCHES="${2:?--arches needs a value}"; shift 2 ;;
		--skip-push) PUSH=0; shift ;;
		-h | --help) sed -n '2,25p' "$0"; exit 0 ;;
		*) echo "unknown argument: $1" >&2; exit 2 ;;
	esac
done
[ -n "$BUNDLES" ] || { echo "error: --bundles is required" >&2; exit 2; }
[ -n "$VERSION" ] || { echo "error: --version is required" >&2; exit 2; }
[ -n "$REPOSITORY" ] || { echo "error: --repository is required" >&2; exit 2; }
INDEX_DIR="${INDEX_DIR:-$PWD/flatpak-index}"
REPOSITORY="${REPOSITORY,,}"
INDEX="$INDEX_DIR/index/static"

for tool in flatpak ostree python3; do
	command -v "$tool" >/dev/null || { echo "error: $tool not found" >&2; exit 1; }
done
if [ "$PUSH" = 1 ]; then
	command -v skopeo >/dev/null || { echo "error: skopeo not found" >&2; exit 1; }
fi

WORK="$(mktemp -d)"
trap 'if [ -n "${GNUPGHOME:-}" ] && [ "$GNUPGHOME" = "$WORK/gnupg" ]; then gpgconf --kill all >/dev/null 2>&1 || true; fi; rm -rf "$WORK"' EXIT

if [ "$PUSH" = 1 ]; then
	: "${LOAK_SIGNING_KEY:?release signing key is required}"
	: "${LOAK_SIGNING_KEY_PASSPHRASE:?release signing passphrase is required}"
	export GNUPGHOME="$WORK/gnupg"
	mkdir -m 700 "$GNUPGHOME"
	printf '%s\n' "$LOAK_SIGNING_KEY" | gpg --batch --import
	[ "$(gpg --batch --with-colons --list-secret-keys | awk -F: '$1 == "fpr" { print $10; exit }')" = A7CD140FEA6E9641B0CD0F41112B3801470FE6E9 ]
	printf '%s\n' "$LOAK_SIGNING_KEY_PASSPHRASE" > "$WORK/passphrase"
	chmod 600 "$WORK/passphrase"
fi

sign_manifest() {
	local manifest="$1" repository="$2" tag="$3" digest
	digest="$(sha256sum "$manifest" | cut -d' ' -f1)"
	mkdir -p "$INDEX_DIR/sigs/$repository@sha256=$digest"
	skopeo standalone-sign --passphrase-file "$WORK/passphrase" "$manifest" \
		"repo.loak.app/$repository:$tag" A7CD140FEA6E9641B0CD0F41112B3801470FE6E9 \
		--output "$INDEX_DIR/sigs/$repository@sha256=$digest/signature-1"
}

index_push() {
	local oci="$1" arch="$2" tag="$3"
	if [ "$PUSH" = 0 ]; then
		python3 "$HERE/update-index.py" \
			--oci-dir "$oci" --index "$INDEX" --repository "$REPOSITORY" \
			--registry "$REGISTRY" --app-id "$APP_ID" --tags "$tag"
		return
	fi

	local image="docker://$REGISTRY/$REPOSITORY:$tag"
	skopeo copy "oci:$oci" "$image"

	# The registry may re-wrap the manifest (or the client may see its own
	# conversion). Index the bytes it actually serves and the config they name.
	local pushed="$WORK/pushed-$arch"
	mkdir -p "$pushed/blobs/sha256"
	skopeo inspect --raw "$image" >"$pushed/manifest.json"
	skopeo inspect --config "$image" >"$pushed/config.json"
	local manifest_hex config_digest config_hex manifest_size
	manifest_hex="$(sha256sum "$pushed/manifest.json" | cut -d' ' -f1)"
	manifest_size="$(wc -c <"$pushed/manifest.json")"
	config_digest="$(python3 -c \
		'import json,sys; print(json.load(open(sys.argv[1]))["config"]["digest"])' \
		"$pushed/manifest.json")"
	config_hex="${config_digest#sha256:}"
	cp "$pushed/manifest.json" "$pushed/blobs/sha256/$manifest_hex"
	cp "$pushed/config.json" "$pushed/blobs/sha256/$config_hex"
	sign_manifest "$pushed/manifest.json" "$REPOSITORY" "$tag"
	cat >"$pushed/index.json" <<EOF
{
  "schemaVersion": 2,
  "manifests": [
    {
      "mediaType": "application/vnd.oci.image.manifest.v1+json",
      "digest": "sha256:$manifest_hex",
      "size": $manifest_size
    }
  ]
}
EOF
	python3 "$HERE/update-index.py" \
		--oci-dir "$pushed" --index "$INDEX" --repository "$REPOSITORY" \
		--registry repo.loak.app --app-id "$APP_ID" --tags "$tag"
}

for arch in $ARCHES; do
	bundle="$(find "$BUNDLES" -maxdepth 1 -type f \
		-name "Loak-*-$arch.flatpak" |
		head -n 1)"
	[ -n "$bundle" ] || {
		echo "error: no Loak-*-$arch.flatpak in $BUNDLES" >&2
		exit 1
	}

	repo="$WORK/repo-$arch"
	oci="$WORK/$APP_ID-$arch.oci"
	ostree --repo="$repo" init --mode=archive-z2
	flatpak build-import-bundle "$repo" "$bundle"
	flatpak build-bundle --oci --arch="$arch" "$repo" "$oci" "$APP_ID" "$BRANCH"
	index_push "$oci" "$arch" "$TAG_PREFIX${VERSION//./_}-$arch"
done

echo "wrote $INDEX"
