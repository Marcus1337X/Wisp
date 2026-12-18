#!/bin/sh
set -eu
umask 077
keys="$HOME/.local/share/wisp"
test -r "$keys/release.p12"
test -r "$keys/password"
test ! -e "$2"
export WISP_PASS="$(cat "$keys/password")"
expected=$(cat "$(dirname "$0")/certificate.sha256")
cert=$(keytool -exportcert -alias wisp -keystore "$keys/release.p12" -storepass:env WISP_PASS | sha256sum | cut -d' ' -f1)
test "$expected" = "$cert"
apksigner sign --ks "$keys/release.p12" --ks-key-alias wisp --ks-pass env:WISP_PASS --alignment-preserved true --v1-signing-enabled false --v4-signing-enabled false --out "$2" "$1"
unset WISP_PASS
apksigner verify --verbose --print-certs "$2" > "$2.verify"
grep -F "certificate SHA-256 digest: $expected" "$2.verify"
rm "$2.verify"
