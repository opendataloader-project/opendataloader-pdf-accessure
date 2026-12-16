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
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.documentinterchange.markedcontent.PDPropertyList;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.interactive.action.PDActionURI;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink;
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

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * An element whose content is on two pages, as a paragraph of a document's own structure tree that runs onto the
 * next page: each page's content is marked in that page's stream and referred to with that page (ISO 32000-1
 * 14.7.4.2), and the parent tree of each page names the element (14.7.4.4).
 */
class CrossPageElementTest {

    private static final Pattern MCID = Pattern.compile("/MCID\\s+(\\d+)");
    private static final COSName MCR = COSName.getPDFName("MCR");

    @TempDir
    Path tempDir;

    /** How the second page draws the paragraph's last line. */
    enum NextPage {
        TEXT,
        /** Under a link annotation the structure tree does not have. */
        LINKED_TEXT,
        /** In a form XObject, its marked content referred to with /Stm. */
        TEXT_IN_FORM,
        /**
         * In a style other than the first page's bold one, as two adjacent strings the tagger merges into one
         * marked content, a space in a smaller size and a last string.
         */
        STYLES
    }

    @Test
    void aParagraphOfTheStructureTreeThatRunsOntoTheNextPageIsMarkedOnEachPage() throws Exception {
        Path tagged = tagWithStructTree(writeParagraphOverTwoPages(tempDir.resolve("p.pdf"), NextPage.TEXT));

        try (PDDocument document = Loader.loadPDF(tagged.toFile())) {
            assertEveryMarkedContentIsReferredToFromItsPage(document);
            assertThat(markedContent(document.getPage(1))).as("the second page's text is marked").isNotEmpty();
            assertThat(referencesNamingAnotherPage(document)).as("the paragraph names the second page").isNotEmpty();
        }
    }

    @Test
    void aLinkOnTheNextPageOfTheParagraphIsAnElementOfThatPage() throws Exception {
        Path tagged = tagWithStructTree(writeParagraphOverTwoPages(tempDir.resolve("link.pdf"), NextPage.LINKED_TEXT));

        try (PDDocument document = Loader.loadPDF(tagged.toFile())) {
            assertEveryMarkedContentIsReferredToFromItsPage(document);
            PDAnnotationLink link = (PDAnnotationLink) document.getPage(1).getAnnotations().get(0);
            COSDictionary linkElement = parentOfAnnotation(document, link.getCOSObject());
            assertThat(linkElement.getNameAsString(COSName.S)).isEqualTo("Link");
            assertThat(linkElement.getDictionaryObject(COSName.PG)).as("the Link is of the page of its annotation")
                .isSameAs(document.getPage(1).getCOSObject());
        }
    }

    @Test
    void aFormOnTheNextPageOfTheParagraphIsReferredToWithThatPage() throws Exception {
        Path tagged = tagWithStructTree(writeParagraphOverTwoPages(tempDir.resolve("form.pdf"), NextPage.TEXT_IN_FORM));

        try (PDDocument document = Loader.loadPDF(tagged.toFile())) {
            assertEveryMarkedContentIsReferredToFromItsPage(document);
            List<COSDictionary> ofForm = new ArrayList<>();
            for (COSDictionary reference : referencesNamingAnotherPage(document)) {
                if (reference.getDictionaryObject(COSName.getPDFName("Stm")) != null) {
                    ofForm.add(reference);
                }
            }
            assertThat(ofForm).as("the form's text is referred to with its stream").hasSize(1);
            assertThat(ofForm.get(0).getDictionaryObject(COSName.PG)).as("and with the page that draws the form")
                .isSameAs(document.getPage(1).getCOSObject());
        }
    }

