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
package org.opendataloader.pdf.accessure.tagging.engine;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.opendataloader.pdf.api.Config;
import org.opendataloader.pdf.containers.StaticLayoutContainers;
import org.opendataloader.pdf.contentstream.ContentStreamTokens;
import org.opendataloader.pdf.entities.DrawnTextChunk;
import org.opendataloader.pdf.hybrid.ElementMetadata;
import org.opendataloader.pdf.processors.DocumentProcessor;
import org.verapdf.operator.Operator;
import org.verapdf.tools.StaticResources;
import org.verapdf.wcag.algorithms.entities.IObject;
import org.verapdf.wcag.algorithms.entities.SemanticParagraph;
import org.verapdf.wcag.algorithms.entities.content.TextChunk;
import org.verapdf.wcag.algorithms.entities.content.TextLine;
import org.verapdf.wcag.algorithms.entities.geometry.BoundingBox;
import org.verapdf.wcag.algorithms.semanticalgorithms.utils.StreamInfo;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * Step 1 of {@link HybridTaggingPreparation}: a backend reads text off the page image, and when the page draws
 * that text as outlines there is no text operator to match it to. The outlines inside the node's box are its
 * content. The cases of {@code HybridDrawnTextTest} of opendataloader-pdf-core 2.5.25, whose hybrid enrichment did
 * this step; here the contents are as an extraction leaves them when core does not: the node holds what OCR read,
 * and the native text is in the node that took it.
 */
class HybridTaggingPreparationTest {

    @TempDir
    Path tempDir;

    private List<Integer> fills;

    private void openTwoOutlinedLetters() throws Exception {
        Path pdf = tempDir.resolve("outlines.pdf");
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
                // A panel behind the words: bigger than the line, so not a letter of it.
                content.addRect(50, 450, 300, 120);
                content.fill();
            }
            document.save(pdf.toFile());
        }
        StaticLayoutContainers.clearContainers();
        DocumentProcessor.preprocessing(pdf.toString(), new Config());
        List<Object> tokens = ContentStreamTokens.getTokens(StaticResources.getDocument().getPages().get(0).getContent());
        fills = new ArrayList<>();
        for (int i = 0; i < tokens.size(); i++) {
            if (tokens.get(i) instanceof Operator && "f".equals(((Operator) tokens.get(i)).getOperator())) {
                fills.add(i);
            }
        }
    }

    private static SemanticParagraph paragraphOf(TextChunk chunk) {
        SemanticParagraph paragraph = new SemanticParagraph();
        paragraph.add(new TextLine(chunk));
        return paragraph;
    }

    private static SemanticParagraph backendParagraph(String text, BoundingBox box) {
        TextChunk chunk = new TextChunk(box, text, 12.0, 12.0);
        chunk.adjustSymbolEndsToBoundingBox(null);
        return paragraphOf(chunk);
    }

    private static List<TextChunk> chunksOf(SemanticParagraph paragraph) {
        List<TextChunk> chunks = new ArrayList<>();
        for (TextLine line : paragraph.getFirstColumn().getLines()) {
            chunks.addAll(line.getTextChunks());
        }
        return chunks;
    }

    /**
     * Two backend boxes over one line of real text: the first took the text, the second matched nothing. An
     * underline in its box is not its words, and taking it made a second element that read the line again.
     */
    @Test
    void aNodeOverRealTextTakesNoOutlines() throws Exception {
        openTwoOutlinedLetters();
        TextChunk real = new TextChunk(new BoundingBox(0, 100, 498, 200, 512), "Hello", 12.0, 12.0);
        real.adjustSymbolEndsToBoundingBox(null);
        real.getStreamInfos().add(new StreamInfo(9999, null, 0, 5));
        SemanticParagraph first = paragraphOf(real);
        SemanticParagraph second = backendParagraph("Hello", new BoundingBox(0, 96, 491, 204, 524));

        HybridTaggingPreparation.prepare(List.of(new ArrayList<>(List.of(first, second))), null, null, null);

        assertSame(real, chunksOf(first).get(0));
        assertFalse(chunksOf(second).get(0) instanceof DrawnTextChunk, "the letters under the real text are not its words");
    }

    @Test
    void ocrTextOverOutlinesTakesTheOutlinesInItsBox() throws Exception {
        openTwoOutlinedLetters();
        SemanticParagraph overLetters = backendParagraph("AB", new BoundingBox(0, 98, 498, 137, 522));
        overLetters.setRecognizedStructureId(7L);
        SemanticParagraph overNothing = backendParagraph("elsewhere", new BoundingBox(0, 100, 200, 300, 220));
        ElementMetadata meta = new ElementMetadata().setTextSource("ocr-fallback");
        Map<Long, ElementMetadata> metadata = new HashMap<>(Map.of(7L, meta));

        HybridTaggingPreparation.prepare(List.of(new ArrayList<>(List.<IObject>of(overLetters, overNothing))), metadata,
            null, null);

        List<TextChunk> chunks = chunksOf(overLetters);
        assertEquals(1, chunks.size());
        DrawnTextChunk drawn = assertInstanceOf(DrawnTextChunk.class, chunks.get(0));
        assertEquals("AB", drawn.getValue());
        List<Integer> operators = new ArrayList<>();
        for (StreamInfo info : drawn.getStreamInfos()) {
            operators.add(info.getOperatorIndex());
        }
        assertEquals(fills.subList(0, 2), operators, "the letters, not the panel behind them");
        assertEquals("outlines", meta.getTextSource());

        assertFalse(chunksOf(overNothing).get(0) instanceof DrawnTextChunk);
    }

    /** Outlines that a node holds already, as when core gave them, are not handed out again. */
    @Test
    void outlinesThatANodeHoldsAreNotHandedOutAgain() throws Exception {
        openTwoOutlinedLetters();
        DrawnTextChunk given = new DrawnTextChunk(new BoundingBox(0, 98, 498, 137, 522), "AB");
        given.getStreamInfos().add(new StreamInfo(fills.get(0), null, 0, 0));
        given.getStreamInfos().add(new StreamInfo(fills.get(1), null, 0, 0));
        SemanticParagraph prepared = paragraphOf(given);
        SemanticParagraph again = backendParagraph("AB", new BoundingBox(0, 97, 497, 138, 523));

        HybridTaggingPreparation.prepare(List.of(new ArrayList<>(List.<IObject>of(prepared, again))), null, null, null);

        assertSame(given, chunksOf(prepared).get(0));
        assertFalse(chunksOf(again).get(0) instanceof DrawnTextChunk, "the letters are the first node's already");
    }
}
