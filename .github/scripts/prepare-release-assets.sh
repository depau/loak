#!/usr/bin/env bash
# Stage exactly the files uploaded to the release, then checksum and sign them.
set -euo pipefail
: "${LOAK_SIGNING_KEY:?release signing key is required}"
: "${LOAK_SIGNING_KEY_PASSPHRASE:?release signing passphrase is required}"
mkdir -p release-files
for file in "$@"; do
  [ -f "$file" ] || { echo "Missing release asset: $file" >&2; exit 1; }
  name=${file##*/}
  [ ! -e "release-files/$name" ] || { echo "Duplicate release asset: $name" >&2; exit 1; }
  ln "$file" "release-files/$name"
done
[ "$(find release-files -type f | wc -l)" -gt 0 ]
(
  cd release-files
  sha256sum -- * > SHA256SUMS
)
export GNUPGHOME
GNUPGHOME=$(mktemp -d)
trap 'gpgconf --kill all >/dev/null 2>&1 || true; rm -rf "$GNUPGHOME"' EXIT
printf '%s\n' "$LOAK_SIGNING_KEY" | gpg --batch --import
fingerprint=$(gpg --batch --with-colons --list-secret-keys | awk -F: '$1 == "fpr" { print $10; exit }')
[ "$fingerprint" = A7CD140FEA6E9641B0CD0F41112B3801470FE6E9 ] || { echo 'Wrong release signing key' >&2; exit 1; }
printf '%s\n' "$LOAK_SIGNING_KEY_PASSPHRASE" | gpg --batch --yes --pinentry-mode loopback --passphrase-fd 0 --local-user "$fingerprint" --armor --detach-sign release-files/SHA256SUMS
