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
package org.opendataloader.pdf.accessure.api;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.opendataloader.pdf.accessure.TestPdfs;
import org.opendataloader.pdf.accessure.tagging.AutoTagger;
import org.opendataloader.pdf.accessure.tagging.TaggingResult;
import org.opendataloader.pdf.api.Config;
import org.opendataloader.pdf.api.OutputWriter;
import org.opendataloader.pdf.processors.DocumentProcessor;
import org.opendataloader.pdf.processors.ExtractionResult;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class AccessureOutputWriterTest {

    @TempDir
    Path tempDir;

    @Test
    void withoutTheOutputsOfAccessureTheOutputsAreThoseOfCore() throws IOException {
        Consumer<Config> formats = config -> {
            config.setGenerateJSON(true);
            config.setGenerateMarkdown(true);
            config.setGenerateHtml(true);
            config.setGenerateText(true);
        };
        Path core = writeWithCore(TestPdfs.PAPER, formats);
        Path accessure = write(TestPdfs.PAPER, formats, new AccessureConfig());

        assertThat(files(accessure)).isEqualTo(files(core)).hasSizeGreaterThan(4);
        for (Path file : files(core)) {
            assertThat(Files.readAllBytes(accessure.resolve(file))).as("%s", file).isEqualTo(Files.readAllBytes(core.resolve(file)));
        }
    }

    @Test
    void taggedPdfIsTheTaggedPdfOfTheTagger() throws IOException {
        Path byTagger = tempDir.resolve("tagger.pdf");
        try (TaggingResult result = AutoTagger.tag(TestPdfs.PAPER, TestPdfs.noOutputs(tempDir), null)) {
            result.saveTo(byTagger.toString());
        }
        AccessureConfig tagged = new AccessureConfig();
        tagged.setGenerateTaggedPdf(true);
        Path accessure = write(TestPdfs.PAPER, config -> { }, tagged);

        String name = TestPdfs.baseName(TestPdfs.PAPER) + "_tagged.pdf";
        assertThat(files(accessure)).containsExactly(Path.of(name));
        assertThat(Files.readAllBytes(accessure.resolve(name))).isEqualTo(Files.readAllBytes(byTagger));
    }

    @Test
    void formattedHtmlTakesThePlaceOfHtmlAndKeepsTheOtherOutputs() throws IOException {
        Consumer<Config> formats = config -> {
            config.setGenerateJSON(true);
            config.setGenerateMarkdown(true);
        };
        Path core = writeWithCore(TestPdfs.PAPER, formats);
        AccessureConfig formatted = new AccessureConfig();
        formatted.setGenerateFormattedHtml(true);
        Path accessure = write(TestPdfs.PAPER, formats, formatted);

        String html = TestPdfs.baseName(TestPdfs.PAPER) + ".html";
        assertThat(Files.readString(accessure.resolve(html))).contains("<style>").contains(" style=\"top: ");
        for (Path file : files(core)) {
            assertThat(Files.readAllBytes(accessure.resolve(file))).as("%s", file).isEqualTo(Files.readAllBytes(core.resolve(file)));
        }
        assertThat(files(accessure)).contains(Path.of(html));
    }

    @Test
    void formattedHtmlHasTheImagesOfHtml() throws IOException {
        AccessureConfig formatted = new AccessureConfig();
        formatted.setGenerateFormattedHtml(true);
        Path accessure = write(TestPdfs.PAPER, config -> { }, formatted);

        String html = Files.readString(accessure.resolve(TestPdfs.baseName(TestPdfs.PAPER) + ".html"));
        List<Path> images = files(accessure).stream().filter(file -> file.toString().endsWith(".png"))
            .collect(Collectors.toList());
        assertThat(images).isNotEmpty();
        for (Path image : images) {
            assertThat(html).contains("<img src=\"" + image.toString().replace('\\', '/') + "\" alt=\"\" style=\"top: ");
        }
    }

    @Test
    void theConfigIsSetBack() throws IOException {
        Config config = TestPdfs.noOutputs(tempDir);
        AccessureConfig both = new AccessureConfig();
        both.setGenerateTaggedPdf(true);
        both.setGenerateFormattedHtml(true);

        try (ExtractionResult extraction = DocumentProcessor.extractContents(TestPdfs.LOREM, config)) {
            AccessureOutputWriter.writeOutputs(TestPdfs.LOREM, extraction, config, both);
        }

        assertThat(config.isGenerateHtml()).isFalse();
        assertThat(files(tempDir)).contains(Path.of("lorem.html"), Path.of("lorem_tagged.pdf"));
    }

    @Test
    void formattedHtmlIsNotWrittenToStdout() throws IOException {
        Config config = TestPdfs.noOutputs(tempDir);
        config.setGenerateMarkdown(true);
        config.setOutputStdout(true);
        AccessureConfig formatted = new AccessureConfig();
        formatted.setGenerateFormattedHtml(true);

        try (ExtractionResult extraction = DocumentProcessor.extractContents(TestPdfs.LOREM, config)) {
            AccessureOutputWriter.writeOutputs(TestPdfs.LOREM, extraction, config, formatted);
        }

        assertThat(files(tempDir)).isEmpty();
    }

    private Path write(String pdf, Consumer<Config> formats, AccessureConfig accessureConfig) throws IOException {
        Path folder = Files.createDirectories(tempDir.resolve("accessure"));
        Config config = TestPdfs.noOutputs(folder);
        formats.accept(config);
        try (ExtractionResult extraction = DocumentProcessor.extractContents(pdf, config)) {
            AccessureOutputWriter.writeOutputs(pdf, extraction, config, accessureConfig);
        }
        return folder;
    }

    private Path writeWithCore(String pdf, Consumer<Config> formats) throws IOException {
        Path folder = Files.createDirectories(tempDir.resolve("core"));
        Config config = TestPdfs.noOutputs(folder);
        formats.accept(config);
        try (ExtractionResult extraction = DocumentProcessor.extractContents(pdf, config)) {
            OutputWriter.writeOutputs(pdf, extraction, config);
        }
        return folder;
    }

    /** The files under the folder, relative to it, in order. */
    private static List<Path> files(Path folder) throws IOException {
        try (Stream<Path> walk = Files.walk(folder)) {
            return walk.filter(Files::isRegularFile).map(folder::relativize).sorted().collect(Collectors.toList());
        }
    }
}
