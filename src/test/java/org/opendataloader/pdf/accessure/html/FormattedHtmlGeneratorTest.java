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
package org.opendataloader.pdf.accessure.html;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.opendataloader.pdf.accessure.TestPdfs;
import org.opendataloader.pdf.api.Config;
import org.opendataloader.pdf.api.OutputWriter;
import org.opendataloader.pdf.processors.DocumentProcessor;
import org.opendataloader.pdf.processors.ExtractionResult;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

class FormattedHtmlGeneratorTest {

    private static final Pattern TAG = Pattern.compile("<(/?)([a-z][a-z0-9]*)([^>]*)>");
    private static final Pattern CELL = Pattern.compile("<t[dh]([^>]*)>");
    /** The tags that formatted HTML adds: the CSS, the style of a chunk, the end of a line. */
    private static final List<String> FORMATTING_TAGS = List.of("style", "span", "br");
    private static final List<String> POSITIONED = List.of("p", "h1", "h2", "h3", "h4", "ul", "table", "img",
        "figcaption");

    @TempDir
    static Path tempDir;

    private static String paper;

    @BeforeAll
    static void formatThePaper() throws IOException {
        paper = formattedHtml("paper", TestPdfs.PAPER, config -> { }, () -> { });
    }

    @Test
    void theElementsAreThoseOfTheHtmlOfCore() throws IOException {
        String core = coreHtml(TestPdfs.PAPER);

        assertThat(elements(paper)).isEqualTo(elements(core));
        assertThat(elements(core)).contains("<table>", "<ul>", "<li>", "<img>", "<h2>", "<p>");
    }

    @Test
    void eachBlockElementHasItsPosition() {
        int positioned = 0;
        int listItemTexts = 0;
        String previous = "";
        Matcher tag = TAG.matcher(body(paper));
        while (tag.find()) {
            String name = tag.group(1) + tag.group(2);
            String attributes = tag.group(3);
            if (name.equals("p") && previous.equals("li")) {
                // The list item has the offset; its text has only its size.
                assertThat(attributes).as("<p%s>", attributes).startsWith(" style=\"width: ").doesNotContain("top: ");
                listItemTexts++;
            } else if (POSITIONED.contains(name)) {
                assertThat(attributes).as("<%s%s>", name, attributes).contains(" style=\"top: ").contains("left: ");
                positioned++;
            }
            if (!FORMATTING_TAGS.contains(tag.group(2))) {
                previous = name;
            }
        }
        assertThat(positioned).isGreaterThan(100);
        assertThat(listItemTexts).isPositive();
    }

    @Test
    void eachCellHasItsSize() {
        int cells = 0;
        Matcher cell = CELL.matcher(paper);
        while (cell.find()) {
            assertThat(cell.group(1)).contains(" style=\"width: ").contains("height: ");
            cells++;
        }
        assertThat(cells).isPositive();
    }

    @Test
    void theLinesOfATextAreApartByABreak() {
        assertThat(body(paper)).contains("<br>");
    }

    @Test
    void theHeadHasTheCss() throws IOException {
        String formatted = formattedHtml("lorem", TestPdfs.LOREM, config -> { }, () -> { });

        String head = formatted.substring(0, formatted.indexOf("</head>"));
        assertThat(head).contains("</title>\n<style>\n\tul, p, h1, h2, h3, h4, h5, h6, table, figcaption, img, li, figure {\n"
            + "\t\tposition: absolute; \n");
        assertThat(head).endsWith("\tspan {\n\t\tfont-weight: 400; \n\t}\n</style>\n");
    }

    @Test
    void eachPageIsBelowThePagesBeforeIt() throws IOException {
        List<Double> heights = new ArrayList<>();
        String formatted = formattedHtml("separators", TestPdfs.PAPER,
            config -> config.setHtmlPageSeparator("-- %page-number% --"),
            () -> {
                for (int page = 0; page < 3; page++) {
                    heights.add(DocumentProcessor.getPageBoundingBox(page).getHeight());
                }
            });

        double top = 0;
        for (int page = 0; page < 3; page++) {
            top += heights.get(page);
            assertThat(formatted).contains("<p style=\"top: " + pixels(top) + "px; ");
            assertThat(formatted).contains("text-align: center;\">-- " + (page + 1) + " --</p>\n");
        }
    }

    @Test
    void aSelectedPageIsAtTheTop() throws IOException {
        List<Double> heights = new ArrayList<>();
        String formatted = formattedHtml("selected", TestPdfs.PAPER, config -> {
            config.setHtmlPageSeparator("-- %page-number% --");
            config.setPages("2");
        }, () -> heights.add(DocumentProcessor.getPageBoundingBox(1).getHeight()));

        assertThat(formatted).contains("<p style=\"top: " + pixels(heights.get(0)) + "px; width: ")
            .contains("-- 2 --").doesNotContain("-- 1 --");
    }

    @Test
    void eachChunkOfAHeadingHasItsFontFamilyAndSize() throws IOException {
        String formatted = formattedHtml("heading", TestPdfs.HELVETICA_HEADING, config -> { }, () -> { });

        String chunk = "<span style=\"font-family: Helvetica, Times New Roman, serif; font-size: 24.000px;\">";
        assertThat(formatted).contains("<h1 style=\"top: ").contains("font-size: 24.000px;\">" + chunk + "This</span>"
            + chunk + " </span>" + chunk + "text</span>");
    }

    private static String pixels(double points) {
        return String.format(Locale.ROOT, "%.3f", points * 4 / 3);
    }

    private static String body(String html) {
        return html.substring(html.indexOf("<body>"));
    }

    /** The start and end tags in the body, without attributes and without the tags of formatting. */
    private static List<String> elements(String html) {
        List<String> elements = new ArrayList<>();
        Matcher tag = TAG.matcher(body(html));
        while (tag.find()) {
            if (!FORMATTING_TAGS.contains(tag.group(2))) {
                elements.add("<" + tag.group(1) + tag.group(2) + ">");
            }
        }
        return elements;
    }

    private static String coreHtml(String pdf) throws IOException {
        Path folder = Files.createDirectories(tempDir.resolve("core"));
        Config config = TestPdfs.noOutputs(folder);
        config.setGenerateHtml(true);
        try (ExtractionResult extraction = DocumentProcessor.extractContents(pdf, config)) {
            OutputWriter.writeOutputs(pdf, extraction, config);
        }
        return read(folder, pdf);
    }

    /** Formatted HTML of the PDF, in its own folder; {@code whileOpen} runs while the extraction is open. */
    private static String formattedHtml(String folderName, String pdf, Consumer<Config> options, Runnable whileOpen)
            throws IOException {
        Path folder = Files.createDirectories(tempDir.resolve(folderName));
        Config config = TestPdfs.noOutputs(folder);
        config.setGenerateHtml(true);
        options.accept(config);
        try (ExtractionResult extraction = DocumentProcessor.extractContents(pdf, config)) {
            // Core writes the images of the HTML, as it does for AccessureOutputWriter.
            OutputWriter.writeOutputs(pdf, extraction, config);
            try (FormattedHtmlGenerator generator = new FormattedHtmlGenerator(new File(pdf), config)) {
                generator.writeToHtml(extraction.getContents());
            }
            whileOpen.run();
        }
        return read(folder, pdf);
    }

    private static String read(Path folder, String pdf) throws IOException {
        return Files.readString(folder.resolve(TestPdfs.baseName(pdf) + ".html"), StandardCharsets.UTF_8);
    }
}
