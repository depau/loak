#!/usr/bin/env bash
# Refuses to release a commit that isn't a tested nightly: the tagged commit must be on main,
# and WORKFLOW's run for main's push of that commit must have passed. Releases then skip the
# tests that run already passed.
#
# Usage: check-release-commit.sh WORKFLOW_FILE   (e.g. build.yml)
# Needs GH_TOKEN (actions: read), GITHUB_REPOSITORY, GITHUB_SHA, GITHUB_REF_NAME and a
# checkout that can fetch origin.
set -euo pipefail

workflow="${1:?usage: $0 WORKFLOW_FILE}"
sha="${GITHUB_SHA:?}"

git fetch --quiet --no-tags origin main
if ! git merge-base --is-ancestor "$sha" FETCH_HEAD; then
	echo "::error::$GITHUB_REF_NAME ($sha) is not on main: tag a commit main has built" >&2
	exit 1
fi

passed="$(gh api "repos/$GITHUB_REPOSITORY/actions/workflows/$workflow/runs?head_sha=$sha&branch=main&event=push&status=success&per_page=1" --jq .total_count)"
if [[ "$passed" == 0 ]]; then
	echo "::error::main's $workflow run for $sha hasn't passed: tag the commit of a nightly you tested" >&2
	exit 1
fi
echo "$GITHUB_REF_NAME: $sha is on main and passed $workflow there"
