#!/bin/bash

# Checks that a release can publish to Maven Central, before it builds anything:
#
#   central    the Portal user token (MAVEN_CENTRAL_USERNAME, MAVEN_CENTRAL_PASSWORD)
#              authenticates
#   gpg        the signing key (MAVEN_GPG_KEY) imports, and signs with its passphrase
#              (MAVEN_GPG_PASSPHRASE)
#   key server the public key of the signing key is on a key server that Central
#              reads; Central refuses a signature it cannot check
#   version    only when VERSION is set: it is N.N.N[-suffix], pom.xml pins a released
#              core, and whether Central has it already
#
# Every check runs, and the script fails when one fails. Secrets come from the
# environment; nothing secret is printed.
#
# Usage: VERSION=0.1.9 scripts/preflight.sh   (VERSION may be empty, or start with v)

set -euo pipefail

cd "$(dirname "$0")/.."

# The key servers that Central reads, as https lookups by fingerprint.
KEY_SERVERS=(
  'https://keyserver.ubuntu.com/pks/lookup?op=get&search=0x%s'
  'https://keys.openpgp.org/vks/v1/by-fingerprint/%s'
)

RESULTS=()
FAILED=0
pass() { RESULTS+=("PASS|$1"); echo "PASS  $1"; }
fail() { RESULTS+=("FAIL|$1"); echo "FAIL  $1" >&2; FAILED=1; }

VERSION="${VERSION:-}"
VERSION="${VERSION#v}"
PUBLISHED=''   # true or false once the central check has asked

check_central() {
  local label='Maven Central token' probe="${VERSION:-0.0.0}" out status=0
  # An invalid VERSION is the version check's to report; probe a valid one.
  [[ "$probe" =~ ^[0-9]+\.[0-9]+\.[0-9]+(-[0-9A-Za-z.-]+)?$ ]] || probe='0.0.0'
  out="$(scripts/central.sh published "$probe" 2>&1)" || status=$?
  case "$status" in
    0) pass "$label"; if [ -n "$VERSION" ]; then PUBLISHED="$out"; fi ;;
    3) fail "$label: refused, check MAVEN_CENTRAL_USERNAME and MAVEN_CENTRAL_PASSWORD" ;;
    *) fail "$label: ${out##*central.sh: }" ;;
  esac
}

check_gpg() {
  local label='GPG signing key'
  if [ -z "${MAVEN_GPG_KEY:-}" ] || [ -z "${MAVEN_GPG_PASSPHRASE:-}" ]; then
    fail "$label: MAVEN_GPG_KEY or MAVEN_GPG_PASSPHRASE is unset or empty"
    return
  fi
  if ! printf '%s' "$MAVEN_GPG_KEY" | gpg --homedir "$GNUPGHOME" --batch --import >/dev/null 2>&1; then
    fail "$label: MAVEN_GPG_KEY does not import"
    return
  fi
  FINGERPRINT="$(gpg --homedir "$GNUPGHOME" --batch --with-colons --list-secret-keys \
                   | awk -F: '$1 == "fpr" { print $10; exit }')"
  echo "preflight" > "$WORK/probe.txt"
  # The passphrase goes in on stdin, never as an argument.
  if ! printf '%s' "$MAVEN_GPG_PASSPHRASE" \
       | gpg --homedir "$GNUPGHOME" --batch --yes --pinentry-mode loopback --passphrase-fd 0 \
             --detach-sign --armor -o "$WORK/probe.txt.asc" "$WORK/probe.txt" >/dev/null 2>&1; then
    fail "$label: does not sign with MAVEN_GPG_PASSPHRASE"
    return
  fi
  if gpg --homedir "$GNUPGHOME" --batch --verify "$WORK/probe.txt.asc" "$WORK/probe.txt" >/dev/null 2>&1; then
    pass "$label ($FINGERPRINT)"
  else
    fail "$label: its signature does not verify"
  fi
}

check_key_server() {
  local label='Public key on a key server' template url host code
  if [ -z "${FINGERPRINT:-}" ]; then
    fail "$label: no signing key to look up"
    return
  fi
  for template in "${KEY_SERVERS[@]}"; do
    # shellcheck disable=SC2059 # the template is ours
    url="$(printf "$template" "$FINGERPRINT")"
    code="$(curl -sS --retry 2 --max-time 30 -o /dev/null -w '%{http_code}' "$url" 2>/dev/null || true)"
    if [ "$code" = 200 ]; then
      host="${url#https://}"
      pass "$label (${host%%/*})"
      return
    fi
  done
  fail "$label: no key server has $FINGERPRINT; send it with gpg --keyserver keyserver.ubuntu.com --send-keys $FINGERPRINT"
}

check_version() {
  local label="Version $VERSION" core
  [ -n "$VERSION" ] || return 0
  if [[ ! "$VERSION" =~ ^[0-9]+\.[0-9]+\.[0-9]+(-[0-9A-Za-z.-]+)?$ ]]; then
    fail "$label: not N.N.N[-suffix]"
    return
  fi
  if [[ "$VERSION" == *-SNAPSHOT ]]; then
    fail "$label: a release cannot be a -SNAPSHOT"
    return
  fi
  # The enforcer rule in pom.xml refuses this too, but only after the build.
  core="$(sed -n 's/.*<opendataloader\.version>\(.*\)<\/opendataloader\.version>.*/\1/p' pom.xml)"
  if [[ "$core" == *-SNAPSHOT ]]; then
    fail "$label: pom.xml pins core $core; pin a released core before a release"
    return
  fi
  case "$PUBLISHED" in
    false) pass "$label (not on Maven Central yet; core $core)" ;;
    true)  pass "$label (already on Maven Central: a release skips the deploy; core $core)" ;;
    *)     pass "$label (core $core; whether Central has it is unknown: see the token check)" ;;
  esac
}

write_summary() {
  [ -n "${GITHUB_STEP_SUMMARY:-}" ] || return 0
  local line
  {
    echo '### Preflight'
    echo
    echo '| | Check |'
    echo '|:--|:--|'
    for line in "${RESULTS[@]}"; do
      if [ "${line%%|*}" = PASS ]; then echo "| ✅ | ${line#*|} |"; else echo "| ❌ | ${line#*|} |"; fi
    done
    echo
    if [ "$FAILED" -eq 0 ]; then echo 'A release can publish.'; else echo '**A release cannot publish: fix the checks above.**'; fi
  } >> "$GITHUB_STEP_SUMMARY"
}

# RUNNER_TEMP in CI, so that the imported private key is not under a shared /tmp.
if [ "${CI:-}" = true ] && [ -z "${RUNNER_TEMP:-}" ]; then
  echo 'RUNNER_TEMP is unset; refusing to import the signing key elsewhere' >&2
  exit 1
fi
WORK="$(mktemp -d "${RUNNER_TEMP:-${TMPDIR:-/tmp}}/preflight.XXXXXX")"
GNUPGHOME="$WORK/gnupg"
mkdir -m 700 "$GNUPGHOME"
# Stop the gpg-agent of this keyring, which holds the passphrase, before removing it.
trap 'gpgconf --homedir "$GNUPGHOME" --kill all >/dev/null 2>&1 || true; rm -rf "$WORK"' EXIT

check_central
check_gpg
check_key_server
check_version
write_summary

exit "$FAILED"
