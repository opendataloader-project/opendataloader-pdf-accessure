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
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.documentinterchange.markedcontent.PDMarkedContent;
import org.apache.pdfbox.pdmodel.interactive.action.PDActionURI;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.text.PDFMarkedContentExtractor;
import org.apache.pdfbox.text.TextPosition;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.opendataloader.pdf.api.Config;
import org.opendataloader.pdf.processors.DocumentProcessor;
import org.opendataloader.pdf.processors.ExtractionResult;
import org.verapdf.wcag.algorithms.entities.IObject;
import org.verapdf.wcag.algorithms.entities.SemanticParagraph;
import org.verapdf.wcag.algorithms.entities.content.TextLine;
import org.verapdf.wcag.algorithms.entities.lists.ListItem;
import org.verapdf.wcag.algorithms.entities.lists.PDFList;

import java.awt.Color;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The text an element holds itself goes in Spans, one for each run of one style, when it has more than one style or
 * the element has child elements that hold text; text of one style is left as it is.
 */
class StyledTextSpanTest {

    @TempDir
    Path tempDir;

    @Test
    void wordsOfAnotherColourPutEachRunInASpanInReadingOrder() throws Exception {
        Path tagged = tag("colour", new Run("Words in black come first, then ", Color.BLACK),
            new Run("words in red", Color.RED), new Run(", then black again to the end.", Color.BLACK));

        Element p = onlyElementHolding(tagged, "words in red");
        // The paragraph holds no text itself: a Span for each run of one style, in reading order
        assertThat(p.kinds).containsExactly("Span", "Span", "Span");
        assertThat(p.ownText).isEmpty();
        assertThat(p.spans).hasSize(3);
        assertThat(p.spans.get(0)).startsWith("Words in black come first");
        assertThat(p.spans.get(1)).isEqualTo("words in red");
        assertThat(p.spans.get(2)).contains("black again");
    }

    @Test
    void twoRunsOfTwoStylesSideBySideGetASpanEach() throws Exception {
        Path tagged = tag("two-colours", new Run("Plain words first, then ", Color.BLACK),
            new Run("red words", Color.RED), new Run("blue words", Color.BLUE),
            new Run(" and plain words to the end of it.", Color.BLACK));

        Element p = onlyElementHolding(tagged, "red words");
        assertThat(p.spans).hasSize(4);
        assertThat(p.spans.subList(1, 3)).containsExactly("red words", "blue words");
    }

