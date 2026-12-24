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
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.COSObjectable;
import org.apache.pdfbox.pdmodel.common.PDNumberTreeNode;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.documentinterchange.logicalstructure.PDMarkInfo;
import org.apache.pdfbox.pdmodel.documentinterchange.logicalstructure.PDObjectReference;
import org.apache.pdfbox.pdmodel.documentinterchange.logicalstructure.PDParentTreeValue;
import org.apache.pdfbox.pdmodel.documentinterchange.logicalstructure.PDStructureElement;
import org.apache.pdfbox.pdmodel.documentinterchange.logicalstructure.PDStructureTreeRoot;
import org.apache.pdfbox.pdmodel.documentinterchange.markedcontent.PDMarkedContent;
import org.apache.pdfbox.pdmodel.documentinterchange.markedcontent.PDPropertyList;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.interactive.action.PDActionURI;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.opendataloader.pdf.accessure.TestPdfs;
import org.opendataloader.pdf.api.Config;
import org.opendataloader.pdf.processors.DocumentProcessor;
import org.opendataloader.pdf.processors.ExtractionResult;
import org.verapdf.as.ASAtom;
import org.verapdf.cos.COSDictionary;
import org.verapdf.cos.COSInteger;
import org.verapdf.cos.COSObject;
import org.verapdf.cos.COSString;
import org.verapdf.pd.structure.PDStructTreeRoot;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.assertj.core.api.Assertions.assertThat;

class AutoTaggerTest {

    @TempDir
    Path tempDir;

    @Test
    void anExtractionIsTaggedAsTheFileOfIt() throws Exception {
        Path fromExtraction = tempDir.resolve("extraction.pdf");
        Path fromFile = tempDir.resolve("file.pdf");
        Config config = new Config();

        try (ExtractionResult extraction = DocumentProcessor.extractContents(TestPdfs.PAPER, config);
             TaggingResult result = AutoTagger.tag(extraction, null)) {
            PDStructTreeRoot root = result.getDocument().getStructTreeRoot();
            assertThat(root).isNotNull();
            assertThat(root.getChildren()).isNotEmpty();
            assertThat(result.getTaggingNs()).isPositive();
            assertThat(result.getHybridTimings()).isNull();
            assertThat(result.getElementMetadata()).isEmpty();
            assertThat(result.getTagCounts()).containsEntry("Document", 1);
            assertThat(result.getTotalTagCount()).isEqualTo(
                result.getTagCounts().values().stream().mapToInt(Integer::intValue).sum());
            result.saveTo(fromExtraction.toString());
        }
        try (TaggingResult result = AutoTagger.tag(TestPdfs.PAPER, config, null)) {
            result.saveTo(fromFile.toString());
        }

        assertThat(Files.readAllBytes(fromExtraction)).isEqualTo(Files.readAllBytes(fromFile));
    }

    @Test
    void aFileIsExtractedAndTagged() throws Exception {
        Path tagged = tempDir.resolve("tagged.pdf");

        try (TaggingResult result = AutoTagger.tag(TestPdfs.LOREM, new Config(), 2.0F)) {
            assertThat(result.getExtractionNs()).isPositive();
            result.saveTo(tagged.toString());
        }

        assertThat(new String(Files.readAllBytes(tagged), java.nio.charset.StandardCharsets.ISO_8859_1))
            .contains("/StructTreeRoot").contains("/MarkInfo");
    }

    @Test
    void aFileCanBeTaggedAndSavedWithTheStandardOutputName() throws Exception {
        Path outputFolder = Files.createDirectories(tempDir.resolve("tagged-output"));
        Path tagged = outputFolder.resolve("lorem_tagged.pdf");
        Config config = new Config();
        config.setOutputFolder(outputFolder.toString());

        try (TaggingResult result = AutoTagger.tagAndSave(TestPdfs.LOREM, config, null)) {
            assertThat(Files.exists(tagged)).isTrue();
            assertThat(result.getTagCounts()).containsEntry("Document", 1);
            assertThat(result.getTotalTagCount()).isPositive();
        }

        assertThat(Files.size(tagged)).isPositive();
    }

