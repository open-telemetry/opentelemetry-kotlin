<!-- label-comment:merge-conflict -->
This PR has merge conflicts with `{{base}}`. Please merge the latest upstream `{{base}}` into your branch.

You can do this via:

```sh
git remote add upstream https://github.com/open-telemetry/opentelemetry-kotlin.git # one-time setup
git fetch upstream
git merge upstream/{{base}}
# resolve the conflicts in your editor, then:
git add -u
git commit --no-edit
./gradlew verify
git push
```

Once this is done, leave a comment on this PR and a maintainer will remove the label and take another look.
