# opendataloader-pdf-accessure

Tagged PDF and formatted HTML output for
[opendataloader-pdf](https://github.com/opendataloader-project/opendataloader-pdf). It adds two
outputs to the outputs of `opendataloader-pdf-core`, from one extraction:

| Output | File | What it is |
|---|---|---|
| Tagged PDF | `<name>_tagged.pdf` | The PDF with a structure tree and marked content |
| Formatted HTML | `<name>.html` | HTML that keeps the layout of the PDF: each element at its position, with the font size, weight, style and color of its text |

It ships in two forms, from one build:

| Form | Where | For |
|---|---|---|
| Thin jar + pom | GitHub Packages Maven | use as a library |
| Shaded jar | GitHub release | running the CLI |

| You want to | Read |
|---|---|
| Run the CLI | [CLI](#cli) |
| Depend on it from your project | [Use as a library](#use-as-a-library) |
| Change it | [Develop](#develop) |
| Cut a release | [Release](#release) |

## How it relates to core

- **Tagged PDF uses the tagging engine of core.** `org.opendataloader.pdf.accessure.tagging` has
  the API that a caller uses (`AutoTagger`, `TaggingResult`, and the structure tree helpers of
  `AutoTaggingProcessor`), with the names of core's. Each method calls core. When core removes
  its tagged PDF output, the engine moves behind this API, and a caller that uses it does not
  change.
- **Formatted HTML is in this library.** `FormattedHtmlGenerator` overrides the extension points
  that `HtmlGenerator` of core has since 2.5.18. Its elements, and their order, are those of the
  HTML of core.
- One version of core is on the classpath: the one in `pom.xml` (`opendataloader.version`).

## CLI

```bash
java -jar opendataloader-pdf-accessure-<version>-shaded.jar [options] <INPUT FILE OR FOLDER>...
```

It takes every option of the opendataloader-pdf CLI and one more:

| Option | Does |
|---|---|
| `--format tagged-pdf` | Writes `<name>_tagged.pdf`. A value of `--format`, with the others (`json,markdown,html,text,pdf`). An encrypted PDF cannot be tagged. |
| `--formatted-html` | Writes the HTML output as formatted HTML. Implies `--format html`. |

Examples:

```bash
# Formatted HTML and JSON
java -jar accessure.jar -o out -f json --formatted-html input.pdf

# Tagged PDF and Markdown, for every PDF in a folder
java -jar accessure.jar -o out -f markdown,tagged-pdf pdfs/
```

Files, folders, messages and exit codes are those of the opendataloader-pdf CLI: 0 when every
file succeeded, 1 when a file failed, 2 for an invalid command line, 3 when the temporary
directory cannot be written. `--export-options` is not supported.

## Use as a library

### The coordinate

```xml
<repositories>
  <!-- Declare central first if your pom does not already: Maven appends the implicit central
       last, so a lone private repository is asked for every artifact before Central. -->
  <repository>
    <id>central</id>
    <url>https://repo.maven.apache.org/maven2</url>
  </repository>
  <repository>
    <id>github-accessure</id>
    <url>https://maven.pkg.github.com/opendataloader-project/opendataloader-pdf-accessure</url>
    <!-- Only to consume -SNAPSHOT versions. -->
    <snapshots><enabled>true</enabled></snapshots>
  </repository>
</repositories>

<dependency>
  <groupId>org.opendataloader</groupId>
  <artifactId>opendataloader-pdf-accessure</artifactId>
  <version>0.1.0</version>
</dependency>
```

Core and veraPDF come with it. veraPDF is not on Maven Central; the published pom keeps the
`artifactory.openpreservation.org` repository, and Maven reads it from there.

### Credentials

The package is private, so resolving it needs a token, locally and in CI. The registry
accepts a **classic** personal access token with `read:packages`, or the token that
`gh auth token` prints; it rejects fine-grained tokens. In `~/.m2/settings.xml`:

```xml
<settings>
  <servers>
    <server>
      <id>github-accessure</id>     <!-- the id of the repository in your pom -->
      <username>x</username>        <!-- ignored by GitHub; Maven requires it -->
      <password>${env.GH_PACKAGES_TOKEN}</password>
    </server>
  </servers>
</settings>
```

```bash
gh auth refresh -s read:packages
export GH_PACKAGES_TOKEN="$(gh auth token)"
```

**In CI, the `GITHUB_TOKEN` of another repository cannot read this package**, whatever its
`permissions`: the Maven registry has no grants per package. A workflow needs a secret that
holds one of the tokens above, preferably of a machine account. odl-pdfua documents the same
setup and its traps in its README ("Credentials, in CI").

### Calls

One extraction, then the outputs of core and of this library:

```java
Config config = new Config();                 // the options and outputs of core
config.setOutputFolder("out");
config.setGenerateJSON(true);

AccessureConfig accessureConfig = new AccessureConfig();
accessureConfig.setGenerateTaggedPdf(true);
accessureConfig.setGenerateFormattedHtml(true);

try (ExtractionResult extraction = DocumentProcessor.extractContents("input.pdf", config)) {
    AccessureOutputWriter.writeOutputs("input.pdf", extraction, config, accessureConfig);
}
```

A tagged document in memory, to change it before saving:

```java
try (ExtractionResult extraction = DocumentProcessor.extractContents("input.pdf", config);
     TaggingResult tagged = AutoTagger.tag(extraction, null)) {   // accessure.tagging
    PDDocument document = tagged.getDocument();
    // ...
    tagged.saveTo("out/input_tagged.pdf");
}
```

To take the options from a command line of your own, add them with
`CLIOptions.addAllTo(options)` and `AccessureOptions.addAllTo(options)`, then call
`CLIOptions.applyAllTo(config, commandLine)` and `AccessureOptions.applyAllTo(config, commandLine)`.

## Formatted HTML

- The `<head>` has a style element: every block element is positioned absolutely, without
  margins, with one line height; lists have no bullets; tables collapse their borders.
- An element is placed relative to the element that holds it (a list, a list item, a table) or
  to the stacked pages: an element on page n is below the height of pages 1 to n-1. With
  `--pages`, only the selected pages are stacked.
- A text element has its width, font size and line height; each chunk of its text has its font
  family, style, size, color and weight when they differ from the defaults, and each line ends
  with `<br>`. Vertical text is rotated.
- `--html-page-separator` is placed at the top of each page, centered.

It is the formatted HTML of the `formatted-html` branch of opendataloader-pdf (commits
`bf3c220b` and `7ae8bc2b`, kept in [docs/formatted-html-branch](docs/formatted-html-branch)), on
the hooks of core. Two differences, both on purpose:

| | Branch | Here |
|---|---|---|
| An image without a description | `<img src="x" >` (no `alt`), also in the HTML of core | `<img src="x" alt="">`: an empty `alt` marks an image without a description |
| A table of contents item followed by an inner table of contents | `ClassCastException`; the HTML ends there | The item is written; the inner table adds no offset |

## Develop

```bash
mvn clean verify          # both jars and the tests
```

The tests use PDFs from the samples of opendataloader-pdf (`src/test/resources/pdf`).

### Golden verification

[verification/golden.sh](verification/golden.sh) runs three jars over a corpus with several
option sets and compares the outputs, byte for byte and then without the parts that change from
run to run ([verification/compare.py](verification/compare.py)):

| Comparison | Expected |
|---|---|
| A: formatted HTML of this jar against the formatted-html reference | the same, apart from the `alt` of an image without a description |
| B: every other output (`--format json,markdown,html,text,pdf,tagged-pdf`, HTML options, `--use-struct-tree`, `--pages`, `--markdown-with-html`) against the core release in `pom.xml` | the same |
| C: with `--formatted-html` and every other format, the files that are not HTML against core | the same |

Core writes the layers of an annotated PDF (`--format pdf`) in no fixed order, which moves their
object numbers from run to run. `compare.py` compares an annotated PDF as its objects, with each
layer named by its `/Name`, so that two runs of one jar compare equal.

```bash
verification/golden.sh target/opendataloader-pdf-accessure-*-shaded.jar \
  core-cli.jar reference-cli.jar <corpus> <out>
```

- `core-cli.jar`: the CLI jar of the opendataloader-pdf release (its GitHub release zip).
- `reference-cli.jar`: the formatted-html branch on core. Build it from
  [verification/formatted-html-reference](verification/formatted-html-reference): apply the
  three patches to opendataloader-pdf `783485fd` (the main commit before the HTML hooks; the
  extraction is that of 2.5.18) and run `mvn package -DskipTests` in `java/`. The patches are
  the two branch commits, with their conflicts resolved for that commit, and an overload that
  lets the tests of the branch run (its 76 `HtmlGeneratorTest` cases pass).
- `<corpus>`: a folder of corpus folders (`samples/`, `bench/`, `fixtures/`), each of PDFs.

## Release

1. Pin `opendataloader.version` in `pom.xml` to a released core (the release fails on a
   `-SNAPSHOT`).
2. Tag `vN.N.N` on `main` and push the tag.

[release.yml](.github/workflows/release.yml) builds and tests that version, publishes the thin
jar to GitHub Packages, makes a GitHub release with the shaded jar, and moves `main` to the next
`-SNAPSHOT`. [snapshot.yml](.github/workflows/snapshot.yml) publishes the `-SNAPSHOT` of every
push to `main`.