    @Test
    void adjacentStringsMergedOnTheNextPageStayReferredToFromThatPage() throws Exception {
        Path tagged = tagWithStructTree(writeParagraphOverTwoPages(tempDir.resolve("styles.pdf"), NextPage.STYLES));

        try (PDDocument document = Loader.loadPDF(tagged.toFile())) {
            assertEveryMarkedContentIsReferredToFromItsPage(document);
        }
    }

    @Test
    void textDrawnAsGraphicsOnTwoPagesIsMarkedOnEachPage() throws Exception {
        Path pdf = writeOutlinedLetterOnTwoPages(tempDir.resolve("drawn.pdf"));
        Path tagged = tempDir.resolve("drawn-tagged.pdf");
        try (ExtractionResult extraction = DocumentProcessor.extractContents(pdf.toString(), new Config())) {
            SemanticParagraph paragraph = new SemanticParagraph();
            for (int page = 0; page < 2; page++) {
                BoundingBox box = new BoundingBox(page, 98, 498, 117, 522);
                DrawnTextChunk drawn = new DrawnTextChunk(box, page == 0 ? "A" : "B");
                drawn.getStreamInfos().addAll(new PagePaints(page).takeInside(box, 5.0));
                assertThat(drawn.getStreamInfos()).as("the letter of page %d", page).hasSize(1);
                paragraph.add(new TextLine(drawn));
            }
            extraction.getContents().get(0).add(paragraph);
            try (TaggingResult result = AutoTagger.tag(extraction, null)) {
                result.saveTo(tagged.toString());
            }
        }

        try (PDDocument document = Loader.loadPDF(tagged.toFile())) {
            assertEveryMarkedContentIsReferredToFromItsPage(document);
            assertThat(markedContent(document.getPage(0))).hasSize(1);
            assertThat(markedContent(document.getPage(1))).hasSize(1);
        }
    }

    private Path tagWithStructTree(Path source) throws Exception {
        Path tagged = tempDir.resolve("tagged-" + source.getFileName());
        Config config = new Config();
        config.setUseStructTree(true);
        try (TaggingResult result = AutoTagger.tag(source.toString(), config, null)) {
            result.saveTo(tagged.toString());
        }
        return tagged;
    }

