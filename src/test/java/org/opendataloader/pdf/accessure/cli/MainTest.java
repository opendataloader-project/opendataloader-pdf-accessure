/*
 * Copyright 2025-2026 Hancom Inc.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.opendataloader.pdf.accessure.cli;

import org.apache.commons.cli.CommandLine;
import org.apache.commons.cli.DefaultParser;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.opendataloader.pdf.accessure.TestPdfs;
import org.opendataloader.pdf.accessure.api.AccessureConfig;
import org.opendataloader.pdf.api.Config;
import org.opendataloader.pdf.api.cli.CLIOptions;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class MainTest {

    @TempDir
    Path tempDir;

    private final ByteArrayOutputStream out = new ByteArrayOutputStream();
    private PrintStream stdout;

    @BeforeEach
    void captureStdout() {
        stdout = System.out;
        System.setOut(new PrintStream(out, true, StandardCharsets.UTF_8));
    }

    @AfterEach
    void restoreStdout() {
        System.setOut(stdout);
    }

    @Test
    void formattedHtmlAndTaggedPdfAreReadByAccessureAndCoreGetsTheOtherFormats() throws Exception {
        CommandLine commandLine = new DefaultParser().parse(AccessureOptions.defineOptions(),
            new String[] {"-f", "json,tagged-pdf", "--formatted-html", "in.pdf"});

        Config config = AccessureOptions.createCoreConfigFromCommandLine(commandLine);
        AccessureConfig accessureConfig = AccessureOptions.createConfigFromCommandLine(commandLine);

        assertThat(accessureConfig.isGenerateFormattedHtml()).isTrue();
        assertThat(accessureConfig.isGenerateTaggedPdf()).isTrue();
        assertThat(config.isGenerateJSON()).isTrue();
        assertThat(config.isGenerateHtml()).isFalse();
    }

    @Test
    void theOptionsOfCoreAreAppliedToAConfigOfTheCaller() throws Exception {
        CommandLine both = new DefaultParser().parse(AccessureOptions.defineOptions(),
            new String[] {"-f", "markdown,tagged-pdf", "--keep-line-breaks", "in.pdf"});
        Config config = new Config();
        config.setOutputFolder("chosen-by-the-caller");

        AccessureOptions.applyCoreOptionsTo(config, both);

        assertThat(config.isGenerateMarkdown()).isTrue();
        assertThat(config.isGenerateJSON()).isFalse();
        assertThat(config.isKeepLineBreaks()).isTrue();
        assertThat(config.getOutputFolder()).isEqualTo("chosen-by-the-caller");
        assertThat(AccessureOptions.createConfigFromCommandLine(both).isGenerateTaggedPdf()).isTrue();

        CommandLine taggedAlone = new DefaultParser().parse(AccessureOptions.defineOptions(),
            new String[] {"-f", "tagged-pdf", "in.pdf"});
        Config alone = new Config();
        AccessureOptions.applyCoreOptionsTo(alone, taggedAlone);
        assertThat(alone.isGenerateJSON()).as("core writes none of its outputs").isFalse();
    }

    @Test
    void coreGetsTheCommandLineWithoutTaggedPdf() throws Exception {
        CommandLine commandLine = new DefaultParser().parse(AccessureOptions.defineOptions(),
            new String[] {"-f", "Tagged-PDF , markdown", "--quiet", "in.pdf", "out.pdf"});

        CommandLine core = AccessureOptions.coreCommandLine(commandLine);

        assertThat(core.getOptionValues(CLIOptions.FORMAT_LONG_OPTION)).containsExactly(" markdown");
        assertThat(core.hasOption(CLIOptions.QUIET_OPTION)).isTrue();
        assertThat(core.getArgList()).containsExactly("in.pdf", "out.pdf");
    }

    @Test
    void taggedPdfAloneWritesOnlyTheTaggedPdf() throws IOException {
        int exitCode = Main.run(new String[] {"-o", tempDir.toString(), "-f", "tagged-pdf", "--quiet", TestPdfs.LOREM});

        assertThat(exitCode).isZero();
        assertThat(files()).containsExactly("lorem_tagged.pdf");
    }

    @Test
    void aTaggedPdfIsNotWrittenToStdout() {
        assertThat(Main.run(new String[] {"-f", "tagged-pdf", "--to-stdout", TestPdfs.LOREM})).isEqualTo(2);
        assertThat(Main.run(new String[] {"-f", "text,tagged-pdf", "--to-stdout", TestPdfs.LOREM})).isEqualTo(2);
        assertThat(out.toString(StandardCharsets.UTF_8))
            .contains("Option --to-stdout supports exactly one format: --format text or --format markdown.");
    }

    @Test
    void aFileGetsTheOutputsOfBoth() throws IOException {
        int exitCode = Main.run(new String[] {"-o", tempDir.toString(), "-f", "markdown,tagged-pdf", "--formatted-html",
            "--quiet", TestPdfs.LOREM});

        assertThat(exitCode).isZero();
        assertThat(files()).containsExactly("lorem.html", "lorem.md", "lorem_tagged.pdf");
        assertThat(Files.readString(tempDir.resolve("lorem.html"))).contains("<style>");
    }

    @Test
    void aFolderIsProcessedAndCounted() throws IOException {
        Path folder = Files.createDirectories(tempDir.resolve("in"));
        Files.copy(Path.of(TestPdfs.LOREM), folder.resolve("lorem.pdf"));
        Files.writeString(folder.resolve("notes.txt"), "not a PDF");
        Path output = tempDir.resolve("out");

        int exitCode = Main.run(new String[] {"-o", output.toString(), "--quiet", folder.toString()});

        assertThat(exitCode).isZero();
        assertThat(out.toString(StandardCharsets.UTF_8)).contains("Processed 1 PDF file in '" + folder + "'.");
        assertThat(Files.exists(output.resolve("lorem.json"))).isTrue();
    }

    @Test
    void withoutAnOutputFolderTheOutputsOfAFolderGoNextToEachFile() throws IOException {
        Path folder = tempDir.resolve("in");
        copy(TestPdfs.LOREM, folder.resolve("doc.pdf"));
        copy(TestPdfs.HELVETICA_HEADING, folder.resolve("sub/doc.pdf"));

        int exitCode = Main.run(new String[] {"-f", "text,tagged-pdf", "--formatted-html", "--quiet",
            folder.toString()});

        assertThat(exitCode).isZero();
        assertThat(filesUnder(folder)).containsExactly("doc.html", "doc.pdf", "doc.txt", "doc_tagged.pdf",
            "sub/doc.html", "sub/doc.pdf", "sub/doc.txt", "sub/doc_tagged.pdf");
        assertThat(Files.readString(folder.resolve("doc.txt"))).contains("Lorem ipsum");
        assertThat(Files.readString(folder.resolve("sub/doc.txt"))).doesNotContain("Lorem ipsum");
    }

    @Test
    void withoutAnOutputFolderTheOutputsOfSeveralFilesGoNextToEachFile() throws IOException {
        Path first = copy(TestPdfs.LOREM, tempDir.resolve("a/doc.pdf"));
        Path second = copy(TestPdfs.HELVETICA_HEADING, tempDir.resolve("b/doc.pdf"));

        int exitCode = Main.run(new String[] {"-f", "tagged-pdf", "--quiet", first.toString(), second.toString()});

        assertThat(exitCode).isZero();
        assertThat(filesUnder(tempDir)).containsExactly("a/doc.pdf", "a/doc_tagged.pdf", "b/doc.pdf",
            "b/doc_tagged.pdf");
    }

    @Test
    void twoFilesOfOneNameInOneOutputFolderStopTheRunBeforeAnyOutput() throws IOException {
        Path folder = tempDir.resolve("in");
        Path first = copy(TestPdfs.LOREM, folder.resolve("a/doc.pdf"));
        Path second = copy(TestPdfs.HELVETICA_HEADING, folder.resolve("b/doc.pdf"));
        copy(TestPdfs.LOREM, folder.resolve("other.pdf"));
        Path output = tempDir.resolve("out");

        int exitCode = Main.run(new String[] {"-o", output.toString(), "-f", "tagged-pdf", "--quiet",
            folder.toString()});

        assertThat(exitCode).isEqualTo(2);
        assertThat(out.toString(StandardCharsets.UTF_8)).contains("Error: Output filename collision for")
            .contains("'" + first + "'").contains("'" + second + "'").doesNotContain("Processed");
        assertThat(output).doesNotExist();
    }

    /** One file on the default volumes of Windows or macOS: case, sharp s, and composed or decomposed letters. */
    @ParameterizedTest
    @CsvSource({"report.pdf, REPORT.PDF", "stra\u00DFe.pdf, STRASSE.pdf", "\u1E9E.pdf, ss.pdf",
        "\uAC00.pdf, \u1100\u1161.pdf"})
    void namesThatAVolumeMayHoldAsOneFileAreOneName(String firstName, String secondName) throws IOException {
        Path first = copy(TestPdfs.LOREM, tempDir.resolve("a").resolve(firstName));
        Path second = copy(TestPdfs.HELVETICA_HEADING, tempDir.resolve("b").resolve(secondName));
        Path output = tempDir.resolve("out");

        int exitCode = Main.run(new String[] {"-o", output.toString(), "-f", "tagged-pdf", "--quiet",
            first.toString(), second.toString()});

        assertThat(exitCode).isEqualTo(2);
        assertThat(output).doesNotExist();
    }

    @Test
    void oneFileGivenTwiceIsConverted() throws IOException {
        Path folder = tempDir.resolve("in");
        Path file = copy(TestPdfs.LOREM, folder.resolve("doc.pdf"));
        Path output = tempDir.resolve("out");

        int exitCode = Main.run(new String[] {"-o", output.toString(), "-f", "tagged-pdf", "--quiet",
            folder.toString(), file.toString()});

        assertThat(exitCode).isZero();
        assertThat(filesUnder(output)).containsExactly("doc_tagged.pdf");
    }

    @Test
    void aFileThatIsNotAPdfTakesNoOutputName() throws IOException {
        Path folder = tempDir.resolve("in");
        copy(TestPdfs.LOREM, folder.resolve("doc.pdf"));
        Files.writeString(Files.createDirectories(folder.resolve("sub")).resolve("doc.pdf"), "not a PDF");
        Path output = tempDir.resolve("out");

        int exitCode = Main.run(new String[] {"-o", output.toString(), "-f", "tagged-pdf", "--quiet",
            folder.toString()});

        assertThat(exitCode).isZero();
        assertThat(filesUnder(output)).containsExactly("doc_tagged.pdf");
    }

    @Test
    void stdoutTakesFilesOfOneName() throws IOException {
        Path first = copy(TestPdfs.LOREM, tempDir.resolve("a/doc.pdf"));
        Path second = copy(TestPdfs.HELVETICA_HEADING, tempDir.resolve("b/doc.pdf"));

        int exitCode = Main.run(new String[] {"-o", tempDir.toString(), "-f", "text", "--to-stdout", "--quiet",
            first.toString(), second.toString()});

        assertThat(exitCode).isZero();
        assertThat(out.toString(StandardCharsets.UTF_8)).contains("Lorem ipsum");
        assertThat(filesUnder(tempDir)).containsExactly("a/doc.pdf", "b/doc.pdf");
    }

    @Test
    void theExitCodesAreThoseOfTheCoreCli() throws IOException {
        Path text = Files.writeString(tempDir.resolve("notes.txt"), "not a PDF");

        assertThat(Main.run(new String[] {"--no-such-option", TestPdfs.LOREM})).isEqualTo(2);
        assertThat(Main.run(new String[] {"-f", "nothing", TestPdfs.LOREM})).isEqualTo(2);
        assertThat(Main.run(new String[] {"--quiet", tempDir.resolve("missing.pdf").toString()})).isEqualTo(1);
        assertThat(Main.run(new String[] {"--quiet", text.toString()})).isEqualTo(1);
        assertThat(Main.run(new String[] {"-o", tempDir.toString(), "--quiet", TestPdfs.PASSWORD_PROTECTED}))
            .isEqualTo(1);
        assertThat(out.toString(StandardCharsets.UTF_8))
            .contains("Error: 'notes.txt' is not a PDF file.")
            .contains("Error: 'password-protected.pdf' is password-protected. Use --password option.");
    }

    @Test
    void withoutAnInputTheHelpListsTheOptionOfAccessure() {
        assertThat(Main.run(new String[0])).isZero();

        assertThat(out.toString(StandardCharsets.UTF_8)).contains("--formatted-html").contains("--format")
            .contains("tagged-pdf");
    }

    @Test
    void theHelpSaysThatAnEncryptedPdfCannotBeTagged() {
        assertThat(Main.run(new String[0])).isZero();

        assertThat(out.toString(StandardCharsets.UTF_8).replaceAll("\\s+", " "))
            .as("the help names the limit of tagged-pdf")
            .contains("An encrypted PDF cannot be tagged, even with its password.");
    }

    /** Without a user password, the PDF opens without a password, but it is encrypted to restrict permissions. */
    @ParameterizedTest
    @ValueSource(strings = {"1234", ""})
    void anEncryptedPdfIsNotTaggedButItsOtherFormatsAreWritten(String userPassword) throws IOException {
        Path input = encrypted(TestPdfs.LOREM, tempDir.resolve("in/doc.pdf"), userPassword);
        Path output = tempDir.resolve("out");

        int exitCode = Main.run(new String[] {"-o", output.toString(), "-f", "tagged-pdf,json", "-p", userPassword,
            "--quiet", input.toString()});

        assertThat(exitCode).isEqualTo(1);
        assertThat(out.toString(StandardCharsets.UTF_8)).contains("Error: 'doc.pdf' is encrypted; "
            + "tagged-pdf conversion is not supported for encrypted documents.");
        assertThat(filesUnder(output)).containsExactly("doc.json");
    }

    private List<String> files() throws IOException {
        try (Stream<Path> list = Files.list(tempDir)) {
            return list.map(path -> path.getFileName().toString()).sorted().collect(Collectors.toList());
        }
    }

    private static Path copy(String pdf, Path target) throws IOException {
        Files.createDirectories(target.getParent());
        return Files.copy(Path.of(pdf), target);
    }

    private static Path encrypted(String pdf, Path target, String userPassword) throws IOException {
        Files.createDirectories(target.getParent());
        AccessPermission permissions = new AccessPermission();
        permissions.setCanModify(false);
        try (PDDocument document = Loader.loadPDF(Path.of(pdf).toFile())) {
            document.protect(new StandardProtectionPolicy("owner", userPassword, permissions));
            document.save(target.toFile());
        }
        return target;
    }

    /** The files in {@code folder} and in its subfolders, relative to it, with {@code /} between the names. */
    private static List<String> filesUnder(Path folder) throws IOException {
        try (Stream<Path> walk = Files.walk(folder)) {
            return walk.filter(Files::isRegularFile)
                .map(path -> folder.relativize(path).toString().replace('\\', '/'))
                .sorted().collect(Collectors.toList());
        }
    }
}