    @Test
    void thePrivateUseCodePointsAreRemoved() {
        assertThat(AutoTaggingProcessor.stripPuaCodePoints("ab󰀀c")).isEqualTo("abc");
        assertThat(AutoTaggingProcessor.stripPuaCodePoints(null)).isNull();
        assertThat(AutoTaggingProcessor.stripPuaCodePoints("")).isEmpty();
    }

    @Test
    void anAttributeGoesIntoTheAttributeObjectOfItsOwner() {
        COSObject element = COSDictionary.construct();

        AutoTaggingProcessor.addAttributeToStructElem(element, ASAtom.LIST, ASAtom.getASAtom("ListNumbering"),
            COSInteger.construct(3));
        AutoTaggingProcessor.addAttributeToStructElem(element, ASAtom.LIST, ASAtom.getASAtom("Other"),
            COSInteger.construct(4));

        COSObject attributes = element.getKey(ASAtom.A);
        assertThat(attributes.getKey(ASAtom.O).getName()).isEqualTo(ASAtom.LIST);
        assertThat(attributes.getKey(ASAtom.getASAtom("ListNumbering")).getInteger()).isEqualTo(3L);
        assertThat(attributes.getKey(ASAtom.getASAtom("Other")).getInteger()).isEqualTo(4L);
    }

    @Test
    void anEmptyIdMapWritesNoIdTree() {
        COSObject root = COSDictionary.construct();

        AutoTaggingProcessor.createIDTree(root, null, new TreeMap<COSString, COSObject>());

        assertThat(root.knownKey(ASAtom.ID_TREE)).isFalse();
    }

    /**
     * A producer can write a link twice in one place. Keyed by its box, the second replaced the
     * first, and the first kept a StructParent that pointed at nothing (PDF/UA-1 7.18.5-1). Each
     * now has its Link element.
     */
    @Test
    void twoLinksInOnePlaceEachHaveALinkElement() throws Exception {
        Path source = tempDir.resolve("links.pdf");
        Path tagged = tempDir.resolve("links-tagged.pdf");
        try (org.apache.pdfbox.pdmodel.PDDocument document = new org.apache.pdfbox.pdmodel.PDDocument()) {
            org.apache.pdfbox.pdmodel.PDPage page = new org.apache.pdfbox.pdmodel.PDPage();
            document.addPage(page);
            try (org.apache.pdfbox.pdmodel.PDPageContentStream content =
                     new org.apache.pdfbox.pdmodel.PDPageContentStream(document, page)) {
                content.beginText();
                content.setFont(new org.apache.pdfbox.pdmodel.font.PDType1Font(
                    org.apache.pdfbox.pdmodel.font.Standard14Fonts.FontName.HELVETICA), 12);
                content.newLineAtOffset(100, 700);
                content.showText("Contents of the report");
                content.newLineAtOffset(0, -40);
                content.showText("The first part of the body.");
                content.endText();
            }
            for (int i = 0; i < 2; i++) {
                org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink link =
                    new org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink();
                link.setRectangle(new org.apache.pdfbox.pdmodel.common.PDRectangle(98, 696, 140, 16));
                org.apache.pdfbox.pdmodel.interactive.action.PDActionURI uri =
                    new org.apache.pdfbox.pdmodel.interactive.action.PDActionURI();
                uri.setURI("https://example.org/contents");
                link.setAction(uri);
                page.getAnnotations().add(link);
            }
            document.save(source.toFile());
        }

        try (TaggingResult result = AutoTagger.tag(source.toString(), new Config(), null)) {
            result.saveTo(tagged.toString());
        }

        try (org.apache.pdfbox.pdmodel.PDDocument document =
                 org.apache.pdfbox.Loader.loadPDF(tagged.toFile())) {
            org.apache.pdfbox.pdmodel.common.PDNumberTreeNode parentTree =
                document.getDocumentCatalog().getStructureTreeRoot().getParentTree();
            java.util.List<String> types = new java.util.ArrayList<>();
            for (org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation annotation
                     : document.getPage(0).getAnnotations()) {
                Object value = parentTree.getValue(annotation.getStructParent());
                Object element = value instanceof org.apache.pdfbox.pdmodel.common.COSObjectable
                    ? ((org.apache.pdfbox.pdmodel.common.COSObjectable) value).getCOSObject() : null;
                types.add(element instanceof org.apache.pdfbox.cos.COSDictionary
                    ? ((org.apache.pdfbox.cos.COSDictionary) element).getNameAsString(org.apache.pdfbox.cos.COSName.S)
                    : String.valueOf(value));
            }
            assertThat(types).containsExactly("Link", "Link");
        }
    }

