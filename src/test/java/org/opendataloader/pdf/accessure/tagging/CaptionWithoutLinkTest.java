/*
 * Copyright 2026 Hancom Inc.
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
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.documentinterchange.markedcontent.PDMarkedContent;
import org.apache.pdfbox.pdmodel.documentinterchange.markedcontent.PDPropertyList;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.text.PDFMarkedContentExtractor;
import org.apache.pdfbox.text.TextPosition;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.opendataloader.pdf.api.Config;

import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The Captions of a document's own structure tree name no content: their place in the tree tells what they are the
 * captions of. Each keeps an element in the tagged document, or a screen reader does not read its text.
 */
class CaptionWithoutLinkTest {

    @TempDir
    Path tempDir;

    @Test
    void aCaptionAfterItsFigureStaysBesideIt() throws Exception {
        try (TaggedPage page = new TaggedPage()) {
            COSDictionary sect = page.group("Sect", page.body);
            page.figure(sect, 72, 500);
            page.text("Caption", sect, 72, 480, "Figure 1. Requests");

            assertThat(retagged(page)).isEqualTo("Document[Sect[Figure Caption(Figure 1. Requests)]]");
        }
    }

    @Test
    void aCaptionInItsFigureIsWrittenBesideIt() throws Exception {
        try (TaggedPage page = new TaggedPage()) {
            COSDictionary figure = page.figure(page.body, 72, 500);
            page.text("Caption", figure, 72, 480, "Figure 1. Requests");

            assertThat(retagged(page)).isEqualTo("Document[Sect[Figure Caption(Figure 1. Requests)]]");
        }
    }

    @Test
    void aCaptionInItsTableStaysInIt() throws Exception {
        try (TaggedPage page = new TaggedPage()) {
            page.text("P", page.body, 72, 720, "Before");
            COSDictionary table = page.group("Table", page.body);
            page.text("Caption", table, 72, 700, "Table 1. Regions");
            page.rows(table, 680);

            assertThat(retagged(page)).startsWith("Document[P(Before) Table[Caption(Table 1. Regions) TR[");
        }
    }

    @Test
    void aCaptionInItsListStaysInIt() throws Exception {
        try (TaggedPage page = new TaggedPage()) {
            COSDictionary list = page.group("L", page.body);
            page.text("Caption", list, 72, 700, "Steps");
            page.item(list, 680, "1.", "Open the file");
            page.item(list, 660, "2.", "Read the file");

            assertThat(retagged(page)).startsWith("Document[L[Caption(Steps) LI[");
        }
    }

    @Test
    void aCaptionBetweenTwoFiguresGoesToTheNearerOne() throws Exception {
        try (TaggedPage page = new TaggedPage()) {
            page.figure(page.body, 72, 600);
            page.text("Caption", page.body, 72, 510, "Figure 2. Below");
            page.figure(page.body, 72, 400);

            assertThat(retagged(page)).isEqualTo("Document[Figure Sect[Caption(Figure 2. Below) Figure]]");
        }
    }

    @Test
    void aSecondCaptionOnTheSameSideIsAParagraph() throws Exception {
        try (TaggedPage page = new TaggedPage()) {
            page.figure(page.body, 72, 500);
            page.text("Caption", page.body, 72, 480, "Figure 1. Requests");
            page.text("Caption", page.body, 72, 440, "Source: the operations team");

            assertThat(retagged(page)).isEqualTo(
                "Document[Sect[Figure Caption(Figure 1. Requests)] P(Source: the operations team)]");
        }
    }

    @Test
    void aCaptionWithNoFigureOrTableNextToItIsAParagraph() throws Exception {
        try (TaggedPage page = new TaggedPage()) {
            page.figure(page.body, 72, 600);
            page.text("P", page.body, 72, 560, "Between");
            page.text("Caption", page.body, 72, 480, "Figure 9. Elsewhere");
            page.text("P", page.body, 72, 400, "After");

            assertThat(retagged(page)).isEqualTo("Document[Figure P(Between) P(Figure 9. Elsewhere) P(After)]");
        }
    }

    /** The structure tree of the page tagged from its own tree, with the text of each element. */
    private String retagged(TaggedPage page) throws Exception {
        Path source = tempDir.resolve("source.pdf");
        Path tagged = tempDir.resolve("tagged.pdf");
        page.save(source);
        Config config = new Config();
        config.setUseStructTree(true);
        try (TaggingResult result = AutoTagger.tag(source.toString(), config, null)) {
            result.saveTo(tagged.toString());
        }
        try (PDDocument document = Loader.loadPDF(tagged.toFile())) {
            COSDictionary root = document.getDocumentCatalog().getCOSObject()
                .getCOSDictionary(COSName.STRUCT_TREE_ROOT);
            return String.join(" ", outlines(root, textByMcid(document.getPage(0))));
        }
    }

    private static List<String> outlines(COSDictionary parent, Map<Integer, String> textByMcid) {
        List<String> outlines = new ArrayList<>();
        for (COSBase kid : kids(parent)) {
            if (!(kid instanceof COSDictionary) || ((COSDictionary) kid).getNameAsString(COSName.S) == null) {
                continue;
            }
            COSDictionary element = (COSDictionary) kid;
            List<String> children = outlines(element, textByMcid);
            StringBuilder text = new StringBuilder();
            for (COSBase content : kids(element)) {
                if (content instanceof COSInteger) {
                    text.append(textByMcid.getOrDefault(((COSInteger) content).intValue(), ""));
                }
            }
            outlines.add(element.getNameAsString(COSName.S)
                + (text.length() == 0 ? "" : "(" + text.toString().trim() + ")")
                + (children.isEmpty() ? "" : "[" + String.join(" ", children) + "]"));
        }
        return outlines;
    }

