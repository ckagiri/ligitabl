#!/usr/bin/env bash
# The release hold: while it is on, merges to main are tested but not deployed.
# release-hold.yml runs this from the Actions menu, and deploy.yml asks it before deploying.
# See "The release hold" in docs/production-deployment.md.
#
# The hold is an annotated git tag, deploy-hold: its message is the reason and its date the age.
# It isn't a repo variable because a workflow's own token can't change those.
#
# Usage:
#   release-hold.sh status                      print the hold, what is live and what is waiting
#   REASON="..." release-hold.sh hold           turn the hold on, or change its reason; REASON is optional
#   BACKUP_TAKEN=true release-hold.sh release   turn it off and deploy what is waiting
#   BACKUP_TAKEN=true release-hold.sh once      deploy main and leave the hold as it is
#   release-hold.sh gate                        deploy.yml: write deploy=true or false to its output
#   release-hold.sh check-order <sha>           deploy.yml: fail if a newer commit is already live
#
# BACKUP_TAKEN is needed only when migrations are waiting. Needs gh, signed in, and full git history.

set -euo pipefail

TAG_REF=refs/tags/deploy-hold
MIGRATIONS_DIR=model/src/main/resources/db/changelog

fail() {
  echo "::error::$1"
  exit 1
}

# Any failure here stops the script, so a hold that can't be read never counts as off.
load_state() {
  git fetch -q origin +refs/heads/main:refs/remotes/origin/main
  held=$(git ls-remote origin "$TAG_REF")
  reason="" since=""
  if [[ -n "$held" ]]; then
    git fetch -q origin "+$TAG_REF:$TAG_REF"
    reason=$(git for-each-ref --format='%(contents:subject)' "$TAG_REF")
    since=$(git for-each-ref --format='%(taggerdate:relative)' "$TAG_REF")
  fi
  load_live
  waiting="" migrations=""
  if [[ -n "$live" ]]; then
    waiting=$(git log --format='- %h %s' "$live..origin/main")
    migrations=$(git diff --name-only "$live" origin/main -- "$MIGRATIONS_DIR")
  fi
}

# The commit of the last deploy that ended healthy, or empty if none is recorded.
load_live() {
  # shellcheck disable=SC2016 # $owner and $name are GraphQL variables
  live=$(gh api graphql -F owner='{owner}' -F name='{repo}' -f query='
    query($owner: String!, $name: String!) {
      repository(owner: $owner, name: $name) {
        deployments(first: 50, environments: ["production"], orderBy: {field: CREATED_AT, direction: DESC}) {
          nodes { commitOid latestStatus { state } }
        }
      }
    }' --jq '[.data.repository.deployments.nodes[] | select(.latestStatus.state == "SUCCESS")][0].commitOid // ""')
}

print_status() {
  if [[ -n "$held" ]]; then
    printf '### ⏸️ Deploys are on hold\n\n**Reason:** %s (set %s)\n\n' "$reason" "$since"
  else
    printf '### ▶️ Deploys are not on hold\n\n'
  fi
  if [[ -z "$live" ]]; then
    printf 'No deploy has been recorded yet, so what is waiting is unknown.\n'
    return
  fi
  printf '**Live:** %s\n\n' "$(git log -1 --format='%h %s' "$live")"
  if [[ -z "$waiting" ]]; then
    printf 'Nothing is waiting.\n'
    return
  fi
  printf '**Waiting:**\n%s\n' "$waiting"
  if [[ -n "$migrations" ]]; then
    printf '\n**⚠️ Migrations are waiting. Back up the database before deploying:**\n'
    printf '%s\n' "$migrations" | sed 's/^/- /'
  fi
}

# To the run's summary page, or to the terminal when run by hand.
report() {
  print_status >> "${GITHUB_STEP_SUMMARY:-/dev/stdout}"
}

require_backup() {
  if [[ "${BACKUP_TAKEN:-}" == true ]]; then return; fi
  if [[ -z "$live" ]]; then
    report
    fail "It isn't known which migrations are waiting. Back up the database, tick the box and run this again."
  elif [[ -n "$migrations" ]]; then
    report
    fail "Migrations are waiting. Back up the database, tick the box and run this again."
  fi
}

start_deploy() {
  gh workflow run deploy.yml --ref main || return 1
  echo "::notice::Deploy started. Follow it under Actions, Build, Test & Deploy."
}

hold() {
  local text
  text=$(printf '%s' "${REASON:-}" | tr '\r\n' '  ' | sed 's/^ *//; s/ *$//')
  if [[ -z "$text" ]]; then
    held=$(git ls-remote origin "$TAG_REF")
    if [[ -n "$held" ]]; then
      load_state
      report
      echo "::notice::The hold was already on. Its reason hasn't changed."
      return
    fi
    text="No reason given"
  fi
  git fetch -q origin +refs/heads/main:refs/remotes/origin/main
  git tag -f -a deploy-hold -m "$text" origin/main > /dev/null
  git push -q -f origin "$TAG_REF"
  load_state
  report
}

release() {
  load_state
  require_backup
  report
  if [[ -n "$held" ]]; then git push -q origin ":$TAG_REF"; fi
  if [[ -n "$live" && -z "$waiting" ]]; then
    echo "::notice::The hold is off. Nothing was waiting, so nothing is deploying."
    return
  fi
  start_deploy || fail "The hold is off, but the deploy didn't start and nothing is deploying. Run this again."
}

once() {
  load_state
  require_backup
  report
  start_deploy || fail "The deploy didn't start. Nothing is deploying."
}

# A deploy started by hand goes ahead during a hold: that is how release and once deploy.
gate() {
  local deploy=true
  load_state
  if [[ -n "$held" && "$GITHUB_EVENT_NAME" == push ]]; then
    deploy=false
    echo "::warning title=Not deployed: deploys are on hold::${reason//\%/%25}"
    report
  fi
  echo "deploy=$deploy" >> "$GITHUB_OUTPUT"
}

# Merges close together can finish their tests out of order, and the database only migrates forward.
check_order() {
  local sha=$1 result=0
  git fetch -q origin +refs/heads/main:refs/remotes/origin/main
  load_live
  if [[ -z "$live" || "$live" == "$sha" ]]; then return; fi
  git merge-base --is-ancestor "$sha" "$live" || result=$?
  case $result in
    0) fail "A newer commit is already live. Nothing was deployed." ;;
    1) ;;
    *) fail "Couldn't compare this commit with the live one. Nothing was deployed." ;;
  esac
}

case "${1:-}" in
  status)
    load_state
    report
    ;;
  hold) hold ;;
  release) release ;;
  once) once ;;
  gate) gate ;;
  check-order) check_order "${2:?commit sha}" ;;
  *) fail "Unknown action: ${1:-none}" ;;
esac