    /**
     * A table of contents read from the source's tags, each entry a TOCI over a Link, and the second
     * entry with subentries of its own. The text and the link of an entry go in a Reference: a TOCI
     * holds neither a Link nor content of its own (ISO 32005, Table 5). The subentries' TOC follows
     * the Reference in the TOCI, as a Reference holds no TOC.
     */
    @Test
    void aTableOfContentsEntryHoldsItsTextAndLinkInAReference() throws Exception {
        Path source = tempDir.resolve("toc.pdf");
        Path tagged = tempDir.resolve("toc-tagged.pdf");
        String[] entries = {"Introduction 1", "Methods 2", "Sampling 3"};
        try (PDDocument document = new PDDocument()) {
            PDPage page = new PDPage();
            document.addPage(page);
            PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                for (int i = 0; i < entries.length; i++) {
                    org.apache.pdfbox.cos.COSDictionary properties = new org.apache.pdfbox.cos.COSDictionary();
                    properties.setInt(COSName.MCID, i);
                    content.beginMarkedContent(COSName.getPDFName("Link"), PDPropertyList.create(properties));
                    content.beginText();
                    content.setFont(font, 12);
                    content.newLineAtOffset(100, 700 - 20 * i);
                    content.showText(entries[i]);
                    content.endText();
                    content.endMarkedContent();
                }
            }

            PDStructureTreeRoot root = new PDStructureTreeRoot();
            document.getDocumentCatalog().setStructureTreeRoot(root);
            PDMarkInfo markInfo = new PDMarkInfo();
            markInfo.setMarked(true);
            document.getDocumentCatalog().setMarkInfo(markInfo);
            PDStructureElement body = new PDStructureElement("Document", root);
            root.appendKid(body);
            PDStructureElement toc = new PDStructureElement("TOC", body);
            body.appendKid(toc);

            page.setStructParents(0);
            COSArray pageElements = new COSArray();
            Map<Integer, COSObjectable> parents = new HashMap<>();
            PDStructureElement tocOfEntry = toc;
            for (int i = 0; i < entries.length; i++) {
                if (i == 2) {
                    // The third entry is a subentry of the second.
                    PDStructureElement second = (PDStructureElement) toc.getKids().get(1);
                    tocOfEntry = new PDStructureElement("TOC", second);
                    second.appendKid(tocOfEntry);
                }
                PDStructureElement item = new PDStructureElement("TOCI", tocOfEntry);
                tocOfEntry.appendKid(item);
                PDStructureElement link = new PDStructureElement("Link", item);
                item.appendKid(link);
                link.setPage(page);
                org.apache.pdfbox.cos.COSDictionary properties = new org.apache.pdfbox.cos.COSDictionary();
                properties.setInt(COSName.MCID, i);
                link.appendKid(PDMarkedContent.create(COSName.getPDFName("Link"), properties));

                PDAnnotationLink annotation = new PDAnnotationLink();
                annotation.setRectangle(new PDRectangle(98, 696 - 20 * i, 120, 16));
                PDActionURI uri = new PDActionURI();
                uri.setURI("https://example.org/part-" + (i + 1));
                annotation.setAction(uri);
                annotation.setStructParent(1 + i);
                page.getAnnotations().add(annotation);
                PDObjectReference reference = new PDObjectReference();
                reference.setReferencedObject(annotation);
                link.appendKid(reference);

                pageElements.add(link);
                parents.put(1 + i, link);
            }
            parents.put(0, new PDParentTreeValue(pageElements));
            PDNumberTreeNode parentTree = new PDNumberTreeNode(PDParentTreeValue.class);
            parentTree.setNumbers(parents);
            root.setParentTree(parentTree);
            root.setParentTreeNextKey(1 + entries.length);
            document.save(source.toFile());
        }

