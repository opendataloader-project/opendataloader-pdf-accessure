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

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSObject;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.opendataloader.pdf.accessure.tagging.AutoTagger;
import org.opendataloader.pdf.accessure.tagging.TaggingResult;
import org.opendataloader.pdf.api.Config;
import org.opendataloader.pdf.processors.DocumentProcessor;
import org.opendataloader.pdf.processors.ExtractionResult;
import org.verapdf.as.ASAtom;
import org.verapdf.wcag.algorithms.entities.IObject;
import org.verapdf.wcag.algorithms.entities.SemanticParagraph;
import org.verapdf.wcag.algorithms.entities.content.TextChunk;
import org.verapdf.wcag.algorithms.entities.content.TextLine;
import org.verapdf.wcag.algorithms.entities.geometry.BoundingBox;
import org.verapdf.wcag.algorithms.entities.lists.ListItem;
import org.verapdf.wcag.algorithms.entities.lists.PDFList;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The labels of a list name its numbering when its style does not, as for a list a layout backend gives: an ordered
 * list of a PDF 1.7 file then gets one of the numberings PDF/UA-1 allows it instead of None.
 */
class ListNumberingTest {

    @TempDir
    Path tempDir;

    @Test
    void numbersAreDecimal() {
        assertThat(numbering("1.", "2.", "3.")).isEqualTo(ASAtom.DECIMAL);
        assertThat(numbering("2.1", "2.2")).isEqualTo(ASAtom.DECIMAL);
        assertThat(numbering("(10)", "(11)")).isEqualTo(ASAtom.DECIMAL);
    }

    @Test
    void lettersAreAlphaOfTheirCase() {
        assertThat(numbering("a)", "b)", "c)")).isEqualTo(ASAtom.LOWER_ALPHA);
        assertThat(numbering("A.", "B.")).isEqualTo(ASAtom.UPPER_ALPHA);
        // Read as roman numbers, c and d do not count up by one: they are letters
        assertThat(numbering("c.", "d.")).isEqualTo(ASAtom.LOWER_ALPHA);
        assertThat(numbering("v.")).isEqualTo(ASAtom.LOWER_ALPHA);
    }

    @Test
    void romanNumbersThatCountUpAreRomanOfTheirCase() {
        assertThat(numbering("i.", "ii.", "iii.", "iv.")).isEqualTo(ASAtom.LOWER_ROMAN);
        assertThat(numbering("(IV)", "(V)", "(VI)")).isEqualTo(ASAtom.UPPER_ROMAN);
        assertThat(numbering("i.")).isEqualTo(ASAtom.LOWER_ROMAN);
    }

    @Test
    void labelsOfNoNumberingNameNone() {
        assertThat(numbering("•", "•")).isNull();
        assertThat(numbering("a.", "B.")).isNull();
        assertThat(numbering("1a", "1b")).isNull();
    }

    @Test
    void aListWithNoStyleIsTaggedWithTheNumberingOfItsLabels() throws Exception {
        assertThat(taggedNumbering("a. ", "b. ")).isEqualTo("LowerAlpha");
        assertThat(taggedNumbering("1. ", "2. ")).isEqualTo("Decimal");
        assertThat(taggedNumbering("• ", "- ")).isEqualTo("None");
    }

    @Test
    void numbersWithNoPunctuationThatVeraPdfReadsAsAListAreDecimal() throws Exception {
        // No label is read from "35 " and "36 ", but veraPDF reads the list as numbered: it needs a numbering.
        assertThat(taggedNumbering("35 ", "36 ", false)).isEqualTo("Decimal:no Lbl");
    }

    @Test
    void aListWhoseLabelsAreLeftInTheTextGetsLblAndNumbering() throws Exception {
        assertThat(taggedNumbering("A - ", "B - ", false)).isEqualTo("UpperAlpha:Lbl");
    }

    private static ASAtom numbering(String... labels) {
        return AutoTaggingProcessor.numberingOfLabels(java.util.Arrays.asList(labels));
    }

    @Test
    void labelsLeftInTheTextOfItemsThatCountUpAreRead() {
        assertThat(lengths("A - The first option", "B - The second option", "C - The third option"))
            .containsExactly(4, 4, 4);
        assertThat(lengths("1. The first", "2. The second")).containsExactly(3, 3);
        assertThat(lengths("(a) The first", "(b) The second")).containsExactly(4, 4);
    }

