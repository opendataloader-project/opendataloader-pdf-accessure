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
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.interactive.action.PDActionURI;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationPopup;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationText;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationWidget;
import org.apache.pdfbox.pdmodel.interactive.form.PDAcroForm;
import org.apache.pdfbox.pdmodel.interactive.form.PDTextField;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.opendataloader.pdf.api.Config;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

class SharedContentStreamTest {

    private static final Pattern MCID = Pattern.compile("/MCID\\s+(\\d+)");

    @TempDir
    Path tempDir;

    /** How the second copy of each page refers to the content of the first. */
    enum Sharing {
        /** Each page has a stream of its own: the reference result. */
        NONE,
        /** Both copies have the same indirect stream as {@code /Contents}. */
        SAME_STREAM,
        /** The second copy has an array whose element is the first copy's stream. */
        STREAM_IN_ARRAY,
        /** Both copies have the same indirect array as {@code /Contents}. */
        SAME_ARRAY,
        /** Each page has an indirect array of its own, nothing shared. */
        OWN_ARRAY,
        /** The page tree lists the first copy's page object again in place of the second copy. */
        SAME_PAGE,
        /** The page tree lists the node of the first copy's pages twice. */
        SAME_NODE
    }

    /**
     * A document appended to itself can keep one content stream for both copies of a page. Each
     * page is tagged with marked content of its own, so each must end with content of its own, as
     * a document whose pages hold their own streams does.
     */
    @ParameterizedTest
    @EnumSource(value = Sharing.class, names = "NONE", mode = EnumSource.Mode.EXCLUDE)
    void pagesSharingContentAreTaggedLikePagesWithStreamsOfTheirOwn(Sharing sharing) throws Exception {
        List<String> tagged = taggedContents(sharing);
        List<String> reference = taggedContents(Sharing.NONE);

        assertThat(tagged).hasSize(4);
        for (int page = 0; page < tagged.size(); page++) {
            assertThat(mcids(tagged.get(page))).as("MCIDs of page %d", page + 1).isNotEmpty();
            assertThat(tagged.get(page)).as("content of page %d", page + 1).isEqualTo(reference.get(page));
        }
    }