    @Test
    void theTextOfAListItemBodyAboveAParagraphGoesInASpan() throws Exception {
        Path source = tempDir.resolve("list.pdf");
        try (PDDocument document = new PDDocument()) {
            PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                content.beginText();
                content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD), 12);
                content.newLineAtOffset(72, 700);
                content.showText("The first line of the item");
                content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 10);
                content.newLineAtOffset(0, -100);
                content.showText("A paragraph under the item, with many more words than the first line has.");
                content.endText();
            }
            document.save(source.toFile());
        }
        Path tagged = tempDir.resolve("list-tagged.pdf");
        try (ExtractionResult extraction = DocumentProcessor.extractContents(source.toString(), new Config())) {
            List<IObject> contents = extraction.getContents().get(0);
            SemanticParagraph first = paragraphHolding(contents, "first line");
            SemanticParagraph under = paragraphHolding(contents, "paragraph under");
            // The first line is the body of a list item, and the paragraph under it the item's contents
            ListItem item = new ListItem(first.getBoundingBox(), null);
            for (TextLine line : first.getFirstColumn().getLines()) {
                item.add(line);
            }
            item.getContents().add(under);
            PDFList list = new PDFList();
            list.add(item);
            int at = contents.indexOf(first);
            contents.remove(under);
            contents.set(at, list);
            try (TaggingResult result = AutoTagger.tag(extraction, null)) {
                result.saveTo(tagged.toString());
            }
        }

        Element body = onlyElementOfType(tagged, "LBody");
        assertThat(body.kinds).containsExactly("Span", "P");
        assertThat(body.spans).containsExactly("The first line of the item");
    }

    @Test
    void aLabelBeforeALinkOfAnotherColourGoesInASpan() throws Exception {
        Path tagged = tagWithLink("label", 1, new Run("Website: ", Color.BLACK),
            new Run("www.example.org/a-long-address", Color.BLUE));

        Element p = onlyElementHolding(tagged, "Website");
        // The link's text is the longer, and the paragraph's own text still goes in a Span
        assertThat(p.kinds).containsExactly("Span", "Link");
        assertThat(p.ownText).isEmpty();
        assertThat(p.spans).containsExactly("Website: ");
    }

    @Test
    void aLinkOverTextOfTwoStylesHasASpanForEach() throws Exception {
        Path tagged = tagWithLink("link", 1, new Run("See the page at ", Color.BLACK),
            new Run("www.example.org", Color.BLUE), new Run(".", Color.BLACK));

        Element link = onlyElementOfType(tagged, "Link");
        assertThat(link.kinds).containsExactly("Span", "Span");
        assertThat(link.spans).containsExactly("www.example.org", ".");
    }

    @Test
    void textOfOneStyleHasNoSpan() throws Exception {
        Path tagged = tag("plain", new Run("Every word of this line is in black, ", Color.BLACK),
            new Run("as is every word of this part of it.", Color.BLACK));

        Element p = onlyElementHolding(tagged, "Every word");
        assertThat(p.kinds).doesNotContain("Span");
    }

    private static final class Run {
        final String text;
        final Color color;

        Run(String text, Color color) {
            this.text = text;
            this.color = color;
        }
    }

    /** One line of Helvetica 12 whose runs are shown one after another, each in its colour. */
    private Path tag(String name, Run... runs) throws Exception {
        Path source = tempDir.resolve(name + ".pdf");
        Path tagged = tempDir.resolve(name + "-tagged.pdf");
        try (PDDocument document = new PDDocument()) {
            PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                content.beginText();
                content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                content.newLineAtOffset(72, 700);
                for (Run run : runs) {
                    content.setNonStrokingColor(run.color);
                    content.showText(run.text);
                }
                content.endText();
            }
            document.save(source.toFile());
        }
        try (TaggingResult result = AutoTagger.tag(source.toString(), new Config(), null)) {
            result.saveTo(tagged.toString());
        }
        return tagged;
    }

    /**
     * {@link #tag} with a link annotation over the runs from {@code linkFrom} to the last, a little wider than they
     * are, as a producer draws one over a URL and the full stop after it.
     */
    private Path tagWithLink(String name, int linkFrom, Run... runs) throws Exception {
        Path source = tempDir.resolve(name + ".pdf");
        Path tagged = tempDir.resolve(name + "-tagged.pdf");
        PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
        try (PDDocument document = new PDDocument()) {
            PDPage page = new PDPage();
            document.addPage(page);
            float x = 72;
            float linkLeft = 0;
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                content.beginText();
                content.setFont(font, 12);
                content.newLineAtOffset(72, 700);
                for (int i = 0; i < runs.length; i++) {
                    if (i == linkFrom) {
                        linkLeft = x;
                    }
                    content.setNonStrokingColor(runs[i].color);
                    content.showText(runs[i].text);
                    x += font.getStringWidth(runs[i].text) / 1000 * 12;
                }
                content.endText();
            }
            PDAnnotationLink link = new PDAnnotationLink();
            link.setRectangle(new PDRectangle(linkLeft - 1, 697, x - linkLeft + 2, 14));
            PDActionURI uri = new PDActionURI();
            uri.setURI("https://www.example.org/");
            link.setAction(uri);
            page.getAnnotations().add(link);
            document.save(source.toFile());
        }
        try (TaggingResult result = AutoTagger.tag(source.toString(), new Config(), null)) {
            result.saveTo(tagged.toString());
        }
        return tagged;
    }

    /** An element of the tagged file: its kids by kind, its own text, and the text of each Span under it. */
    private static final class Element {
        final List<String> kinds;
        final String ownText;
        final List<String> spans;

        Element(List<String> kinds, String ownText, List<String> spans) {
            this.kinds = kinds;
            this.ownText = ownText;
            this.spans = spans;
        }
    }

    private static Element onlyElementHolding(Path tagged, String text) throws Exception {
        try (PDDocument document = Loader.loadPDF(tagged.toFile())) {
            Map<Integer, String> textOfMcid = textOfMcids(document);
            List<COSDictionary> elements = new ArrayList<>();
            collect(document.getDocumentCatalog().getStructureTreeRoot().getCOSObject(), elements);
            List<Element> holding = new ArrayList<>();
            for (COSDictionary element : elements) {
                Element read = read(element, textOfMcid);
                if (!"Span".equals(element.getNameAsString(COSName.S))
                        && (read.ownText + String.join("", read.spans)).contains(text)) {
                    holding.add(read);
                }
            }
            assertThat(holding).hasSize(1);
            return holding.get(0);
        }
    }

    private static SemanticParagraph paragraphHolding(List<IObject> contents, String text) {
        for (IObject content : contents) {
            if (content instanceof SemanticParagraph && ((SemanticParagraph) content).getValue().contains(text)) {
                return (SemanticParagraph) content;
            }
        }
        throw new AssertionError("no paragraph holds " + text);
    }

    private static Element onlyElementOfType(Path tagged, String type) throws Exception {
        try (PDDocument document = Loader.loadPDF(tagged.toFile())) {
            Map<Integer, String> textOfMcid = textOfMcids(document);
            List<COSDictionary> elements = new ArrayList<>();
            collect(document.getDocumentCatalog().getStructureTreeRoot().getCOSObject(), elements);
            List<Element> found = new ArrayList<>();
            for (COSDictionary element : elements) {
                if (type.equals(element.getNameAsString(COSName.S))) {
                    found.add(read(element, textOfMcid));
                }
            }
            assertThat(found).hasSize(1);
            return found.get(0);
        }
    }

    private static Element read(COSDictionary element, Map<Integer, String> textOfMcid) {
        List<String> kinds = new ArrayList<>();
        StringBuilder own = new StringBuilder();
        List<String> spans = new ArrayList<>();
        for (COSBase kid : kids(element)) {
            if (kid instanceof COSInteger) {
                kinds.add("MCID");
                own.append(textOfMcid.getOrDefault(((COSInteger) kid).intValue(), ""));
            } else if (kid instanceof COSDictionary && ((COSDictionary) kid).containsKey(COSName.S)) {
                COSDictionary child = (COSDictionary) kid;
                String type = child.getNameAsString(COSName.S);
                kinds.add(type);
                if ("Span".equals(type)) {
                    StringBuilder spanText = new StringBuilder();
                    for (COSBase spanKid : kids(child)) {
                        if (spanKid instanceof COSInteger) {
                            spanText.append(textOfMcid.getOrDefault(((COSInteger) spanKid).intValue(), ""));
                        }
                    }
                    spans.add(spanText.toString());
                }
            }
        }
        // Collapse the runs of kinds, as a run of text may be in more than one marked-content sequence.
        List<String> collapsed = new ArrayList<>();
        for (String kind : kinds) {
            if (!(kind.equals("MCID") && !collapsed.isEmpty() && collapsed.get(collapsed.size() - 1).equals("MCID"))) {
                collapsed.add(kind);
            }
        }
        return new Element(collapsed, own.toString(), spans);
    }

    private static Map<Integer, String> textOfMcids(PDDocument document) throws Exception {
        PDFMarkedContentExtractor extractor = new PDFMarkedContentExtractor();
        extractor.processPage(document.getPage(0));
        Map<Integer, String> text = new HashMap<>();
        for (PDMarkedContent marked : extractor.getMarkedContents()) {
            if (marked.getMCID() >= 0) {
                StringBuilder s = new StringBuilder();
                for (Object content : marked.getContents()) {
                    if (content instanceof TextPosition) {
                        s.append(((TextPosition) content).getUnicode());
                    }
                }
                text.merge(marked.getMCID(), s.toString(), String::concat);
            }
        }
        return text;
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

    private static void collect(COSDictionary element, List<COSDictionary> found) {
        for (COSBase kid : kids(element)) {
            if (kid instanceof COSDictionary && ((COSDictionary) kid).containsKey(COSName.S)) {
                found.add((COSDictionary) kid);
                collect((COSDictionary) kid, found);
            }
        }
    }
}
