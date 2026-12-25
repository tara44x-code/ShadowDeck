#!/bin/bash
# Signs an APK with the private release key and proves with the old public key that this is still the same app, so
# that Android 9 and newer take it as an update. From then on they refuse anything signed with the old key alone.
# signing/sign.sh in.apk out.apk    SIGNING_KEY = <password>.<PKCS12 in base64>, a repository secret
set -euo pipefail
in=$1 out=$2 here=$(dirname "$0") tool="$ANDROID_HOME/build-tools/35.0.0/apksigner"
work=$(mktemp -d); trap 'rm -rf "$work"' EXIT; chmod 700 "$work"
old=(--ks "$here/beta.jks" --ks-key-alias beta --ks-pass pass:shadowdeck)
if [ -n "${SIGNING_KEY:-}" ]; then
  key=$(printf '%s' "$SIGNING_KEY" | tr -d '[:space:]')
  export KEY_PASS="${key%%.*}"; echo "::add-mask::$KEY_PASS"
  printf '%s' "${key#*.}" | base64 -d > "$work/new.p12" || { echo "The SIGNING_KEY secret is damaged: copy it again, whole."; exit 1; }
  want=$(cat "$here/release.sha256")
else
  case "${GITHUB_REF:-}" in refs/tags/*) echo "No release without the SIGNING_KEY secret."; exit 1;; esac
  echo "::warning::No SIGNING_KEY secret: signed with a throwaway key, only good for tests."
  export KEY_PASS=$(openssl rand -hex 16); want=
  keytool -genkeypair -storetype PKCS12 -keystore "$work/new.p12" -storepass:env KEY_PASS -alias release -keyalg EC -groupname secp256r1 -validity 30 -dname "CN=Test"
fi
new=(--ks "$work/new.p12" --ks-key-alias release --ks-pass env:KEY_PASS)
"$tool" rotate --out "$work/lineage" --old-signer "${old[@]}" --set-rollback false --new-signer "${new[@]}"
"$tool" sign --lineage "$work/lineage" --rotation-min-sdk-version 28 --out "$out" "${old[@]}" --next-signer "${new[@]}" "$in"
rm -f "$out.idsig"
"$tool" verify --min-sdk-version 28 --print-certs "$out" | tee "$work/certs"
got=$(sed -n 's/.*certificate SHA-256 digest: //p' "$work/certs" | head -1)
[ -z "$want" ] || [ "$got" = "$want" ] || { echo "Signed with $got instead of $want"; exit 1; }
[ "$got" != 125ba6008cca11bb9acf72647f6f6b58c0ec862e1daadc2d7ba660af3abbd712 ] || { echo "Still the old key"; exit 1; }
"$tool" verify --min-sdk-version 26 --max-sdk-version 27 "$out"
