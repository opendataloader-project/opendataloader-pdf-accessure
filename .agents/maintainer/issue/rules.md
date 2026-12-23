# Rules for issue work in opendataloader-pdf-accessure

These rules are for an agent that fixes one issue of this repository and opens a pull request. The harness decides when the work is done: see `harness.md` in this folder. `CONTRIBUTING.md` has the rules for all contributors. This file adds what an agent needs.

## Tools

- Java 17 or later (the code targets Java 11), Maven, `gh`.
- Network hosts: github.com, api.github.com, *.githubusercontent.com, repo.maven.apache.org, artifactory.openpreservation.org (veraPDF). central.sonatype.com only if `pom.xml` uses a `-SNAPSHOT` of core.

## Downloads

- Maven: dependencies and plugins that are not in the local cache.
- `gh release download`: the released CLI jar.

## Base branch, remote, branch name

- The base branch is `main`.
- Branch name: `<type>/<slug>`. `<type>` is the Conventional Commit type. `<slug>` is two to five lowercase words with hyphens. If there is an issue number, put it before the slug: `fix/12-encrypted-input`.

## Commands for each build

| Name | Command |
|:--|:--|
| release | `gh release download v<version> -R opendataloader-project/opendataloader-pdf-accessure -p '*-shaded.jar' -D "$WORK/release"`, then `java -jar "$WORK/release/opendataloader-pdf-accessure-<version>-shaded.jar"` |
| base, fix | `mvn -B -q -DskipTests package` in the tree, then `java -jar target/opendataloader-pdf-accessure-*-shaded.jar` |

- The latest release: `gh release view -R opendataloader-project/opendataloader-pdf-accessure --json tagName`.
- The CLI has no `--version` option. Without arguments, it prints the help.

## Reproduce

- CLI: run the options of the issue with the released jar and with the base jar. Give each run its own `-o` folder.
- Java library: write the failing test first. The test is the reproduction.
- The extraction (layout, reading order, tables) is in opendataloader-pdf-core. If the cause is there, the fix belongs there.

## Tests

- A test goes in the package of the code that it tests, under `src/test/java/`. The CLI tests are in `cli/MainTest.java`: they call `Main.run` and read stdout.
- The sample PDFs are in `src/test/resources/pdf/`. `TestPdfs` names them.
- A test writes its files to a `@TempDir`.

## Files to update with a change

| Change | Update |
|:--|:--|
| Option, output, or exit code | `README.md`, and the help text in `AccessureOptions` |
| Runtime dependency | `THIRD_PARTY/` |

- Do not change `<revision>` in `pom.xml`: the release does it.
- Do not remove a released option, option value, or public API.

## Clean-code checklist

- Each new Java file has the license header of the other files in `src/`.
- New code follows the code around it.

## Commit and pull request

- Conventional Commits, `git commit -s`. One problem in each pull request, usually one commit.
- Keep the headings of `.github/PULL_REQUEST_TEMPLATE.md`. Remove each checklist line that does not apply.
- The repository merges by squash or by rebase.
- CI runs for `src/`, `pom.xml`, `scripts/`, and `.github/workflows/`. Another change starts no build.
- A push to `main` that changes `src/` or `pom.xml` publishes a snapshot to Maven Central.

## Reproduction samples

Use the first form that shows the symptom:

1. A PDF of `src/test/resources/pdf/`.
2. A PDF that the test makes with PDFBox. PDFBox comes with core.
3. A small generated PDF in `src/test/resources/pdf/`.

Use generated content and the standard 14 fonts. Do not commit the document of the reporter.

## Troubleshooting

| Symptom | Fix |
|:--|:--|
| Exit code 3, the temporary folder cannot be written | `export JAVA_TOOL_OPTIONS="${JAVA_TOOL_OPTIONS:+$JAVA_TOOL_OPTIONS }-Djava.io.tmpdir=$TMPDIR -Djava.awt.headless=true"`. Keep the options that the environment already sets |
| The hybrid tests fail with "Hybrid server is not available at http://localhost:<port>" | Add `-Djava.net.preferIPv4Stack=true` to `JAVA_TOOL_OPTIONS`. If they still fail, the environment blocks local ports |