    /**
     * An annotation belongs to the Annots of one page (ISO 32000-1 12.5.2), and its /StructParent
     * names one structure element. A page that the page tree lists twice gets annotations of its own
     * for the second listing: a link, a note and its popup, a widget of a field, a field that is its
     * own widget, and a field that is its own widget under a parent field.
     */
    @Test
    void aPageListedTwiceGetsAnnotationsOfItsOwn() throws Exception {
        Path source = tempDir.resolve("same-page-annotations.pdf");
        try (PDDocument document = new PDDocument()) {
            PDAcroForm form = new PDAcroForm(document);
            document.getDocumentCatalog().setAcroForm(form);
            PDTextField field = new PDTextField(form);
            field.setPartialName("name");
            form.getFields().add(field);
            List<PDAnnotationWidget> widgets = new ArrayList<>();
            for (int page = 0; page < 2; page++) {
                PDPage pdPage = new PDPage();
                document.addPage(pdPage);
                drawPage(document, pdPage, page);
                PDAnnotationLink link = new PDAnnotationLink();
                link.setRectangle(new PDRectangle(72, 485, 200, 15));
                PDActionURI uri = new PDActionURI();
                uri.setURI("https://example.com/" + page);
                link.setAction(uri);
                PDAnnotationText note = new PDAnnotationText();
                note.setRectangle(new PDRectangle(400, 600, 20, 20));
                note.setContents("Note " + page);
                PDAnnotationPopup popup = new PDAnnotationPopup();
                popup.setRectangle(new PDRectangle(420, 600, 100, 50));
                popup.setParent(note);
                note.setPopup(popup);
                PDAnnotationWidget widget = new PDAnnotationWidget();
                widget.setRectangle(new PDRectangle(72, 150, 150, 20));
                widget.setPage(pdPage);
                widget.getCOSObject().setItem(COSName.PARENT, field);
                widgets.add(widget);
                pdPage.getAnnotations().addAll(List.of(link, note, popup, widget));
                link.setPage(pdPage);
                note.setPage(pdPage);
                popup.setPage(pdPage);
            }
            field.setWidgets(widgets);
            PDTextField merged = new PDTextField(form);
            merged.setPartialName("merged");
            PDAnnotationWidget mergedWidget = merged.getWidgets().get(0);
            mergedWidget.setRectangle(new PDRectangle(72, 120, 150, 20));
            mergedWidget.setPage(document.getPage(0));
            document.getPage(0).getAnnotations().add(mergedWidget);
            form.getFields().add(merged);
            COSDictionary group = new COSDictionary();
            group.setString(COSName.T, "group");
            group.setItem(COSName.FT, COSName.TX);
            COSDictionary child = new COSDictionary();
            child.setString(COSName.T, "0");
            child.setItem(COSName.TYPE, COSName.ANNOT);
            child.setItem(COSName.SUBTYPE, COSName.WIDGET);
            child.setItem(COSName.RECT, new PDRectangle(72, 90, 150, 20).getCOSArray());
            child.setItem(COSName.P, document.getPage(1));
            child.setItem(COSName.PARENT, group);
            group.setItem(COSName.KIDS, new COSArray(List.of(child)));
            document.getPage(1).getAnnotations().add(new PDAnnotationWidget(child));
            form.getCOSObject().getCOSArray(COSName.FIELDS).add(group);
            for (int page = 0; page < 2; page++) {
                document.addPage(new PDPage());
            }
            COSArray kids = document.getPages().getCOSObject().getCOSArray(COSName.KIDS);
            kids.set(2, kids.get(0));
            kids.set(3, kids.get(1));
            document.save(source.toFile());
        }
        Path tagged = tempDir.resolve("same-page-annotations-tagged.pdf");
        try (TaggingResult result = AutoTagger.tag(source.toString(), new Config(), null)) {
            result.saveTo(tagged.toString());
        }

        try (PDDocument document = Loader.loadPDF(tagged.toFile())) {
            Set<COSDictionary> pages = Collections.newSetFromMap(new IdentityHashMap<>());
            Set<COSDictionary> annotations = Collections.newSetFromMap(new IdentityHashMap<>());
            Set<Integer> structParents = new HashSet<>();
            for (PDPage page : document.getPages()) {
                assertThat(pages.add(page.getCOSObject())).as("a page object of its own").isTrue();
                for (PDAnnotation annotation : page.getAnnotations()) {
                    COSDictionary dictionary = annotation.getCOSObject();
                    assertThat(annotations.add(dictionary)).as("an annotation on one page only").isTrue();
                    if (!(annotation instanceof PDAnnotationPopup) && annotation.getPage() != null) {
                        assertThat(annotation.getPage().getCOSObject()).isSameAs(page.getCOSObject());
                    }
                    if (annotation instanceof PDAnnotationPopup) {
                        assertThat(page.getAnnotations().stream().map(PDAnnotation::getCOSObject))
                            .contains(((PDAnnotationPopup) annotation).getParent().getCOSObject());
                    }
                    if (annotation instanceof PDAnnotationText) {
                        assertThat(page.getAnnotations().stream().map(PDAnnotation::getCOSObject))
                            .contains(((PDAnnotationText) annotation).getPopup().getCOSObject());
                    }
                    int structParent = annotation.getStructParent();
                    if (structParent >= 0) {
                        assertThat(structParents.add(structParent)).as("StructParent %d", structParent).isTrue();
                    }
                }
            }
            assertThat(pages).hasSize(4);
            assertThat(annotations).hasSize(20);
            PDAcroForm form = document.getDocumentCatalog().getAcroForm();
            assertThat(((PDTextField) form.getField("name")).getWidgets()).hasSize(4);
            for (String name : List.of("merged", "group.0")) {
                PDTextField field = (PDTextField) form.getField(name);
                assertThat(field.getWidgets()).as("widgets of %s", name).hasSize(2)
                    .allSatisfy(widget -> assertThat(widget.getCOSObject()).isNotSameAs(field.getCOSObject()));
            }
            List<String> names = new ArrayList<>();
            form.getFieldTree().forEach(field -> names.add(field.getFullyQualifiedName()));
            assertThat(names).as("one field of each name").doesNotHaveDuplicates();
        }
    }

    enum RepeatedListing {
        /** Two nodes hold one indirect Kids array. */
        SHARED_KIDS_ARRAY,
        /** A page is listed twice, and an empty node is listed twice as well. */
        EMPTY_NODE_TWICE
    }

