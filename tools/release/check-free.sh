#!/bin/sh
# Refuse to release app version N when that number is already taken.
#
#   tools/release/check-free.sh 23
#
# On 2026-12-10 two workers both built version 20, and one overwrote the other's APK. Run
# this right before bumping the version. It looks in the four places a release leaves a
# mark, and fails if any of them already has version N or cannot be checked.
set -eu

N="${1:?usage: check-free.sh N   (the number in 3.0.0-compose.N)}"
case "$N" in *[!0-9]*|'') echo "check-free: N must be a whole number, got '$N'" >&2; exit 64 ;; esac

TAG="v3.0.0-compose.$N"
PUBLIC_REPO="${HERMES_APP_RELEASE_REPO:-ryderdavid/hermes-android}"
RELEASES_DIR="${HERMES_APP_RELEASES_DIR:-$HOME/Code/hermes-material-releases}"
APK="$RELEASES_DIR/hermes-compose-3.0.0-compose.$N.apk"
ROOT="$(git rev-parse --show-toplevel)"
taken=0

say() { echo "check-free: $*" >&2; }

if git -C "$ROOT" rev-parse -q --verify "refs/tags/$TAG" >/dev/null; then
  say "tag $TAG already exists in this repository"; taken=1
fi

# 0 = found, 2 = not found, anything else = could not ask.
set +e
git -C "$ROOT" ls-remote --exit-code --tags origin "refs/tags/$TAG" >/dev/null 2>&1
remote=$?
set -e
case "$remote" in
  0) say "tag $TAG already exists on origin"; taken=1 ;;
  2) ;;
  *) say "could not ask origin about $TAG; refusing"; taken=1 ;;
esac

if command -v gh >/dev/null 2>&1; then
  set +e
  out="$(gh release view "$TAG" -R "$PUBLIC_REPO" 2>&1)"
  code=$?
  set -e
  if [ "$code" -eq 0 ]; then
    say "release $TAG already exists on $PUBLIC_REPO"; taken=1
  elif ! printf '%s' "$out" | grep -qi "not found"; then
    say "could not ask $PUBLIC_REPO about $TAG; refusing: $out"; taken=1
  fi
else
  say "gh is not installed, so $PUBLIC_REPO cannot be checked; refusing"; taken=1
fi

if [ -e "$APK" ]; then
  say "$APK already exists"; taken=1
fi

if [ "$taken" -ne 0 ]; then
  say "version $N is taken or could not be checked. Pick the next free number."
  exit 1
fi
echo "check-free: version $N is free ($TAG)."
