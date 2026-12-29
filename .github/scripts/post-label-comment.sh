#!/bin/bash -e
#
# Posts the canned comment for a label on an issue or PR, at most once.
#
# Usage: post-label-comment.sh <number> <slug> [<base>]
#        post-label-comment.sh --check
#
# <slug> names a file under .github/label-comments/ without the .md extension, e.g. `too-large`
# or `issues/needs-author-feedback`. The first line of that file must be the hidden marker
# `<!-- label-comment:<slug> -->`. If a bot has already posted a comment containing the marker,
# nothing is posted, so re-applying a label never posts again. A missing file is an error:
# callers decide which labels have a canned comment.
#
# Every `{{base}}` in the file is replaced with <base>, the PR's target branch, so instructions
# for PRs into release branches don't point at main. Issue comment files must not use it.
#
# --check validates every comment file, checks that the label lists in label-comments.yaml and
# the files match one to one, and that each listed label exists in the repo.
#
# Requires GH_REPO and GH_TOKEN in the environment.

set -euo pipefail

: "${GH_REPO:?GH_REPO must be set}"
: "${GH_TOKEN:?GH_TOKEN must be set}"

dir="$(dirname "$0")/../label-comments"
workflow="$(dirname "$0")/../workflows/label-comments.yaml"

# "needs author feedback" -> "needs-author-feedback", as label-comments.yaml does.
to_slug() {
  tr '[:upper:] ' '[:lower:]-' <<< "$1"
}

# Prints an error annotation and returns 1 if the comment file for <slug> is missing or malformed.
check_file() {
  local slug="$1"
  local file=".github/label-comments/$slug.md"
  local path="$dir/$slug.md"
  local expected="<!-- label-comment:$slug -->"
  if [ ! -f "$path" ]; then
    echo "::error::No canned comment for '$slug': expected $file" >&2
    return 1
  fi
  if [[ "$(head -n 1 "$path")" != "$expected" ]]; then
    echo "::error file=$file,line=1::First line must be exactly '$expected'" >&2
    return 1
  fi
  if [[ -z "$(tail -n +2 "$path" | tr -d '[:space:]')" ]]; then
    echo "::error file=$file::No comment text after the marker line" >&2
    return 1
  fi
  if [[ "$slug" == issues/* ]] && grep -qF '{{base}}' "$path"; then
    echo "::error file=$file::Issue comments have no base branch, so they can't use {{base}}" >&2
    return 1
  fi
}

check_all() {
  local failed=0 lists=() listed="" kind label slug f list repo_labels
  # The PR list comes first in the job's `if:`, then the issue list.
  while IFS= read -r list; do
    lists+=("$list")
  done < <(grep -oE "fromJSON\('\[[^]]*\]'\), github\.event\.label\.name" "$workflow" |
    sed -E "s/^fromJSON\('(.*)'\).*/\1/")
  if [ "${#lists[@]}" -ne 2 ]; then
    echo "::error file=.github/workflows/label-comments.yaml::Expected 2 label lists (PRs, issues), found ${#lists[@]}" >&2
    return 1
  fi
  repo_labels=$(gh label list --repo "$GH_REPO" --limit 1000 --json name --jq '.[].name') ||
    { echo "::error::Failed to list the repo's labels" >&2; return 1; }

  for kind in "" "issues/"; do
    list="${lists[0]}"
    [ -n "$kind" ] && list="${lists[1]}"
    while IFS= read -r label; do
      slug="$kind$(to_slug "$label")"
      listed+="$slug"$'\n'
      check_file "$slug" || failed=1
      if ! grep -qxF -- "$label" <<< "$repo_labels"; then
        echo "::error file=.github/workflows/label-comments.yaml::Label '$label' doesn't exist in $GH_REPO" >&2
        failed=1
      fi
    done < <(jq -r '.[]' <<< "$list")
  done

  for f in "$dir"/*.md "$dir"/issues/*.md; do
    slug="${f#"$dir"/}"
    slug="${slug%.md}"
    if ! grep -qxF -- "$slug" <<< "$listed"; then
      echo "::error file=.github/label-comments/$slug.md::No label in label-comments.yaml uses this file" >&2
      failed=1
    fi
  done
  [ "$failed" -eq 0 ] && echo "All label comments are valid"
  return "$failed"
}

if [ "${1:-}" = "--check" ]; then
  check_all
  exit
fi

number="${1:?usage: post-label-comment.sh <number> <slug> [<base>]}"
slug="${2:?usage: post-label-comment.sh <number> <slug> [<base>]}"
base="${3:-}"

if ! [[ "$number" =~ ^[0-9]+$ ]]; then
  echo "::error::Invalid issue/PR number: $number" >&2
  exit 1
fi
if ! [[ "$slug" =~ ^[a-z0-9-]+(/[a-z0-9-]+)?$ ]]; then
  echo "::error::Invalid slug: $slug" >&2
  exit 1
fi
if [[ "$slug" != issues/* ]] && ! [[ "$base" =~ ^[A-Za-z0-9._/-]+$ ]]; then
  echo "::error::Invalid or missing base branch for a PR comment: $base" >&2
  exit 1
fi
check_file "$slug"
body=$(<"$dir/$slug.md")
body="${body//\{\{base\}\}/$base}"

# Only bots' comments count, so a person can't suppress the comment by posting the marker. Any bot counts, so a
# workflow posting with an app token and this one posting with GITHUB_TOKEN don't both post. The marker contains only
# [a-z0-9/-] besides its fixed text, so it is safe inside the jq string. --paginate prints one result per page.
expected="<!-- label-comment:$slug -->"
posted=$(gh api --paginate "repos/$GH_REPO/issues/$number/comments" \
  --jq "[.[] | select(.user.type == \"Bot\") | .body | contains(\"$expected\")] | any") ||
  { echo "::error::#$number: failed to list comments" >&2; exit 1; }
if [[ "$posted" == *true* ]]; then
  echo "#$number: '$slug' comment already posted, skipping"
  exit 0
fi

gh api --silent "repos/$GH_REPO/issues/$number/comments" -f "body=$body" ||
  { echo "::error::#$number: failed to post the '$slug' comment" >&2; exit 1; }
echo "#$number: posted '$slug' comment"
