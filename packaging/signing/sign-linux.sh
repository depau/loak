#!/usr/bin/env bash
set -euo pipefail
dir=${1:?usage: sign-linux.sh DIR}
fingerprint=A7CD140FEA6E9641B0CD0F41112B3801470FE6E9
if [[ -z ${LOAK_SIGNING_KEY:-} || -z ${LOAK_SIGNING_KEY_PASSPHRASE:-} ]]; then
  if [[ ${GITHUB_REF:-} == refs/heads/main || ${GITHUB_REF:-} == refs/tags/* ]]; then
    echo 'Release signing secrets are required on main and tags' >&2
    exit 1
  fi
  echo '::warning::Release signing secrets absent; Linux packages are unsigned'
  exit 0
fi
work=$(mktemp -d)
export GNUPGHOME="$work/gnupg"
mkdir -m 700 "$GNUPGHOME"
trap 'gpgconf --kill all >/dev/null 2>&1 || true; rm -rf "$work"' EXIT
printf '%s\n' "$LOAK_SIGNING_KEY" | gpg --batch --import
[ "$(gpg --batch --with-colons --list-secret-keys | awk -F: '$1 == "fpr" { print $10; exit }')" = "$fingerprint" ]
printf '%s\n' "$LOAK_SIGNING_KEY_PASSPHRASE" > "$work/passphrase"
chmod 600 "$work/passphrase"
printf 'batch\npinentry-mode loopback\npassphrase-file %s\n' "$work/passphrase" > "$GNUPGHOME/gpg.conf"
public_key="$(dirname "$0")/loak-release-signing.asc"
rpm --define "_dbpath $work/rpmdb" --import "$public_key"
key_id=${fingerprint: -16}
mkdir -p "$work/policies/$key_id" "$work/keyrings/$key_id"
gpg --dearmor < "$public_key" > "$work/keyrings/$key_id/loak.gpg"
cat > "$work/policies/$key_id/loak.pol" <<EOF
<?xml version="1.0"?>
<!DOCTYPE Policy SYSTEM "https://www.debian.org/debsig/1.0/policy.dtd">
<Policy xmlns="https://www.debian.org/debsig/1.0/">
  <Origin Name="Loak" id="$key_id" Description="Loak release"/>
  <Selection><Required Type="origin" File="loak.gpg" id="$key_id"/></Selection>
  <Verification MinOptional="0"><Required Type="origin" File="loak.gpg" id="$key_id"/></Verification>
</Policy>
EOF
shopt -s nullglob
for file in "$dir"/*.rpm; do
  rpmsign --define '__gpg /usr/bin/gpg' --define "_gpg_name $fingerprint" --addsign "$file"
  rpm --define "_dbpath $work/rpmdb" -Kv "$file" | tee "$work/rpm-result"
  # rpm 4 prints "Header V4 … Signature, key ID …: OK", rpm 6 "Header OpenPGP V4 … signature, key fingerprint: …: OK"
  grep -Eiq 'signature.*: OK$' "$work/rpm-result"
done
for file in "$dir"/*.deb; do
  debsigs --sign=origin --default-key="$fingerprint" "$file"
  debsig-verify --policies-dir "$work/policies" --keyrings-dir "$work/keyrings" "$file"
done
for file in "$dir"/*.AppImage; do
  gpg --batch --yes --local-user "$fingerprint" --armor --detach-sign "$file"
  gpg --verify "$file.asc" "$file"
done
