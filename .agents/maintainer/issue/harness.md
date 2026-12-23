# The harness for issue work

`profile.json` names the minimal harness. It is a tool of the agent, not a file of this repository. This repository gives it the commands and adds no gates.

| Command | Use | Source |
|:--|:--|:--|
| `mvn -B -q -DskipTests package` | Build the base tree and the fix tree | `CONTRIBUTING.md` |
| `mvn -B test -Dtest=<Class>#<method>` | Run one case | The Surefire plugin in `pom.xml` |
| `mvn -B clean verify` | Run all tests | `.github/workflows/ci.yml` |

## What it checks

- The base tree and the fix tree build.
- Each `problem` case fails on the base with its symptom, and passes on the fix. Each `guard` passes on both.
- Each changed file is in the scope of the contract.
- All tests pass on the fix.
- The checks of the pull request pass, and each serious comment of a review bot has an answer.

## What it does not check

It does not compare the tagged PDF or the formatted HTML of the base with those of the fix. A change of the output can make a document worse and still pass. For such a change, convert the PDFs of `src/test/resources/pdf/` with both builds, compare the outputs, and give the differences in the pull request.
