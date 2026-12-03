#!/usr/bin/env bash
# Prints this build's version as KEY=value lines, for $GITHUB_OUTPUT (or, with --env, as
# LOAK_VERSION/LOAK_VERSION_CODE/LOAK_CHANNEL for $GITHUB_ENV). Lo'ak uses CalVer: YY.M.N,
# no leading zeros (semver forbids them, and the desktop updater compares semver).
#
#   version  a vYY.M.N tag: YY.M.N
#            a main push (nightly): YY.M.<commits on main>, YY.M the commit's month (UTC),
#            so every workflow building the same commit agrees and each push counts up
#            anything else: 1.0.0 (below every release; jpackage refuses a 0 major)
#   code     the integer build number (Android versionCode, iOS CFBundleVersion):
#            YY·10000 + M·100 + N for releases, the commit time in minutes for nightlies
#            (a separate app on Android and iOS, so the two never compare), 1 otherwise
#   channel  stable | nightly | dev
#
# Reads GITHUB_EVENT_NAME, GITHUB_REF and GITHUB_REF_NAME, and the checked-out commit (a full
# clone on main). Windows MSI caps the first two numbers at 255 and the third at 65535.
set -euo pipefail

event="${GITHUB_EVENT_NAME:-}"
ref="${GITHUB_REF:-}"

if [[ "$event" == push && "$ref" == refs/tags/v* ]]; then
	tag="${GITHUB_REF_NAME:?}"
	if [[ ! "$tag" =~ ^v([0-9]{2})\.([1-9]|1[0-2])\.(0|[1-9][0-9]?)$ ]]; then
		echo "::error::$tag is not a release tag: use vYY.M.N (e.g. v26.12.0, no leading zeros, N < 100)" >&2
		exit 1
	fi
	yy="${BASH_REMATCH[1]}" m="${BASH_REMATCH[2]}" n="${BASH_REMATCH[3]}"
	version="$((10#$yy)).$m.$n"
	code="$((10#$yy * 10000 + m * 100 + n))"
	channel=stable
elif [[ "$event" == push && "$ref" == refs/heads/main ]]; then
	if [[ "$(git rev-parse --is-shallow-repository)" == true ]]; then
		echo "::error::nightly versions count main's commits: check out with fetch-depth: 0" >&2
		exit 1
	fi
	ts="$(git show -s --format=%ct HEAD)"
	version="$((10#$(date -u -d "@$ts" +%y))).$(date -u -d "@$ts" +%-m).$(git rev-list --count HEAD)"
	code="$((ts / 60))"
	channel=nightly
else
	version=1.0.0
	code=1
	channel=dev
fi

if [[ "${1:-}" == --env ]]; then
	printf 'LOAK_VERSION=%s\nLOAK_VERSION_CODE=%s\nLOAK_CHANNEL=%s\n' "$version" "$code" "$channel"
else
	printf 'version=%s\ncode=%s\nchannel=%s\n' "$version" "$code" "$channel"
fi