        Config config = new Config();
        config.setUseStructTree(true);
        try (TaggingResult result = AutoTagger.tag(source.toString(), config, null)) {
            result.saveTo(tagged.toString());
        }

        try (PDDocument document = Loader.loadPDF(tagged.toFile())) {
            org.apache.pdfbox.cos.COSDictionary root = document.getDocumentCatalog().getStructureTreeRoot().getCOSObject();
            List<org.apache.pdfbox.cos.COSDictionary> items = new ArrayList<>();
            collect(root, "TOCI", items);
            assertThat(items).hasSize(entries.length);
            List<String> itemKids = new ArrayList<>();
            for (org.apache.pdfbox.cos.COSDictionary item : items) {
                for (COSBase kid : kids(item)) {
                    assertThat(kid).as("a TOCI kid is an element, not content")
                        .isInstanceOf(org.apache.pdfbox.cos.COSDictionary.class);
                    itemKids.add(((org.apache.pdfbox.cos.COSDictionary) kid).getNameAsString(COSName.S));
                }
            }
            assertThat(itemKids).containsExactly("Reference", "Reference", "TOC", "Reference");

            List<org.apache.pdfbox.cos.COSDictionary> references = new ArrayList<>();
            collect(root, "Reference", references);
            for (org.apache.pdfbox.cos.COSDictionary reference : references) {
                List<org.apache.pdfbox.cos.COSDictionary> tocs = new ArrayList<>();
                collect(reference, "TOC", tocs);
                assertThat(tocs).as("a Reference holds no TOC").isEmpty();
            }
            List<org.apache.pdfbox.cos.COSDictionary> links = new ArrayList<>();
            collect(root, "Link", links);
            List<String> linkParents = new ArrayList<>();
            for (org.apache.pdfbox.cos.COSDictionary link : links) {
                linkParents.add(((org.apache.pdfbox.cos.COSDictionary) link.getDictionaryObject(COSName.P))
                    .getNameAsString(COSName.S));
            }
            assertThat(linkParents).containsExactly("Reference", "Reference", "Reference");
        }
    }

    /**
     * A text box inside a text box is a Div: an Aside holds no Aside (ISO 32005, Table 5). The
     * outer box under the Document stays an Aside.
     */
    @Test
    void aTextBoxInsideATextBoxIsADiv() throws Exception {
        Path source = tempDir.resolve("boxes.pdf");
        Path tagged = tempDir.resolve("boxes-tagged.pdf");
        String[] words = {"Language", "Korean", "English"};
        try (PDDocument document = new PDDocument()) {
            PDPage page = new PDPage();
            document.addPage(page);
            PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                content.beginText();
                content.setFont(font, 12);
                content.newLineAtOffset(72, 740);
                content.showText("The body of the page comes before the box.");
                content.endText();
                content.addRect(60, 420, 480, 260);
                content.stroke();
                for (int i = 0; i < words.length; i++) {
                    float y = 620 - 70 * i;
                    content.addRect(80, y - 10, 440, 40);
                    content.stroke();
                    content.beginText();
                    content.setFont(font, 12);
                    content.newLineAtOffset(100, y + 5);
                    content.showText(words[i] + " in its own box");
                    content.endText();
                }
            }
            document.save(source.toFile());
        }

        try (TaggingResult result = AutoTagger.tag(source.toString(), new Config(), 2.0F)) {
            result.saveTo(tagged.toString());
        }

        try (PDDocument document = Loader.loadPDF(tagged.toFile())) {
            org.apache.pdfbox.cos.COSDictionary root = document.getDocumentCatalog().getStructureTreeRoot().getCOSObject();
            List<org.apache.pdfbox.cos.COSDictionary> asides = new ArrayList<>();
            collect(root, "Aside", asides);
            assertThat(asides).as("the outer box").hasSize(1);
            List<org.apache.pdfbox.cos.COSDictionary> nested = new ArrayList<>();
            collect(asides.get(0), "Aside", nested);
            assertThat(nested).as("an Aside holds no Aside").isEmpty();
            List<org.apache.pdfbox.cos.COSDictionary> divs = new ArrayList<>();
            collect(asides.get(0), "Div", divs);
            assertThat(divs).as("the inner boxes").hasSize(words.length);
        }
    }

    /**
     * A text box in a table cell is a Div, as a TD holds no Aside (ISO 32005, Table 5).
     */
    @Test
    void aTextBoxInATableCellIsADiv() throws Exception {
        Path source = tempDir.resolve("cell-box.pdf");
        Path tagged = tempDir.resolve("cell-box-tagged.pdf");
        try (PDDocument document = new PDDocument()) {
            PDPage page = new PDPage();
            document.addPage(page);
            PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            float[] xs = {60, 300, 540};
            float[] ys = {700, 560, 420};
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                for (float x : xs) {
                    content.moveTo(x, ys[0]);
                    content.lineTo(x, ys[2]);
                }
                for (float y : ys) {
                    content.moveTo(xs[0], y);
                    content.lineTo(xs[2], y);
                }
                content.stroke();
                content.addRect(80, 590, 200, 80);
                content.stroke();
                String[] cells = {"Boxed note in the first cell", "Second cell", "Third cell", "Fourth cell"};
                float[][] at = {{100, 625}, {320, 625}, {80, 485}, {320, 485}};
                for (int i = 0; i < cells.length; i++) {
                    content.beginText();
                    content.setFont(font, 12);
                    content.newLineAtOffset(at[i][0], at[i][1]);
                    content.showText(cells[i]);
                    content.endText();
                }
            }
            document.save(source.toFile());
        }

        try (TaggingResult result = AutoTagger.tag(source.toString(), new Config(), 2.0F)) {
            result.saveTo(tagged.toString());
        }

        try (PDDocument document = Loader.loadPDF(tagged.toFile())) {
            org.apache.pdfbox.cos.COSDictionary root = document.getDocumentCatalog().getStructureTreeRoot().getCOSObject();
            List<org.apache.pdfbox.cos.COSDictionary> cells = new ArrayList<>();
            collect(root, "TD", cells);
            collect(root, "TH", cells);
            assertThat(cells).as("the table cells").isNotEmpty();
            List<String> boxParents = new ArrayList<>();
            for (String type : new String[] {"Aside", "Div"}) {
                List<org.apache.pdfbox.cos.COSDictionary> boxes = new ArrayList<>();
                collect(root, type, boxes);
                for (org.apache.pdfbox.cos.COSDictionary box : boxes) {
                    boxParents.add(((org.apache.pdfbox.cos.COSDictionary) box.getDictionaryObject(COSName.P))
                        .getNameAsString(COSName.S) + ">" + type);
                }
            }
            assertThat(boxParents).as("the box in the cell").containsAnyOf("TD>Div", "TH>Div")
                .doesNotContain("TD>Aside", "TH>Aside");
        }
    }

    private static List<COSBase> kids(org.apache.pdfbox.cos.COSDictionary element) {
        COSBase k = element.getDictionaryObject(COSName.K);
        List<COSBase> kids = new ArrayList<>();
        if (k instanceof COSArray) {
            for (COSBase kid : (COSArray) k) {
                kids.add(kid instanceof org.apache.pdfbox.cos.COSObject ? ((org.apache.pdfbox.cos.COSObject) kid).getObject() : kid);
            }
        } else if (k != null) {
            kids.add(k);
        }
        return kids;
    }

    private static void collect(org.apache.pdfbox.cos.COSDictionary element, String type, List<org.apache.pdfbox.cos.COSDictionary> found) {
        for (COSBase kid : kids(element)) {
            if (kid instanceof org.apache.pdfbox.cos.COSDictionary && !COSName.OBJR.equals(((org.apache.pdfbox.cos.COSDictionary) kid).getCOSName(COSName.TYPE))
                    && !COSName.getPDFName("MCR").equals(((org.apache.pdfbox.cos.COSDictionary) kid).getCOSName(COSName.TYPE))) {
                org.apache.pdfbox.cos.COSDictionary child = (org.apache.pdfbox.cos.COSDictionary) kid;
                if (type.equals(child.getNameAsString(COSName.S))) {
                    found.add(child);
                }
                collect(child, type, found);
            }
        }
    }
}
