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
import java.util.TreeMap;

import static org.assertj.core.api.Assertions.assertThat;

class AutoTaggerTest {

    @TempDir
    Path tempDir;

    @Test
    void anExtractionIsTaggedAsCoreTagsIt() throws Exception {
        Path accessure = tempDir.resolve("accessure.pdf");
        Path core = tempDir.resolve("core.pdf");
        Config config = new Config();

        try (ExtractionResult extraction = DocumentProcessor.extractContents(TestPdfs.PAPER, config);
             TaggingResult result = AutoTagger.tag(extraction, null)) {
            PDStructTreeRoot root = result.getDocument().getStructTreeRoot();
            assertThat(root).isNotNull();
            assertThat(root.getChildren()).isNotEmpty();
            assertThat(result.getTaggingNs()).isPositive();
            assertThat(result.getHybridTimings()).isNull();
            assertThat(result.getElementMetadata()).isEmpty();
            result.saveTo(accessure.toString());
        }
        try (ExtractionResult extraction = DocumentProcessor.extractContents(TestPdfs.PAPER, config);
             org.opendataloader.pdf.api.TaggingResult result = org.opendataloader.pdf.api.AutoTagger.tag(extraction, null)) {
            result.saveTo(core.toString());
        }

        assertThat(Files.readAllBytes(accessure)).isEqualTo(Files.readAllBytes(core));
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
}
