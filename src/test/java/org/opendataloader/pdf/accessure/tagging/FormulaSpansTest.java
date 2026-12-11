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
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSInteger;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSObject;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.opendataloader.pdf.api.Config;
import org.opendataloader.pdf.entities.SemanticFormula;
import org.opendataloader.pdf.processors.DocumentProcessor;
import org.opendataloader.pdf.processors.ExtractionResult;
import org.verapdf.wcag.algorithms.entities.IObject;
import org.verapdf.wcag.algorithms.entities.SemanticParagraph;
import org.verapdf.wcag.algorithms.entities.content.TextChunk;
import org.verapdf.wcag.algorithms.entities.content.TextColumn;
import org.verapdf.wcag.algorithms.entities.content.TextLine;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A formula drawn by more than one operator, as italic letters and smaller indices are, holds the text of each
 * operator in a Span; a formula of one operator holds its text itself.
 */
class FormulaSpansTest {

    @TempDir
    Path tempDir;

    @Test
    void aFormulaOfTwoOperatorsHoldsASpanForEach() throws Exception {
        assertThat(formulaKids("x", "2")).containsExactly("Span", "Span");
    }

    @Test
    void aFormulaOfOneOperatorHoldsItsText() throws Exception {
        assertThat(formulaKids("x2", null)).containsExactly("MCID");
    }

    /** The kinds of the kids of the Formula a line of the given operators becomes. */
    private List<String> formulaKids(String first, String second) throws Exception {
        Path source = tempDir.resolve("formula.pdf");
        try (PDDocument document = new PDDocument()) {
            PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                content.beginText();
                content.setFont(new PDType1Font(Standard14Fonts.FontName.TIMES_ITALIC), 12);
                content.newLineAtOffset(72, 700);
                content.showText(first);
                if (second != null) {
                    content.setFont(new PDType1Font(Standard14Fonts.FontName.TIMES_ROMAN), 8);
                    content.showText(second);
                }
                content.endText();
            }
            document.save(source.toFile());
        }
        Path tagged = tempDir.resolve("formula-tagged.pdf");
        try (ExtractionResult extraction = DocumentProcessor.extractContents(source.toString(), new Config())) {
            List<IObject> contents = extraction.getContents().get(0);
            SemanticParagraph line = null;
            for (IObject content : contents) {
                if (content instanceof SemanticParagraph) {
                    line = (SemanticParagraph) content;
                }
            }
            assertThat(line).isNotNull();
            // The line becomes a formula, as a layout backend gives one: a box, LaTeX and the stream infos.
            SemanticFormula formula = new SemanticFormula(line.getBoundingBox(), "x_2");
            for (TextColumn column : line.getColumns()) {
                for (TextLine textLine : column.getLines()) {
                    for (TextChunk chunk : textLine.getTextChunks()) {
                        formula.getStreamInfos().addAll(chunk.getStreamInfos());
                    }
                }
            }
            contents.set(contents.indexOf(line), formula);
            try (TaggingResult result = AutoTagger.tag(extraction, null)) {
                result.saveTo(tagged.toString());
            }
        }
        try (PDDocument document = Loader.loadPDF(tagged.toFile())) {
            COSDictionary formula = find(document.getDocumentCatalog().getStructureTreeRoot().getCOSObject(), "Formula");
            assertThat(formula).isNotNull();
            List<String> kinds = new ArrayList<>();
            for (COSBase kid : kids(formula)) {
                if (kid instanceof COSInteger) {
                    kinds.add("MCID");
                } else if (kid instanceof COSDictionary && ((COSDictionary) kid).containsKey(COSName.S)) {
                    kinds.add(((COSDictionary) kid).getNameAsString(COSName.S));
                }
            }
            return kinds;
        }
    }

    private static List<COSBase> kids(COSDictionary element) {
        COSBase k = element.getDictionaryObject(COSName.K);
        List<COSBase> kids = new ArrayList<>();
        if (k instanceof COSArray) {
            for (COSBase kid : (COSArray) k) {
                kids.add(kid instanceof COSObject ? ((COSObject) kid).getObject() : kid);
            }
        } else if (k != null) {
            kids.add(k instanceof COSObject ? ((COSObject) k).getObject() : k);
        }
        return kids;
    }

    private static COSDictionary find(COSDictionary element, String type) {
        for (COSBase kid : kids(element)) {
            if (kid instanceof COSDictionary && ((COSDictionary) kid).containsKey(COSName.S)) {
                COSDictionary child = (COSDictionary) kid;
                if (type.equals(child.getNameAsString(COSName.S))) {
                    return child;
                }
                COSDictionary found = find(child, type);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }
}