    @ParameterizedTest
    @EnumSource(RepeatedListing.class)
    void eachListingOfThePageTreeGetsAPageOfItsOwn(RepeatedListing tree) throws Exception {
        Path source = tempDir.resolve(tree + ".pdf");
        try (PDDocument document = new PDDocument()) {
            PDPage page = new PDPage();
            document.addPage(page);
            drawPage(document, page, 0);
            COSDictionary root = document.getPages().getCOSObject();
            if (tree == RepeatedListing.SHARED_KIDS_ARRAY) {
                COSArray shared = new COSArray(List.of(page.getCOSObject()));
                shared.setDirect(false);
                List<COSBase> nodes = new ArrayList<>();
                for (int node = 0; node < 2; node++) {
                    COSDictionary dictionary = new COSDictionary();
                    dictionary.setItem(COSName.TYPE, COSName.PAGES);
                    dictionary.setItem(COSName.PARENT, root);
                    dictionary.setItem(COSName.KIDS, shared);
                    dictionary.setInt(COSName.COUNT, 1);
                    nodes.add(dictionary);
                }
                page.getCOSObject().setItem(COSName.PARENT, nodes.get(0));
                root.setItem(COSName.KIDS, new COSArray(nodes));
            } else {
                COSDictionary empty = new COSDictionary();
                empty.setItem(COSName.TYPE, COSName.PAGES);
                empty.setItem(COSName.PARENT, root);
                empty.setInt(COSName.COUNT, 0);
                root.setItem(COSName.KIDS, new COSArray(List.of(page.getCOSObject(), page.getCOSObject(), empty, empty)));
            }
            root.setInt(COSName.COUNT, 2);
            document.save(source.toFile());
        }
        Path tagged = tempDir.resolve(tree + "-tagged.pdf");
        try (TaggingResult result = AutoTagger.tag(source.toString(), new Config(), null)) {
            result.saveTo(tagged.toString());
        }

        try (PDDocument document = Loader.loadPDF(tagged.toFile())) {
            Set<COSDictionary> pages = Collections.newSetFromMap(new IdentityHashMap<>());
            for (PDPage page : document.getPages()) {
                assertThat(pages.add(page.getCOSObject())).as("a page object of its own").isTrue();
                COSArray parentKids = page.getCOSObject().getCOSDictionary(COSName.PARENT).getCOSArray(COSName.KIDS);
                assertThat(parentKids.toList()).as("the parent lists the page")
                    .anySatisfy(kid -> assertThat(kid instanceof org.apache.pdfbox.cos.COSObject
                        ? ((org.apache.pdfbox.cos.COSObject) kid).getObject() : kid).isSameAs(page.getCOSObject()));
                try (InputStream in = page.getContents()) {
                    assertThat(mcids(new String(in.readAllBytes(), StandardCharsets.ISO_8859_1))).isNotEmpty();
                }
            }
            assertThat(pages).hasSize(2);
        }
    }

    @Test
    void aFieldWidgetOnTwoPagesStaysAWidgetOnEach() throws Exception {
        Path source = tempDir.resolve("shared-field-widget.pdf");
        try (PDDocument document = new PDDocument()) {
            PDAcroForm form = new PDAcroForm(document);
            document.getDocumentCatalog().setAcroForm(form);
            PDTextField field = new PDTextField(form);
            field.setPartialName("shared");
            PDAnnotationWidget widget = field.getWidgets().get(0);
            widget.setRectangle(new PDRectangle(72, 120, 150, 20));
            form.getFields().add(field);
            for (int page = 0; page < 2; page++) {
                PDPage pdPage = new PDPage();
                document.addPage(pdPage);
                drawPage(document, pdPage, page);
                pdPage.getAnnotations().add(widget);
            }
            widget.setPage(document.getPage(0));
            COSArray kids = document.getPages().getCOSObject().getCOSArray(COSName.KIDS);
            kids.add(kids.get(0));
            document.getPages().getCOSObject().setInt(COSName.COUNT, 3);
            document.save(source.toFile());
        }
        Path tagged = tempDir.resolve("shared-field-widget-tagged.pdf");
        try (TaggingResult result = AutoTagger.tag(source.toString(), new Config(), null)) {
            result.saveTo(tagged.toString());
        }

        try (PDDocument document = Loader.loadPDF(tagged.toFile())) {
            assertThat(document.getPages()).allSatisfy(page -> assertThat(page.getAnnotations()).singleElement()
                .satisfies(annotation -> {
                    assertThat(annotation).isInstanceOf(PDAnnotationWidget.class);
                    assertThat(annotation.getRectangle()).isNotNull();
                }));
            PDTextField field = (PDTextField) document.getDocumentCatalog().getAcroForm().getField("shared");
            assertThat(field.getWidgets()).hasSize(2)
                .allSatisfy(widget -> assertThat(widget.getCOSObject()).isNotSameAs(field.getCOSObject()));
        }
    }

