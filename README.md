# opendataloader-pdf-accessure

Tagged PDF and formatted HTML output for opendataloader-pdf-core. Tagged PDF calls the tagging
engine of core: fix tagging there.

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

The CLI is the shaded jar of `mvn package`: the options of the core CLI, and `--formatted-html`.

## Verify a change

```bash
verification/golden.sh target/opendataloader-pdf-accessure-*-shaded.jar core-cli.jar reference-cli.jar <corpus> <out>
```

`core-cli.jar` is the CLI of the core release in `pom.xml`. `reference-cli.jar` is opendataloader-pdf
`783485fd` with the patches of `verification/formatted-html-reference`. Expect 0 different.

## Release

Pin `opendataloader.version` to a released core, then push a `vN.N.N` tag.