    /**
     * A P element whose first line is on the first page and whose last line is on the second; the first page also
     * fills a rectangle, an operator with no operands, after its text.
     */
    private static Path writeParagraphOverTwoPages(Path file, NextPage nextPage) throws Exception {
        try (PDDocument document = new PDDocument()) {
            PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            PDPage[] pages = {new PDPage(PDRectangle.LETTER), new PDPage(PDRectangle.LETTER)};
            PDFormXObject form = null;
            String[] lines = {"The first line of a paragraph that runs", "onto the next page and ends there."};
            for (int i = 0; i < 2; i++) {
                document.addPage(pages[i]);
                try (PDPageContentStream content = new PDPageContentStream(document, pages[i])) {
                    if (i == 1) {
                        content.addRect(300, 300, 50, 50);
                        content.fillEvenOdd();
                    }
                    if (i == 1 && nextPage == NextPage.TEXT_IN_FORM) {
                        form = new PDFormXObject(document);
                        form.setBBox(PDRectangle.LETTER);
                        form.getCOSObject().setInt(COSName.STRUCT_PARENTS, 2);
                        PDResources resources = new PDResources();
                        COSName fontName = resources.add(font);
                        form.setResources(resources);
                        try (OutputStream out = form.getContentStream().createOutputStream()) {
                            out.write(("/P <</MCID 0>> BDC BT /" + fontName.getName() + " 12 Tf 72 700 Td ("
                                + lines[i] + ") Tj ET EMC").getBytes(StandardCharsets.US_ASCII));
                        }
                        content.drawForm(form);
                    } else if (nextPage == NextPage.STYLES) {
                        PDType1Font bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
                        COSDictionary properties = new COSDictionary();
                        properties.setInt(COSName.MCID, 0);
                        content.beginMarkedContent(COSName.P, PDPropertyList.create(properties));
                        content.beginText();
                        content.newLineAtOffset(72, i == 0 ? 80 : 700);
                        if (i == 0) {
                            content.setFont(bold, 12);
                            content.showText(lines[i]);
                        } else {
                            content.setFont(font, 12);
                            content.showText("onto the next");
                            content.showText(" page and");
                            content.setFont(font, 9);
                            content.showText(" ");
                            content.setFont(font, 12);
                            content.showText("ends there.");
                        }
                        content.endText();
                        content.endMarkedContent();
                    } else {
                        drawLine(content, font, i == 0 ? 80 : 700, lines[i]);
                    }
                    if (i == 0) {
                        content.addRect(300, 300, 50, 50);
                        content.fillEvenOdd();
                    }
                }
                pages[i].getCOSObject().setInt(COSName.STRUCT_PARENTS, i);
            }
            if (nextPage == NextPage.LINKED_TEXT) {
                PDAnnotationLink annotation = new PDAnnotationLink();
                annotation.setRectangle(new PDRectangle(70, 696, 200, 16));
                PDActionURI uri = new PDActionURI();
                uri.setURI("https://example.org/");
                annotation.setAction(uri);
                pages[1].getAnnotations().add(annotation);
            }

            COSDictionary root = new COSDictionary();
            root.setItem(COSName.TYPE, COSName.STRUCT_TREE_ROOT);
            COSDictionary body = element("Document", root, null);
            COSDictionary paragraph = element("P", body, pages[0].getCOSObject());
            COSDictionary reference = new COSDictionary();
            reference.setItem(COSName.TYPE, MCR);
            reference.setItem(COSName.PG, pages[1].getCOSObject());
            reference.setInt(COSName.MCID, 0);
            if (form != null) {
                reference.setItem(COSName.getPDFName("Stm"), form.getCOSObject());
            }
            COSArray kids = new COSArray();
            kids.add(COSInteger.get(0));
            kids.add(reference);
            paragraph.setItem(COSName.K, kids);
            body.setItem(COSName.K, paragraph);
            root.setItem(COSName.K, body);

            COSArray nums = new COSArray();
            for (int i = 0; i < 3; i++) {
                COSArray ofStream = new COSArray();
                ofStream.add(paragraph);
                nums.add(COSInteger.get(i));
                nums.add(ofStream);
            }
            COSDictionary parentTree = new COSDictionary();
            parentTree.setItem(COSName.NUMS, nums);
            root.setItem(COSName.PARENT_TREE, parentTree);
            root.setInt(COSName.PARENT_TREE_NEXT_KEY, 3);
            document.getDocumentCatalog().getCOSObject().setItem(COSName.STRUCT_TREE_ROOT, root);
            COSDictionary markInfo = new COSDictionary();
            markInfo.setBoolean(COSName.getPDFName("Marked"), true);
            document.getDocumentCatalog().getCOSObject().setItem(COSName.MARK_INFO, markInfo);
            document.save(file.toFile());
        }
        return file;
    }

    private static void drawLine(PDPageContentStream content, PDType1Font font, float y, String line)
            throws Exception {
        COSDictionary properties = new COSDictionary();
        properties.setInt(COSName.MCID, 0);
        content.beginMarkedContent(COSName.P, PDPropertyList.create(properties));
        content.beginText();
        content.setFont(font, 12);
        content.newLineAtOffset(72, y);
        content.showText(line);
        content.endText();
        content.endMarkedContent();
    }

    private static COSDictionary element(String type, COSDictionary parent, COSDictionary page) {
        COSDictionary element = new COSDictionary();
        element.setItem(COSName.TYPE, COSName.getPDFName("StructElem"));
        element.setName(COSName.S, type);
        element.setItem(COSName.P, parent);
        if (page != null) {
            element.setItem(COSName.PG, page);
        }
        return element;
    }