    @Test
    void textThatDoesNotCountUpHasNoLabel() {
        assertThat(lengths("A - The first option", "C - The third option")).containsExactly(0, 0);
        assertThat(lengths("A - The first option", "The next line")).containsExactly(0, 0);
        assertThat(lengths("A - The first option")).containsExactly(0);
    }

    private static int[] lengths(String... texts) {
        List<ListItem> items = new ArrayList<>();
        for (String text : texts) {
            items.add(item(text));
        }
        return AutoTaggingProcessor.labelLengths(items);
    }

    private static ListItem item(String text) {
        ListItem item = new ListItem(new BoundingBox(0, 72, 700, 400, 712), null);
        TextChunk chunk = new TextChunk(new BoundingBox(0, 72, 700, 400, 712), text, 12.0, 12.0);
        chunk.adjustSymbolEndsToBoundingBox(null);
        item.add(new TextLine(chunk));
        return item;
    }

    /**
     * Two lines, each a list item whose label is the given text, in a list with no numbering style; the
     * ListNumbering of the tagged PDF 1.7 file.
     */
    private String taggedNumbering(String first, String second) throws Exception {
        return taggedNumbering(first, second, true);
    }

    /** With {@code labelled} false the items have no label, and their text starts with it; the Lbl is reported. */
    private String taggedNumbering(String first, String second, boolean labelled) throws Exception {
        Path source = tempDir.resolve("list.pdf");
        try (PDDocument document = new PDDocument()) {
            PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                content.beginText();
                content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                content.newLineAtOffset(72, 700);
                content.showText(first + "The first item of the list");
                content.newLineAtOffset(0, -100);
                content.showText(second + "The second item of the list");
                content.endText();
            }
            document.save(source.toFile());
        }
        Path tagged = tempDir.resolve("list-tagged.pdf");
        try (ExtractionResult extraction = DocumentProcessor.extractContents(source.toString(), new Config())) {
            List<IObject> contents = extraction.getContents().get(0);
            List<IObject> lines = new ArrayList<>();
            PDFList recognized = null;
            for (IObject content : contents) {
                if (content instanceof SemanticParagraph) {
                    lines.add(content);
                } else if (content instanceof PDFList) {
                    recognized = (PDFList) content;
                }
            }
            if (recognized != null) {
                // A list core recognized loses only its numbering style, as a list a layout backend gives
                assertThat(recognized.getListItems()).hasSize(2);
                recognized.setNumberingStyle(null);
                if (!labelled) {
                    recognized.getListItems().forEach(item -> item.setLabelLength(0));
                }
            } else {
                // A list with no numbering style, as a layout backend gives
                assertThat(lines).hasSize(2);
                PDFList list = new PDFList();
                int labelLength = first.length();
                for (IObject line : lines) {
                    SemanticParagraph paragraph = (SemanticParagraph) line;
                    ListItem item = new ListItem(paragraph.getBoundingBox(), null);
                    for (TextLine textLine : paragraph.getFirstColumn().getLines()) {
                        item.add(textLine);
                    }
                    item.setLabelLength(labelled ? labelLength : 0);
                    list.add(item);
                    labelLength = second.length();
                }
                int at = contents.indexOf(lines.get(0));
                contents.remove(lines.get(1));
                contents.set(at, list);
            }
            try (TaggingResult result = AutoTagger.tag(extraction, null)) {
                result.saveTo(tagged.toString());
            }
        }
        try (PDDocument document = Loader.loadPDF(tagged.toFile())) {
            COSDictionary l = find(document.getDocumentCatalog().getStructureTreeRoot().getCOSObject(), "L");
            COSBase attributes = l.getDictionaryObject(COSName.A);
            COSDictionary list = attributes instanceof COSArray
                ? (COSDictionary) ((COSArray) attributes).getObject(0) : (COSDictionary) attributes;
            String numbering = list.getNameAsString(COSName.getPDFName("ListNumbering"));
            return labelled ? numbering : numbering + (find(l, "Lbl") != null ? ":Lbl" : ":no Lbl");
        }
    }

    private static COSDictionary find(COSDictionary element, String type) {
        COSBase k = element.getDictionaryObject(COSName.K);
        List<COSBase> kids = new ArrayList<>();
        if (k instanceof COSArray) {
            for (COSBase kid : (COSArray) k) {
                kids.add(kid instanceof COSObject ? ((COSObject) kid).getObject() : kid);
            }
        } else if (k != null) {
            kids.add(k instanceof COSObject ? ((COSObject) k).getObject() : k);
        }
        for (COSBase kid : kids) {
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
