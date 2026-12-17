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
package org.opendataloader.pdf.accessure.tagging.engine;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The parents under which ISO 32005 Table 5 forbids an Aside or a Div, as the WTPDF 1.0 and
 * PDF/UA-2 profiles of veraPDF check them.
 */
class TextBoxTypeTest {

    private static final Set<String> ASIDE_FORBIDDEN_UNDER = new HashSet<>(Arrays.asList(
        "Annot", "Aside", "BibEntry", "BlockQuote", "Em", "Form", "H", "Index", "L", "LI", "Lbl",
        "Link", "P", "Quote", "RB", "RP", "RT", "Reference", "Ruby", "Span", "Strong", "Sub", "TBody",
        "TD", "TFoot", "TH", "THead", "TOC", "TOCI", "TR", "Table", "WP", "WT", "Warichu"));

    private static final Set<String> DIV_FORBIDDEN_UNDER = new HashSet<>(Arrays.asList(
        "Em", "H", "L", "Lbl", "P", "Quote", "RB", "RP", "RT", "Ruby", "Span", "Strong", "Sub",
        "TBody", "TFoot", "THead", "TOC", "TR", "Table", "WP", "WT", "Warichu"));

    @ParameterizedTest
    @ValueSource(strings = {"Document", "DocumentFragment", "Part", "Art", "Sect", "Div", "LBody"})
    void aTextBoxIsAnAsideUnderAParentThatMayHoldOne(String parent) {
        assertThat(ASIDE_FORBIDDEN_UNDER).doesNotContain(parent);
        assertThat(AutoTaggingProcessor.textBoxType(true, parent, false)).isEqualTo("Aside");
    }

    @ParameterizedTest
    @ValueSource(strings = {"Aside", "TD", "TH", "LI", "Reference", "TOCI", "BlockQuote", "Annot", "Form", "Index", "BibEntry", "Link"})
    void aTextBoxIsADivUnderAParentThatMayNotHoldAnAside(String parent) {
        assertThat(ASIDE_FORBIDDEN_UNDER).contains(parent);
        assertThat(DIV_FORBIDDEN_UNDER).doesNotContain(parent);
        assertThat(AutoTaggingProcessor.textBoxType(true, parent, false)).isEqualTo("Div");
    }

    @Test
    void aTextBoxWithACaptionOnEachSideIsADiv() {
        assertThat(AutoTaggingProcessor.textBoxType(true, "Document", true)).isEqualTo("Div");
        assertThat(AutoTaggingProcessor.textBoxType(false, "Document", true)).isEqualTo("Art");
    }

    @ParameterizedTest
    @ValueSource(strings = {"Document", "Aside", "TD", "LBody"})
    void aTextBoxIsAnArtInPdf17(String parent) {
        assertThat(AutoTaggingProcessor.textBoxType(false, parent, false)).isEqualTo("Art");
    }

    @Test
    void aTextBoxUnderARoleMappedParentIsADiv() {
        assertThat(AutoTaggingProcessor.textBoxType(true, "Sidebar", false)).isEqualTo("Div");
        assertThat(AutoTaggingProcessor.textBoxType(true, null, false)).isEqualTo("Div");
    }
}