    /** A letter on each of two pages, a filled triangle, and no text operator. */
    private static Path writeOutlinedLetterOnTwoPages(Path file) throws Exception {
        try (PDDocument document = new PDDocument()) {
            for (int i = 0; i < 2; i++) {
                PDPage page = new PDPage(PDRectangle.LETTER);
                document.addPage(page);
                try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                    if (i == 1) {
                        content.addRect(300, 300, 50, 50);
                        content.stroke();
                    }
                    content.moveTo(100, 500);
                    content.lineTo(115, 500);
                    content.lineTo(107, 520);
                    content.closePath();
                    content.fill();
                }
            }
            document.save(file.toFile());
        }
        return file;
    }

    /**
     * Each MCID of a page's content is referred to by one element, through an integer of an element of that page
     * or a marked-content reference naming it, and the page's parent tree entry names that element.
     */
    private static void assertEveryMarkedContentIsReferredToFromItsPage(PDDocument document) throws Exception {
        Map<COSDictionary, Map<Integer, List<COSDictionary>>> references = new IdentityHashMap<>();
        COSDictionary root = document.getDocumentCatalog().getStructureTreeRoot().getCOSObject();
        collectReferences(root, references);
        Map<Integer, COSArray> parentTree = new java.util.HashMap<>();
        flattenNumberTree((COSDictionary) root.getDictionaryObject(COSName.PARENT_TREE), parentTree);

        for (int i = 0; i < document.getNumberOfPages(); i++) {
            PDPage page = document.getPage(i);
            Map<Integer, List<COSDictionary>> ofPage = references.getOrDefault(page.getCOSObject(), Map.of());
            List<Integer> content = markedContent(page);
            assertThat(ofPage.keySet()).as("the MCIDs page %d is referred to with", i)
                .containsExactlyInAnyOrderElementsOf(content);
            COSArray parents = parentTree.get(page.getStructParents());
            for (int mcid : content) {
                assertThat(ofPage.get(mcid)).as("the elements of MCID %d of page %d", mcid, i).hasSize(1);
                assertThat(parents).as("the parent tree entry of page %d", i).isNotNull();
                assertThat(resolve(parents.get(mcid))).as("the parent of MCID %d of page %d", mcid, i)
                    .isSameAs(ofPage.get(mcid).get(0));
            }
        }
    }

    private static void collectReferences(COSDictionary element,
                                          Map<COSDictionary, Map<Integer, List<COSDictionary>>> references) {
        COSBase k = element.getDictionaryObject(COSName.K);
        List<COSBase> kids = new ArrayList<>();
        if (k instanceof COSArray) {
            for (COSBase kid : (COSArray) k) {
                kids.add(resolve(kid));
            }
        } else if (k != null) {
            kids.add(resolve(k));
        }
        COSBase elementPage = element.getDictionaryObject(COSName.PG);
        for (COSBase kid : kids) {
            if (kid instanceof COSInteger) {
                assertThat(elementPage).as("an integer MCID of %s names its element's page",
                    element.getNameAsString(COSName.S)).isInstanceOf(COSDictionary.class);
                add(references, (COSDictionary) elementPage, ((COSInteger) kid).intValue(), element);
            } else if (kid instanceof COSDictionary) {
                COSDictionary dictionary = (COSDictionary) kid;
                if (MCR.equals(dictionary.getCOSName(COSName.TYPE))) {
                    if (dictionary.getDictionaryObject(COSName.getPDFName("Stm")) == null) {
                        COSBase page = dictionary.containsKey(COSName.PG)
                            ? dictionary.getDictionaryObject(COSName.PG) : elementPage;
                        add(references, (COSDictionary) page, dictionary.getInt(COSName.MCID), element);
                    }
                } else if (!COSName.OBJR.equals(dictionary.getCOSName(COSName.TYPE))) {
                    collectReferences(dictionary, references);
                }
            }
        }
    }

    private static void add(Map<COSDictionary, Map<Integer, List<COSDictionary>>> references, COSDictionary page,
                            int mcid, COSDictionary element) {
        references.computeIfAbsent(page, p -> new java.util.HashMap<>())
            .computeIfAbsent(mcid, m -> new ArrayList<>()).add(element);
    }

    private static List<COSDictionary> referencesNamingAnotherPage(PDDocument document) {
        List<COSDictionary> found = new ArrayList<>();
        collectNamingAnotherPage(document.getDocumentCatalog().getStructureTreeRoot().getCOSObject(), found);
        return found;
    }

    private static void collectNamingAnotherPage(COSDictionary element, List<COSDictionary> found) {
        COSBase k = element.getDictionaryObject(COSName.K);
        COSArray kids = k instanceof COSArray ? (COSArray) k : new COSArray();
        if (!(k instanceof COSArray) && k != null) {
            kids.add(k);
        }
        for (COSBase kid : kids) {
            COSBase resolved = resolve(kid);
            if (resolved instanceof COSDictionary) {
                COSDictionary dictionary = (COSDictionary) resolved;
                if (MCR.equals(dictionary.getCOSName(COSName.TYPE))) {
                    if (dictionary.getDictionaryObject(COSName.PG) != element.getDictionaryObject(COSName.PG)) {
                        found.add(dictionary);
                    }
                } else if (!COSName.OBJR.equals(dictionary.getCOSName(COSName.TYPE))) {
                    collectNamingAnotherPage(dictionary, found);
                }
            }
        }
    }

    private static COSDictionary parentOfAnnotation(PDDocument document, COSDictionary annotation) {
        Map<Integer, COSArray> unused = new java.util.HashMap<>();
        Map<Integer, COSBase> parents = new java.util.HashMap<>();
        COSDictionary root = document.getDocumentCatalog().getStructureTreeRoot().getCOSObject();
        flattenNumberTree((COSDictionary) root.getDictionaryObject(COSName.PARENT_TREE), unused, parents);
        COSBase parent = parents.get(annotation.getInt(COSName.STRUCT_PARENT));
        assertThat(parent).as("the parent tree names the annotation's element").isInstanceOf(COSDictionary.class);
        return (COSDictionary) parent;
    }

    private static void flattenNumberTree(COSDictionary node, Map<Integer, COSArray> arrays) {
        flattenNumberTree(node, arrays, new java.util.HashMap<>());
    }

    private static void flattenNumberTree(COSDictionary node, Map<Integer, COSArray> arrays,
                                          Map<Integer, COSBase> others) {
        COSBase nums = node.getDictionaryObject(COSName.NUMS);
        if (nums instanceof COSArray) {
            COSArray array = (COSArray) nums;
            for (int i = 0; i + 1 < array.size(); i += 2) {
                int key = ((COSInteger) resolve(array.get(i))).intValue();
                COSBase value = resolve(array.get(i + 1));
                if (value instanceof COSArray) {
                    arrays.put(key, (COSArray) value);
                } else {
                    others.put(key, value);
                }
            }
        }
        COSBase kids = node.getDictionaryObject(COSName.KIDS);
        if (kids instanceof COSArray) {
            for (COSBase kid : (COSArray) kids) {
                flattenNumberTree((COSDictionary) resolve(kid), arrays, others);
            }
        }
    }

    private static List<Integer> markedContent(PDPage page) throws Exception {
        String content;
        try (InputStream stream = page.getContents()) {
            content = new String(stream.readAllBytes(), StandardCharsets.ISO_8859_1);
        }
        List<Integer> mcids = new ArrayList<>();
        Matcher matcher = MCID.matcher(content);
        while (matcher.find()) {
            mcids.add(Integer.parseInt(matcher.group(1)));
        }
        return mcids;
    }

    private static COSBase resolve(COSBase base) {
        return base instanceof COSObject ? ((COSObject) base).getObject() : base;
    }
}
