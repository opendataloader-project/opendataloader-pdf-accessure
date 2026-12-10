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
package org.opendataloader.pdf.accessure.hybrid;

import mockwebserver3.MockResponse;
import mockwebserver3.MockWebServer;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.documentinterchange.logicalstructure.PDStructureElement;
import org.apache.pdfbox.pdmodel.documentinterchange.logicalstructure.PDStructureNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.Parameter;
import org.junit.jupiter.params.ParameterizedClass;
import org.junit.jupiter.params.provider.ValueSource;
import org.opendataloader.pdf.api.Config;
import org.opendataloader.pdf.api.OpenDataLoaderPDF;
import org.opendataloader.pdf.hybrid.HybridClientFactory;
import org.opendataloader.pdf.hybrid.HybridConfig;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A page draws two letters as filled paths, and the backend reads them off the page image. The paths are the
 * element's content and what the backend read is its /ActualText, so a reader hears the letters and a viewer
 * highlights where they are. opendataloader-pdf-core 2.5.25 gives the paths to the text itself, as a chunk of its
 * own class; a core without that step leaves it to this library. No backend and no network: a local mock server
 * answers.
 */
@ParameterizedClass(name = "core prepares the hybrid tagging: {0}")
@ValueSource(booleans = {true, false})
class OutlinedTextTaggingTest {

    /** Whether core's tagged PDF setting is on during the extraction, so that core prepares as before. */
    @Parameter
    boolean corePrepares;

    @TempDir
    Path tempDir;

    private MockWebServer server;

    @BeforeEach
    void setUp() throws IOException {
        HybridClientFactory.shutdown();
        server = new MockWebServer();
        server.start();
    }

    @AfterEach
    void tearDown() throws IOException {
        try {
            server.close();
        } finally {
            OpenDataLoaderPDF.shutdown();
        }
    }

    @Test
    void outlinedLettersAreTaggedWithWhatTheBackendRead() throws IOException {
        Path pdf = writeTwoOutlinedLetters(tempDir.resolve("outlines.pdf"));
        server.enqueue(new MockResponse.Builder().code(200).body("ok").build());
        server.enqueue(new MockResponse.Builder().body(response())
            .addHeader("Content-Type", "application/json").build());
        Config config = new Config();
        config.setOutputFolder(tempDir.toString());
        config.setGenerateTaggedPDF(true);
        config.setHybrid("docling-fast");
        config.getHybridConfig().setMode(HybridConfig.MODE_FULL);
        config.getHybridConfig().setUrl(server.url("").toString().replaceAll("/$", ""));

        HybridTagging.processFile(pdf.toString(), config, corePrepares);

        try (PDDocument tagged = Loader.loadPDF(tempDir.resolve("outlines_tagged.pdf").toFile())) {
            List<PDStructureElement> read = new ArrayList<>();
            collectWithActualText(tagged.getDocumentCatalog().getStructureTreeRoot(), read);
            assertEquals(1, read.size(), "elements with /ActualText");
            assertEquals("AB", read.get(0).getActualText());
            assertTrue(read.get(0).getKids().stream().anyMatch(Integer.class::isInstance),
                "the paths are its marked content");
        }
    }

    private static void collectWithActualText(PDStructureNode node, List<PDStructureElement> found) {
        for (Object kid : node.getKids()) {
            if (kid instanceof PDStructureElement) {
                PDStructureElement element = (PDStructureElement) kid;
                if (element.getActualText() != null) {
                    found.add(element);
                }
                collectWithActualText(element, found);
            }
        }
    }

    /** Two letters, each a filled triangle, and no text operator on the page. */
    private static Path writeTwoOutlinedLetters(Path file) throws IOException {
        try (PDDocument document = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.LETTER);
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                for (int letter = 0; letter < 2; letter++) {
                    content.moveTo(100 + 20 * letter, 500);
                    content.lineTo(115 + 20 * letter, 500);
                    content.lineTo(107 + 20 * letter, 520);
                    content.closePath();
                    content.fill();
                }
            }
            document.save(file.toFile());
        }
        return file;
    }

    /** One text node over the two letters, as docling-fast returns it, its box from the bottom. */
    private static String response() {
        return "{\"status\": \"success\", \"document\": {\"json_content\": {\"texts\": ["
            + "{\"self_ref\": \"#/texts/0\", \"content_layer\": \"body\", \"label\": \"text\","
            + " \"prov\": [{\"page_no\": 1, \"bbox\": {\"l\": 98.0, \"t\": 522.0, \"r\": 137.0, \"b\": 498.0,"
            + " \"coord_origin\": \"BOTTOMLEFT\"}, \"charspan\": [0, 2]}], \"orig\": \"AB\", \"text\": \"AB\"}"
            + "], \"tables\": [], \"pictures\": [],"
            + " \"pages\": {\"1\": {\"size\": {\"width\": 612.0, \"height\": 792.0}, \"page_no\": 1}}}},"
            + " \"processing_time\": 0.5, \"errors\": [], \"failed_pages\": []}";
    }
}
