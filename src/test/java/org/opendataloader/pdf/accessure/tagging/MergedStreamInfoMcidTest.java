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
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.documentinterchange.markedcontent.PDMarkedContent;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.interactive.action.PDActionURI;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink;
import org.apache.pdfbox.text.PDFMarkedContentExtractor;
import org.apache.pdfbox.text.TextPosition;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.opendataloader.pdf.api.Config;
import org.opendataloader.pdf.processors.DocumentProcessor;
import org.opendataloader.pdf.processors.ExtractionResult;
import org.verapdf.wcag.algorithms.entities.IObject;
import org.verapdf.wcag.algorithms.entities.SemanticTextNode;
import org.verapdf.wcag.algorithms.entities.content.TextChunk;
import org.verapdf.wcag.algorithms.entities.content.TextColumn;
import org.verapdf.wcag.algorithms.entities.content.TextLine;
import org.verapdf.wcag.algorithms.semanticalgorithms.utils.StreamInfo;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class MergedStreamInfoMcidTest {
    @TempDir
    Path tempDir;

    @Test
    void aLinkThroughOneChunkKeepsEachRangeAndItsMcid() throws Exception {
        String text = "ABCDEFGHIJKLMN";
        PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
        Path source = tempDir.resolve("link-source.pdf");
        Path tagged = tempDir.resolve("link-tagged.pdf");
        try (PDDocument document = new PDDocument()) {
            PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                content.beginText();
                content.setFont(font, 12);
                content.newLineAtOffset(72, 700);
                content.showText(text);
                content.endText();
            }
            float left = 72 + font.getStringWidth(text.substring(0, 2)) * 12 / 1000;
            float width = font.getStringWidth(text.substring(2, 12)) * 12 / 1000;
            PDAnnotationLink link = new PDAnnotationLink();
            link.setRectangle(new PDRectangle(left, 697, width, 14));
            PDActionURI uri = new PDActionURI();
            uri.setURI("https://example.org/");
            link.setAction(uri);
            page.getAnnotations().add(link);
            document.save(source.toFile());
        }

        TextChunk original = null;
        try (ExtractionResult extraction = DocumentProcessor.extractContents(source.toString(), new Config())) {
            for (IObject object : extraction.getContents().get(0)) {
                if (object instanceof SemanticTextNode) {
                    for (TextColumn column : ((SemanticTextNode) object).getColumns()) {
                        for (TextLine line : column.getLines()) {
                            for (TextChunk chunk : line.getTextChunks()) {
                                if (text.equals(chunk.getValue())) {
                                    original = chunk;
                                }
                            }
                        }
                    }
                }
            }
            assertThat(original).isNotNull();
            assertThat(original.getStreamInfos()).hasSize(1);
            try (TaggingResult result = AutoTagger.tag(extraction, null)) {
                result.saveTo(tagged.toString());
            }
        }

        assertThat(original.getStreamInfos()).hasSize(3);
        try (PDDocument document = Loader.loadPDF(tagged.toFile())) {
            PDFMarkedContentExtractor extractor = new PDFMarkedContentExtractor();
            extractor.processPage(document.getPage(0));
            Map<Integer, String> textByMcid = new HashMap<>();
            for (PDMarkedContent marked : extractor.getMarkedContents()) {
                StringBuilder value = new StringBuilder();
                for (Object content : marked.getContents()) {
                    if (content instanceof TextPosition) {
                        value.append(((TextPosition) content).getUnicode());
                    }
                }
                textByMcid.put(marked.getMCID(), value.toString());
            }
            assertThat(textByMcid).hasSize(3);
            for (StreamInfo info : original.getStreamInfos()) {
                assertThat(info.getMcid()).isNotNull();
                assertThat(textByMcid.get(info.getMcid()))
                    .isEqualTo(text.substring(info.getStartIndex(), info.getEndIndex()));
            }
            assertThat(original.getStreamInfos()).extracting(StreamInfo::getMcid).doesNotHaveDuplicates();
        }
    }

    @Test
    void originalPiecesKeepTheFinalMcidAfterOperatorMerging() throws Exception {
        Path source = tempDir.resolve("source.pdf");
        Path tagged = tempDir.resolve("tagged.pdf");
        try (PDDocument document = new PDDocument()) {
            PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                content.beginText();
                content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                content.newLineAtOffset(72, 700);
                content.showText("First ");
                content.showText("second words");
                content.endText();
            }
            document.save(source.toFile());
        }

        StreamInfo firstPiece = null;
        StreamInfo secondPiece = null;
        StreamInfo earlierOperator = null;
        try (ExtractionResult extraction = DocumentProcessor.extractContents(source.toString(), new Config())) {
            List<StreamInfo> infos = new ArrayList<>();
            for (IObject object : extraction.getContents().get(0)) {
                if (object instanceof SemanticTextNode) {
                    for (TextColumn column : ((SemanticTextNode) object).getColumns()) {
                        for (TextLine line : column.getLines()) {
                            for (TextChunk chunk : line.getTextChunks()) {
                                infos.addAll(chunk.getStreamInfos());
                            }
                        }
                    }
                }
            }
            assertThat(infos).hasSizeGreaterThanOrEqualTo(2);
            earlierOperator = infos.get(0);
            for (IObject object : extraction.getContents().get(0)) {
                if (object instanceof SemanticTextNode) {
                    for (TextColumn column : ((SemanticTextNode) object).getColumns()) {
                        for (TextLine line : column.getLines()) {
                            for (TextChunk chunk : line.getTextChunks()) {
                                for (int i = 0; i < chunk.getStreamInfos().size(); i++) {
                                    StreamInfo info = chunk.getStreamInfos().get(i);
                                    if (info.getOperatorIndex() != earlierOperator.getOperatorIndex()
                                        && info.getEndIndex() - info.getStartIndex() >= 2) {
                                        int middle = info.getStartIndex() + 1;
                                        firstPiece = new StreamInfo(info.getOperatorIndex(), info.getXObjectName(),
                                            info.getXImageObjectKey(), info.getStartIndex(), middle, info.getLength(), null);
                                        secondPiece = new StreamInfo(info.getOperatorIndex(), info.getXObjectName(),
                                            info.getXImageObjectKey(), middle, info.getEndIndex(), info.getLength(), null);
                                        chunk.getStreamInfos().set(i, firstPiece);
                                        chunk.getStreamInfos().add(i + 1, secondPiece);
                                        break;
                                    }
                                }
                                if (firstPiece != null) {
                                    break;
                                }
                            }
                            if (firstPiece != null) {
                                break;
                            }
                        }
                        if (firstPiece != null) {
                            break;
                        }
                    }
                }
                if (firstPiece != null) {
                    break;
                }
            }
            assertThat(firstPiece).isNotNull();
            try (TaggingResult result = AutoTagger.tag(extraction, null)) {
                result.saveTo(tagged.toString());
            }
        }

        assertThat(firstPiece.getMcid()).isNotNull().isEqualTo(earlierOperator.getMcid());
        assertThat(secondPiece.getMcid()).isEqualTo(firstPiece.getMcid());
        try (PDDocument document = Loader.loadPDF(tagged.toFile())) {
            PDFMarkedContentExtractor extractor = new PDFMarkedContentExtractor();
            extractor.processPage(document.getPage(0));
            List<PDMarkedContent> marked = extractor.getMarkedContents();
            assertThat(marked).hasSize(1);
            assertThat(marked.get(0).getMCID()).isEqualTo(secondPiece.getMcid());
        }
    }
}