    private static List<COSBase> kids(COSDictionary element) {
        COSBase kids = element.getDictionaryObject(COSName.K);
        List<COSBase> result = new ArrayList<>();
        if (kids instanceof COSArray) {
            for (COSBase kid : (COSArray) kids) {
                result.add(kid instanceof COSObject ? ((COSObject) kid).getObject() : kid);
            }
        } else if (kids != null) {
            result.add(kids);
        }
        return result;
    }

    private static Map<Integer, String> textByMcid(PDPage page) throws Exception {
        PDFMarkedContentExtractor extractor = new PDFMarkedContentExtractor();
        extractor.processPage(page);
        Map<Integer, String> textByMcid = new HashMap<>();
        for (PDMarkedContent marked : extractor.getMarkedContents()) {
            StringBuilder text = new StringBuilder();
            for (Object content : marked.getContents()) {
                if (content instanceof TextPosition) {
                    text.append(((TextPosition) content).getUnicode());
                }
            }
            textByMcid.put(marked.getMCID(), text.toString());
        }
        return textByMcid;
    }

    /** One page with a structure tree: each element with content draws it and refers to it. */
    private static final class TaggedPage implements AutoCloseable {

        private final PDDocument document = new PDDocument();
        private final PDPage page = new PDPage(PDRectangle.LETTER);
        private final PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
        private final PDPageContentStream content;
        private final COSDictionary root = new COSDictionary();
        private final COSArray elementsByMcid = new COSArray();
        private final COSDictionary body;

        TaggedPage() throws Exception {
            document.addPage(page);
            content = new PDPageContentStream(document, page);
            root.setItem(COSName.TYPE, COSName.STRUCT_TREE_ROOT);
            body = group("Document", root);
        }

        COSDictionary group(String type, COSDictionary parent) {
            COSDictionary element = new COSDictionary();
            element.setItem(COSName.TYPE, COSName.getPDFName("StructElem"));
            element.setName(COSName.S, type);
            element.setItem(COSName.P, parent);
            element.setItem(COSName.PG, page.getCOSObject());
            element.setItem(COSName.K, new COSArray());
            parent.setItem(COSName.K, withKid(parent, element));
            return element;
        }

        void text(String type, COSDictionary parent, float x, float y, String text) throws Exception {
            beginContentOf(group(type, parent), type);
            content.beginText();
            content.setFont(font, 12);
            content.newLineAtOffset(x, y);
            content.showText(text);
            content.endText();
            content.endMarkedContent();
        }

        /** A Figure of 200 by 80 points. */
        COSDictionary figure(COSDictionary parent, float x, float y) throws Exception {
            COSDictionary figure = group("Figure", parent);
            figure.setString(COSName.getPDFName("Alt"), "A chart");
            beginContentOf(figure, "Figure");
            BufferedImage image = new BufferedImage(20, 8, BufferedImage.TYPE_INT_RGB);
            content.drawImage(LosslessFactory.createFromImage(document, image), x, y, 200, 80);
            content.endMarkedContent();
            return figure;
        }

        /** Two rows of two cells, the first at the height {@code y}. */
        void rows(COSDictionary table, float y) throws Exception {
            for (int row = 0; row < 2; row++) {
                COSDictionary tableRow = group("TR", table);
                for (int column = 0; column < 2; column++) {
                    COSDictionary cell = group(row == 0 ? "TH" : "TD", tableRow);
                    text("P", cell, 72 + 100 * column, y - 20 * row, "Cell " + row + column);
                }
            }
        }

        void item(COSDictionary list, float y, String label, String text) throws Exception {
            COSDictionary item = group("LI", list);
            text("Lbl", item, 72, y, label);
            text("LBody", item, 90, y, text);
        }

        void save(Path file) throws Exception {
            content.close();
            page.getCOSObject().setInt(COSName.STRUCT_PARENTS, 0);
            COSArray nums = new COSArray();
            nums.add(COSInteger.ZERO);
            nums.add(elementsByMcid);
            COSDictionary parentTree = new COSDictionary();
            parentTree.setItem(COSName.NUMS, nums);
            root.setItem(COSName.PARENT_TREE, parentTree);
            root.setInt(COSName.PARENT_TREE_NEXT_KEY, 1);
            COSDictionary catalog = document.getDocumentCatalog().getCOSObject();
            catalog.setItem(COSName.STRUCT_TREE_ROOT, root);
            COSDictionary markInfo = new COSDictionary();
            markInfo.setBoolean(COSName.getPDFName("Marked"), true);
            catalog.setItem(COSName.MARK_INFO, markInfo);
            document.save(file.toFile());
        }

        @Override
        public void close() throws Exception {
            document.close();
        }

        private void beginContentOf(COSDictionary element, String tag) throws Exception {
            COSDictionary properties = new COSDictionary();
            properties.setInt(COSName.MCID, elementsByMcid.size());
            element.setItem(COSName.K, withKid(element, COSInteger.get(elementsByMcid.size())));
            elementsByMcid.add(element);
            content.beginMarkedContent(COSName.getPDFName(tag), PDPropertyList.create(properties));
        }

        private static COSArray withKid(COSDictionary parent, COSBase kid) {
            COSArray kids = parent.getCOSArray(COSName.K) == null ? new COSArray() : parent.getCOSArray(COSName.K);
            kids.add(kid);
            return kids;
        }
    }
}
