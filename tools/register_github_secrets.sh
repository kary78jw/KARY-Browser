#!/usr/bin/env bash
# Run on your own trusted computer after logging in with gh. Never commit signing files.
set -euo pipefail
if [[ "$#" != 2 ]]; then
  echo "Usage: $0 OWNER/REPO /path/to/extracted/signing-backup" >&2
  exit 2
fi
repo="$1"
sign_dir="$2"
[[ "$repo" =~ ^[A-Za-z0-9][A-Za-z0-9-]*/[A-Za-z0-9_.-]+$ ]]
key="$sign_dir/kary-browser.p12"
password="$sign_dir/pass"
test -f "$key" && test -f "$password"
gh auth status >/dev/null
[[ "$(gh repo view "$repo" --json visibility --jq .visibility)" == PUBLIC ]] || {
  echo "This updater requires an approved public release repository; no visibility change was made." >&2; exit 1;
}
# The certificate is public; only the correct KARY 2.0.7+ key may be registered.
fingerprint="$(LC_ALL=C keytool -list -v -keystore "$key" -storepass:file "$password" -alias karybrowser |
  awk '/SHA256:/{print $2;exit}' | tr -d ':' | tr '[:upper:]' '[:lower:]')"
[[ "$fingerprint" == b053a578108fde93c380eb34532e2ad40564af469fe447ee1d725644d9a86fb3 ]] || {
  echo "Signing identity differs from KARY 2.0.7+. Nothing was uploaded." >&2; exit 1;
}
printf 'Register encrypted signing secrets in %s? [y/N] ' "$repo"
read -r choice
[[ "$choice" == y || "$choice" == Y ]] || exit 1
python3 -c 'import base64,sys;sys.stdout.write(base64.b64encode(open(sys.argv[1],"rb").read()).decode())' "$key" |
  gh secret set KARY_KEYSTORE_B64 --repo "$repo"
python3 -c 'import sys;sys.stdout.write(open(sys.argv[1],encoding="utf-8").read().rstrip("\r\n"))' "$password" |
  gh secret set KARY_KEYSTORE_PASSWORD --repo "$repo"
echo "Secrets registered. Run KARY stable engine build and release in GitHub Actions."
