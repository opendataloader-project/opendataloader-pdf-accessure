#!/bin/bash

# Calls the Central Publisher API (https://central.sonatype.org/publish/publish-portal-api/)
# with the Portal user token in MAVEN_CENTRAL_USERNAME and MAVEN_CENTRAL_PASSWORD.
#
#   scripts/central.sh published <version>   prints `true` or `false`: whether Maven
#                                             Central has this library at <version>
#   scripts/central.sh drop <deployment-id>  drops a deployment that Central has
#                                             validated, or failed, and not published
#
# Exit status: 0 on success, 3 when Central refuses the token (HTTP 401 or 403), 1 on
# any other failure.
#
# The token is read from the environment, never from arguments, and goes to curl in a
# config read from stdin, so that it is not in the arguments of any process. Nothing
# secret is printed.

set -euo pipefail

NAMESPACE='org.opendataloader'
NAME='opendataloader-pdf-accessure'
API='https://central.sonatype.com/api/v1/publisher'

die() { echo "central.sh: $1" >&2; exit "${2:-1}"; }

[ -n "${MAVEN_CENTRAL_USERNAME:-}" ] || die 'MAVEN_CENTRAL_USERNAME is unset or empty'
[ -n "${MAVEN_CENTRAL_PASSWORD:-}" ] || die 'MAVEN_CENTRAL_PASSWORD is unset or empty'

# base64 takes any bytes, and its output is [A-Za-z0-9+/=] only, so it is safe inside the
# quoted header of the curl config. The token is never printed. Do not print an
# `::add-mask::` for it either: stdout is the answer of `published`, which callers read.
token="$(printf '%s:%s' "$MAVEN_CENTRAL_USERNAME" "$MAVEN_CENTRAL_PASSWORD" | base64 | tr -d '\n')"

# call METHOD URL BODY_FILE: prints the HTTP status, 000 when Central was not reached.
call() {
  local code
  code="$(curl -sS --retry 3 --max-time 60 -X "$1" -o "$3" -w '%{http_code}' \
            --config /dev/stdin "$2" <<EOF || true
header = "Authorization: Bearer ${token}"
EOF
)"
  echo "${code:-000}"
}

refused() {
  case "$1" in
    401|403) die "Central refused the token (HTTP $1)" 3 ;;
  esac
}

case "${1:-}" in
  published)
    version="${2:-}"
    [[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+(-[0-9A-Za-z.-]+)?$ ]] \
      || die "version '$version' is not N.N.N[-suffix]"
    body="$(mktemp "${RUNNER_TEMP:-${TMPDIR:-/tmp}}/central.XXXXXX")"
    trap 'rm -f "$body"' EXIT
    code="$(call GET "$API/published?namespace=$NAMESPACE&name=$NAME&version=$version" "$body")"
    refused "$code"
    [ "$code" = 200 ] || die "Central did not answer (HTTP $code)"
    # jq prints nothing for an empty body, so the answer is checked as well as parsed.
    answer="$(jq -r 'if (.published | type) == "boolean" then .published
                     else error("no boolean `published` in the answer") end' "$body" 2>/dev/null || true)"
    case "$answer" in
      true|false) echo "$answer" ;;
      *) die 'Central answered something other than {"published": true|false}' ;;
    esac
    ;;
  drop)
    id="${2:-}"
    [[ "$id" =~ ^[0-9A-Fa-f-]{36}$ ]] || die "'$id' is not a deployment id"
    code="$(call DELETE "$API/deployment/$id" /dev/null)"
    refused "$code"
    [[ "$code" == 2?? ]] || die "Central did not drop deployment $id (HTTP $code)"
    echo "dropped deployment $id"
    ;;
  *)
    die 'usage: central.sh published <version> | drop <deployment-id>'
    ;;
esac
