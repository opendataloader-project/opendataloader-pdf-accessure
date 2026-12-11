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
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.PDXObject;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.opendataloader.pdf.api.Config;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A form that holds nothing to tag keeps no marked content of the source: its paints become artifacts, as its Do
 * is, and no MCID is left in it that no element holds.
 */
class FormMarkedContentTest {

    @TempDir
    Path tempDir;

    @Test
    void aFormWithNothingToTagLosesTheMarkedContentOfTheSource() throws Exception {
        String content = taggedForm("/Figure <</MCID 0>> BDC 0 0 m 100 100 l S EMC");
        // No MCID that no element holds is left in the form, and the line is an artifact
        assertThat(content).doesNotContain("MCID").contains("/Artifact");
    }

    @Test
    void aFormWithOptionalContentIsLeftAsItWas() throws Exception {
        String source = "/OC /Hidden BDC 0 0 100 100 re f EMC /Figure <</MCID 0>> BDC 0 0 m 100 100 l S EMC";
        // A rewrite would draw what the OFF group hides, so the form is left as it was
        assertThat(taggedForm(source)).contains("/OC /Hidden BDC");
    }

    /** The content of the form after tagging a page that draws, below a paragraph, a form of this content. */
    private String taggedForm(String formContent) throws Exception {
        Path source = tempDir.resolve("form.pdf");
        try (PDDocument document = new PDDocument()) {
            PDPage page = new PDPage();
            document.addPage(page);
            PDFormXObject form = new PDFormXObject(document);
            form.setBBox(new PDRectangle(0, 0, 100, 100));
            // A form with marked content the structure of the source left
            try (OutputStream out = form.getContentStream().createOutputStream()) {
                out.write(formContent.getBytes(StandardCharsets.US_ASCII));
            }
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                content.beginText();
                content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                content.newLineAtOffset(72, 700);
                content.showText("A paragraph of text above a drawing.");
                content.endText();
                content.saveGraphicsState();
                content.transform(new org.apache.pdfbox.util.Matrix(1, 0, 0, 1, 72, 400));
                content.drawForm(form);
                content.restoreGraphicsState();
            }
            document.save(source.toFile());
        }
        Path tagged = tempDir.resolve("form-tagged.pdf");
        try (TaggingResult result = AutoTagger.tag(source.toString(), new Config(), null)) {
            result.saveTo(tagged.toString());
        }

        try (PDDocument document = Loader.loadPDF(tagged.toFile())) {
            PDXObject drawn = null;
            for (COSName name : document.getPage(0).getResources().getXObjectNames()) {
                drawn = document.getPage(0).getResources().getXObject(name);
            }
            assertThat(drawn).isInstanceOf(PDFormXObject.class);
            assertThat(((PDFormXObject) drawn).getCOSObject().containsKey(COSName.STRUCT_PARENTS)).isFalse();
            try (InputStream in = ((PDFormXObject) drawn).getContentStream().createInputStream()) {
                return new String(in.readAllBytes(), StandardCharsets.ISO_8859_1);
            }
        }
    }
}
