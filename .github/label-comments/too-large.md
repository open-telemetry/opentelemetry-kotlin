<!-- label-comment:too-large -->
Thanks for the PR! It's too large for us to review well. PRs must change fewer than 500 lines (additions + deletions);
aim for 400 or fewer to leave room for review changes. In our experience smaller PRs get reviewed and merged faster.
You can check the size with `git fetch upstream && git diff --shortstat upstream/{{base}}...HEAD` (add the remote
first with `git remote add upstream https://github.com/open-telemetry/opentelemetry-kotlin.git` if needed). See
[Pull requests](https://github.com/open-telemetry/opentelemetry-kotlin/blob/main/CONTRIBUTING.md#pull-requests).

Please split it into smaller PRs:

- Base each PR on `{{base}}`. Stacked PRs don't work from a fork, because a fork's branch can't be the base of a PR here.
- If the pieces depend on each other, open the first one now and each following one once the previous one merges.
  Otherwise open them all now.
- Link the new PRs here, then close this one.
