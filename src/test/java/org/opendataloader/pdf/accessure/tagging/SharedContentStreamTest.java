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
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.opendataloader.pdf.api.Config;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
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
        OWN_ARRAY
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
