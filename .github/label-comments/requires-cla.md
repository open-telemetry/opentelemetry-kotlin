<!-- label-comment:requires-cla -->
Thanks for the PR! We can't review or merge it until every commit author and co-author has signed the
CNCF Contributor License Agreement.

1. Follow the link in the EasyCLA comment on this PR to sign. Check that each commit's author email is linked to your
   GitHub account.
2. AI tools can't be commit authors or co-authors, because they can't sign the CLA. If you haven't added the upstream
   remote yet, run `git remote add upstream https://github.com/open-telemetry/opentelemetry-kotlin.git` first. Then
   list the authors and co-authors:
   ```sh
   git fetch upstream
   git log upstream/{{base}}..HEAD --format='%h %an <%ae> %(trailers:key=Co-authored-by)'
   ```
   To fix them, run `git rebase -i --rebase-merges upstream/{{base}}` and mark the affected commits as `edit`. At each one,
   run `git commit --amend` and delete any AI `Co-authored-by:` line in the editor. Add `--reset-author` only if the
   commit's author is an AI tool; otherwise preserve the original human author. Then run `git rebase --continue`.
   Force-push when you're done. This is the one case where we ask you to rewrite history instead of adding commits.

The `requires CLA` label is removed automatically within a day of the EasyCLA check passing. If the check still isn't
passing 7 days after this label was added, the PR is closed automatically.
