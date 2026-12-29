#!/usr/bin/env bash
# Signs a release (docs/signing-key.md), for the Release workflow.
#   tools/sign.sh <unsigned.apk> <signed.apk>
# Reads the key from SIGNING_KEY_BASE64 and its password from SIGNING_KEY_PASSWORD, and never prints either.
# Stops unless the key is the one whose fingerprint is in signing/release-fingerprint.txt: a release signed with another
# key couldn't update the app on anyone's phone.
set -euo pipefail

unsigned="$1" signed="$2"
apksigner="${APKSIGNER:-${ANDROID_HOME:-}/build-tools/34.0.0/apksigner}"
fingerprint_file="$(dirname "$0")/../signing/release-fingerprint.txt"

stop() { echo "::error::$1" >&2; exit 1; }

[[ -n ${SIGNING_KEY_BASE64:-} && -n ${SIGNING_KEY_PASSWORD:-} ]] ||
    stop "The signing key isn't in the release environment's secrets yet (docs/signing-key.md)."
expected="$(grep -v "^#" "$fingerprint_file" | sed "s/^[[:space:]]*SHA256://" | tr -d ":[:space:]" | tr "[:upper:]" "[:lower:]")"
[[ $expected =~ ^[0-9a-f]{64}$ ]] ||
    stop "signing/release-fingerprint.txt doesn't have the key's fingerprint yet (docs/signing-key.md)."

folder="$(mktemp -d)"
trap 'rm -rf "$folder"' EXIT
(umask 077; base64 --decode --ignore-garbage <<< "$SIGNING_KEY_BASE64" > "$folder/key.p12")

mkdir -p "$(dirname "$signed")"
"$apksigner" sign --ks "$folder/key.p12" --ks-type PKCS12 --ks-pass env:SIGNING_KEY_PASSWORD \
    --v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled true \
    --out "$folder/signed.apk" "$unsigned"

found="$("$apksigner" verify --min-sdk-version 24 --print-certs "$folder/signed.apk" |
    sed -n 's/^Signer #1 certificate SHA-256 digest: //p')"
[[ $found == "$expected" ]] ||
    stop "This isn't the app's key. Its fingerprint is $found, and signing/release-fingerprint.txt has $expected."
cp "$folder/signed.apk" "$signed"
echo "Signed: $signed"
