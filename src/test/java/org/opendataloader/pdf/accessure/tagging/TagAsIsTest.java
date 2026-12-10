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

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.opendataloader.pdf.api.Config;
import org.opendataloader.pdf.processors.DocumentProcessor;
import org.opendataloader.pdf.processors.ExtractionResult;
import org.verapdf.wcag.algorithms.entities.SemanticParagraph;
import org.verapdf.wcag.algorithms.entities.content.TextChunk;
import org.verapdf.wcag.algorithms.entities.content.TextLine;
import org.verapdf.wcag.algorithms.entities.geometry.BoundingBox;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * An extraction with hybrid timings is taken for a hybrid extraction of core: {@link AutoTagger#tag(ExtractionResult,
 * Float)} gives OCR text that the page does not draw an invisible copy in the content stream.
 * {@link AutoTagger#tagAsIs} tags the same contents as they are.
 */
class TagAsIsTest {

    @TempDir
    Path tempDir;

    @Test
    void tagPreparesAnExtractionWithHybridTimings() throws Exception {
        assertThat(pageText(tagged(false))).contains("Read by OCR");
    }

    @Test
    void tagAsIsLeavesTheContentStreamAsItIs() throws Exception {
        assertThat(pageText(tagged(true)).trim()).isEmpty();
    }

    /** A page with a rule and no text, and a paragraph of text that no text operator draws, as OCR reads a scan. */
    private Path tagged(boolean asIs) throws Exception {
        Path pdf = tempDir.resolve("no-text.pdf");
        try (PDDocument document = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.LETTER);
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                content.addRect(100, 300, 400, 2);
                content.fill();
            }
            document.save(pdf.toFile());
        }
        Path out = tempDir.resolve(asIs ? "as-is.pdf" : "prepared.pdf");
        try (ExtractionResult extraction = DocumentProcessor.extractContents(pdf.toString(), new Config())) {
            TextChunk read = new TextChunk(new BoundingBox(0, 100, 600, 220, 614), "Read by OCR", 12.0, 12.0);
            read.adjustSymbolEndsToBoundingBox(null);
            SemanticParagraph paragraph = new SemanticParagraph();
            paragraph.add(new TextLine(read));
            extraction.getContents().get(0).add(paragraph);
            ExtractionResult hybrid = new ExtractionResult(extraction.getContents(), extraction.getExtractionNs(),
                JsonNodeFactory.instance.objectNode());
            try (TaggingResult result = asIs ? AutoTagger.tagAsIs(hybrid, null) : AutoTagger.tag(hybrid, null)) {
                result.saveTo(out.toString());
            }
        }
        return out;
    }

    private static String pageText(Path pdf) throws Exception {
        try (PDDocument document = Loader.loadPDF(pdf.toFile())) {
            return new PDFTextStripper().getText(document);
        }
    }
}