    /** The content of each page after tagging a document of two pages appended to itself. */
    private List<String> taggedContents(Sharing sharing) throws Exception {
        Path source = tempDir.resolve(sharing + ".pdf");
        try (PDDocument document = new PDDocument()) {
            for (int copy = 0; copy < 2; copy++) {
                for (int page = 0; page < 2; page++) {
                    PDPage pdPage = new PDPage();
                    document.addPage(pdPage);
                    drawPage(document, pdPage, page);
                }
            }
            for (int page = 0; page < 2; page++) {
                share(sharing, document.getPage(page), document.getPage(page + 2));
            }
            if (sharing == Sharing.SAME_PAGE) {
                COSArray kids = document.getPages().getCOSObject().getCOSArray(COSName.KIDS);
                kids.set(2, kids.get(0));
                kids.set(3, kids.get(1));
            }
            if (sharing == Sharing.SAME_NODE) {
                COSDictionary root = document.getPages().getCOSObject();
                COSArray kids = root.getCOSArray(COSName.KIDS);
                COSDictionary node = new COSDictionary();
                node.setItem(COSName.TYPE, COSName.PAGES);
                node.setItem(COSName.PARENT, root);
                node.setItem(COSName.KIDS, new COSArray(List.of(kids.get(0), kids.get(1))));
                node.setInt(COSName.COUNT, 2);
                for (int page = 0; page < 2; page++) {
                    ((COSDictionary) kids.getObject(page)).setItem(COSName.PARENT, node);
                }
                root.setItem(COSName.KIDS, new COSArray(List.of(node, node)));
            }
            document.save(source.toFile());
        }
        Path tagged = tempDir.resolve(sharing + "-tagged.pdf");
        try (TaggingResult result = AutoTagger.tag(source.toString(), new Config(), null)) {
            result.saveTo(tagged.toString());
        }

        List<String> contents = new ArrayList<>();
        try (PDDocument document = Loader.loadPDF(tagged.toFile())) {
            for (PDPage page : document.getPages()) {
                try (InputStream in = page.getContents()) {
                    contents.add(new String(in.readAllBytes(), StandardCharsets.ISO_8859_1));
                }
            }
        }
        return contents;
    }

    private static void share(Sharing sharing, PDPage first, PDPage second) {
        COSBase stream = first.getCOSObject().getDictionaryObject(COSName.CONTENTS);
        switch (sharing) {
            case SAME_STREAM:
                second.getCOSObject().setItem(COSName.CONTENTS, stream);
                break;
            case STREAM_IN_ARRAY:
                second.getCOSObject().setItem(COSName.CONTENTS, array(stream, false));
                break;
            case SAME_ARRAY:
                COSArray shared = array(stream, true);
                first.getCOSObject().setItem(COSName.CONTENTS, shared);
                second.getCOSObject().setItem(COSName.CONTENTS, shared);
                break;
            case OWN_ARRAY:
                first.getCOSObject().setItem(COSName.CONTENTS, array(stream, true));
                second.getCOSObject().setItem(COSName.CONTENTS,
                    array(second.getCOSObject().getDictionaryObject(COSName.CONTENTS), true));
                break;
            default:
                break;
        }
    }

    private static COSArray array(COSBase stream, boolean indirect) {
        COSArray array = new COSArray();
        array.add(stream);
        array.setDirect(!indirect);
        return array;
    }

    // Lines of body text in the middle of the page, which no header or footer rule takes, and a
    // filled rectangle: text and a paint that takes no operands.
    private static void drawPage(PDDocument document, PDPage page, int number) throws Exception {
        try (PDPageContentStream content = new PDPageContentStream(document, page)) {
            content.beginText();
            content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
            content.setLeading(15);
            content.newLineAtOffset(72, 500);
            for (int line = 0; line < 6; line++) {
                content.showText("Line " + (line + 1) + " of the body of section " + (number + 1)
                    + ", long enough to read as running text.");
                content.newLine();
            }
            content.endText();
            content.addRect(72, 250, 200, 100);
            content.fill();
        }
    }

    private static List<Integer> mcids(String content) {
        List<Integer> found = new ArrayList<>();
        Matcher matcher = MCID.matcher(content);
        while (matcher.find()) {
            found.add(Integer.parseInt(matcher.group(1)));
        }
        return found;
    }
}
