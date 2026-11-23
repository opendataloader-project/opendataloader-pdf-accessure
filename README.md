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

## CLI

The CLI is the shaded jar. Each GitHub release has it, and `mvn package` builds it in `target/`.
It needs Java 11 or later.

```bash
gh release download -R opendataloader-project/opendataloader-pdf-accessure -p '*-shaded.jar'
java -jar opendataloader-pdf-accessure-*-shaded.jar [options] <PDF file or folder>...
```

It takes the options of the core CLI. Without arguments, it lists them. Two options differ:

| Option | Output |
|:--|:--|
| `--format tagged-pdf` | `<name>_tagged.pdf`, tagged by the engine of this library |
| `--formatted-html` | `<name>.html` as formatted HTML: each element at its place on the page, with the font size, weight, style and color of its text. Implies `--format html` |

```bash
java -jar opendataloader-pdf-accessure-*-shaded.jar --format tagged-pdf,markdown --formatted-html -o out document.pdf
```

A folder converts each `.pdf` file in it and in its subfolders. The output goes into the `-o`
folder, without the subfolders of the input; without `-o`, next to each input file.

| Exit code | When |
|:--|:--|
| 0 | Each file converted, or no arguments |
| 1 | A file failed: not found, not a `.pdf` file, a wrong password, or an error in the conversion |
| 2 | An option is wrong |
| 3 | The temporary folder cannot be written |

The `META-INF/LICENSE` and `META-INF/NOTICE` of the jar are those of this library.
`META-INF/THIRD_PARTY/` has the licenses and notices of core and of the other third-party
components: the `THIRD_PARTY/` folder of this repository.

## Tagging engine

`org.opendataloader.pdf.accessure.tagging.engine` is a copy of the tagging engine of core 2.5.24.
The package and the imports differ, and `AutoTaggingProcessor` also gives each of two annotations
in one place its element (#10). Core still has its own engine: its `--format tagged-pdf`
and its `AutoTagger` use it. This library and its CLI use the copy. To compare the copy with a
release of core:

```bash
verification/engine-diff.sh <opendataloader-pdf clone> v2.5.24
```

## Verify a change

```bash
verification/golden.sh target/opendataloader-pdf-accessure-*-shaded.jar core-cli.jar reference-cli.jar <corpus> <out>
```

`core-cli.jar` is the CLI of the core release in `pom.xml`. `reference-cli.jar` is opendataloader-pdf
`783485fd` with the patches of `verification/formatted-html-reference`. Expect 0 different.

## Release

Pin `opendataloader.version` to a released core, then push a `vN.N.N` tag.

## License

This project is licensed under the [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0).

For the full license text, see [LICENSE](LICENSE). For copyright and attribution notices, see [NOTICE](NOTICE).

For information on third-party libraries and components, see:
- [THIRD_PARTY_LICENSES](./THIRD_PARTY/THIRD_PARTY_LICENSES.md)
- [THIRD_PARTY_NOTICES](./THIRD_PARTY/THIRD_PARTY_NOTICES.md)
- [licenses/](./THIRD_PARTY/licenses/)
