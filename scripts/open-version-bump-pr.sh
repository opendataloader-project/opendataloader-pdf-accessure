#!/bin/bash

# Moves main to the next development version after a release, through a pull request.
#
# main takes changes through a pull request only, and a workflow run cannot bypass that
# rule: `github-actions` is not an actor that a ruleset bypass list can hold. The rule asks
# for no approving review and no status check, so the pull request opened here can be
# merged as soon as it is open.
#
# The next version is the patch after the released one (N.N.N+1-SNAPSHOT), or, after a
# prerelease N.N.N-x, N.N.N-SNAPSHOT. Raise the minor or major version by hand.
#
# Usage, in release.yml: RELEASED_TAG=v0.1.9 GH_TOKEN=... scripts/open-version-bump-pr.sh

set -euo pipefail

: "${RELEASED_TAG:?}" "${GH_TOKEN:?}" "${GITHUB_REPOSITORY:?}"
export GH_REPO="$GITHUB_REPOSITORY"

version="${RELEASED_TAG#v}"
[[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+(-[0-9A-Za-z.-]+)?$ ]] \
  || { echo "::error::tag '$RELEASED_TAG' is not vN.N.N[-suffix]" >&2; exit 1; }
if [[ "$version" == *-* ]]; then
  next="${version%%-*}-SNAPSHOT"
else
  IFS=. read -r major minor patch <<< "$version"
  next="${major}.${minor}.$((patch + 1))-SNAPSHOT"
fi

branch="chore/begin-${next}"
url=''
pushed=0

revision() { sed -n 's:.*<revision>\(.*\)</revision>.*:\1:p' pom.xml | head -n1; }

# Called as a condition, which suspends `set -e` in its body, so every command has its
# own guard. Returns 0 when the bump landed, 2 when main declares $next already, 3 when
# main is past $next (a rerun of an older release), and 1 to ask for another attempt:
# main moving on while a release finishes is normal, and each attempt starts from main
# as it is then.
attempt_bump() {
  git fetch --no-tags origin main || return 1
  git checkout --detach --force FETCH_HEAD || return 1

  local current
  current="$(revision)"
  [[ -n "$current" ]] || { echo "::error::pom.xml on main declares no <revision>" >&2; return 1; }
  [[ "$current" == "$next" ]] && return 2
  if [[ "$(printf '%s\n%s\n' "${current%%-*}" "${next%%-*}" | sort -V | tail -n1)" == "${current%%-*}" ]]; then
    echo "main declares $current, past $next from $RELEASED_TAG: left as it is"
    return 3
  fi

  # -i.bak, which GNU and BSD sed read alike.
  sed -i.bak "s:<revision>${current}</revision>:<revision>${next}</revision>:" pom.xml || return 1
  rm -f pom.xml.bak
  [[ "$(revision)" == "$next" ]] || { echo "::error::pom.xml does not declare $next" >&2; return 1; }

  git -c user.name='github-actions[bot]' \
      -c user.email='41898282+github-actions[bot]@users.noreply.github.com' \
      commit --quiet -m "chore: begin $next" pom.xml || return 1
  local head_sha
  head_sha="$(git rev-parse HEAD)" || return 1

  # --force: the branch belongs to this script, and a commit that an earlier attempt
  # left on it is never the one to keep.
  git push --force origin "HEAD:refs/heads/${branch}" || return 1
  pushed=1

  # Reuse the pull request of an earlier attempt: this repository's, at this commit.
  local found
  found="$(gh pr list --head "$branch" --base main --state open \
             --json url,isCrossRepository,headRefOid \
           | jq -r --arg sha "$head_sha" \
               'map(select(.isCrossRepository == false and .headRefOid == $sha)) | .[0].url // empty')" \
    || return 1
  if [[ -n "$found" ]]; then
    url="$found"
  else
    url="$(gh pr create --base main --head "$branch" --title "chore: begin $next" \
             --body "Opened by the $RELEASED_TAG release run, which published $version. Merging this moves main to $next.")" || {
      echo "::warning::could not open the pull request; Actions may not be allowed to create one" >&2
      return 1
    }
  fi
  echo "pull request: $url"

  # GitHub computes mergeability after the pull request opens, so a refusal may be
  # stale; --match-head-commit keeps the merge to the commit pushed here.
  local _
  for _ in 1 2 3 4 5 6 7 8 9 10; do
    gh pr merge "$url" --rebase --match-head-commit "$head_sha" && return 0
    sleep 6
  done
  return 1
}

discard_branch() {
  if [[ -n "$url" ]]; then
    gh pr close "$url" --delete-branch --comment "The $RELEASED_TAG release run did not land this bump." || true
  elif [[ $pushed -eq 1 ]]; then
    git push --delete origin "$branch" || true
  fi
}

status=1
for attempt in 1 2 3; do
  attempt_bump && { status=0; break; }
  rc=$?
  if [[ $rc -eq 2 || $rc -eq 3 ]]; then status=$rc; break; fi
  echo "attempt $attempt/3 did not land the bump" >&2
done

case "$status" in
  0|2)
    if [[ "$status" == 2 ]]; then
      echo "main declares $next already"
      discard_branch
    fi
    # A merge made with GITHUB_TOKEN starts no workflow, so the first snapshot of the new
    # version is asked for here.
    gh workflow run snapshot.yml --ref main \
      || { echo "::error::main declares $next, but snapshot.yml could not be started" >&2; exit 1; }
    ;;
  3)
    discard_branch
    ;;
  *)
    discard_branch
    echo "::error::could not land the version bump; main still declares the released version" >&2
    exit 1
    ;;
esac
