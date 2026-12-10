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
package org.opendataloader.pdf.accessure.tagging;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.documentinterchange.logicalstructure.PDStructureElement;
import org.apache.pdfbox.pdmodel.documentinterchange.logicalstructure.PDStructureNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.opendataloader.pdf.accessure.tagging.engine.DrawnTextChunk;
import org.opendataloader.pdf.accessure.tagging.engine.PagePaints;
import org.opendataloader.pdf.api.Config;
import org.opendataloader.pdf.processors.DocumentProcessor;
import org.opendataloader.pdf.processors.ExtractionResult;
import org.verapdf.wcag.algorithms.entities.SemanticParagraph;
import org.verapdf.wcag.algorithms.entities.content.TextLine;
import org.verapdf.wcag.algorithms.entities.geometry.BoundingBox;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A caller that builds the contents of a page itself, as a layout backend of its own does, gives text that the page
 * draws as outlines its paths with {@link PagePaints} and {@link DrawnTextChunk}. The tagger marks the paths as the
 * element's content and gives it what the caller read as /ActualText.
 */
class DrawnTextChunkOfACallerTest {

    @TempDir
    Path tempDir;

    @Test
    void aDrawnTextChunkOfACallerIsTaggedWithItsPathsAndItsText() throws Exception {
        Path pdf = writeTwoOutlinedLetters(tempDir.resolve("outlines.pdf"));
        Path tagged = tempDir.resolve("tagged.pdf");

        try (ExtractionResult extraction = DocumentProcessor.extractContents(pdf.toString(), new Config())) {
            BoundingBox box = new BoundingBox(0, 98, 498, 137, 522);
            DrawnTextChunk drawn = new DrawnTextChunk(box, "AB");
            drawn.getStreamInfos().addAll(new PagePaints(0).takeInside(box, 5.0));
            assertThat(drawn.getStreamInfos()).as("the two letters").hasSize(2);
            SemanticParagraph paragraph = new SemanticParagraph();
            paragraph.add(new TextLine(drawn));
            extraction.getContents().get(0).add(paragraph);

            try (TaggingResult result = AutoTagger.tag(extraction, null)) {
                result.saveTo(tagged.toString());
            }
        }

        try (PDDocument document = Loader.loadPDF(tagged.toFile())) {
            List<PDStructureElement> read = new ArrayList<>();
            collectWithActualText(document.getDocumentCatalog().getStructureTreeRoot(), read);
            assertThat(read).hasSize(1);
            assertThat(read.get(0).getActualText()).isEqualTo("AB");
            assertThat(read.get(0).getKids()).as("the paths are its marked content")
                .anyMatch(Integer.class::isInstance);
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
    private static Path writeTwoOutlinedLetters(Path file) throws Exception {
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
}
