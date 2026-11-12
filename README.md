# opendataloader-pdf-accessure

Tagged PDF and formatted HTML output for opendataloader-pdf-core. The tagging engine is in this
library: fix tagging here.

## Use

`org.opendataloader:opendataloader-pdf-accessure`, from
`https://maven.pkg.github.com/opendataloader-project/opendataloader-pdf-accessure` (repository id
`github-accessure`). The package is private: it needs a classic token with `read:packages`. In CI
that is a secret; the `GITHUB_TOKEN` of another repository cannot read it.

```java
AccessureConfig accessureConfig = new AccessureConfig();
accessureConfig.setGenerateFormattedHtml(true);
accessureConfig.setGenerateTaggedPdf(true);

try (ExtractionResult extraction = DocumentProcessor.extractContents(pdfPath, config)) {
    AccessureOutputWriter.writeOutputs(pdfPath, extraction, config, accessureConfig);
}
```

`writeOutputs` changes the core `config` during the call, so do not share one between threads. The
tagging API is `org.opendataloader.pdf.accessure.tagging`.

The CLI is the shaded jar of `mvn package`, also attached to each GitHub release: the options of
the core CLI, and `--formatted-html`. Its `META-INF/LICENSE` and `META-INF/NOTICE` are those of
this library; core and its third-party components bring theirs in `META-INF/THIRD_PARTY/`.

## Tagging engine

`org.opendataloader.pdf.accessure.tagging.engine` is a copy of the tagging engine of core 2.5.22.
Only the package and the imports differ. Core still has its own engine: its `--format tagged-pdf`
and its `AutoTagger` use it. This library and its CLI use the copy. To compare the copy with a
release of core:

```bash
verification/engine-diff.sh <opendataloader-pdf clone> v2.5.22
```

## Verify a change

```bash
verification/golden.sh target/opendataloader-pdf-accessure-*-shaded.jar core-cli.jar reference-cli.jar <corpus> <out>
```

`core-cli.jar` is the CLI of the core release in `pom.xml`. `reference-cli.jar` is opendataloader-pdf
`783485fd` with the patches of `verification/formatted-html-reference`. Expect 0 different.

## Release

Pin `opendataloader.version` to a released core, then push a `vN.N.N` tag.
