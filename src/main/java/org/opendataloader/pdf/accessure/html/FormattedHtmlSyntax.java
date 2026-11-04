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
package org.opendataloader.pdf.accessure.html;

/**
 * The CSS of formatted HTML. A property ends with "; " so that properties concatenate; a
 * {@code %s} value of a length is in pixels.
 */
final class FormattedHtmlSyntax {

    private FormattedHtmlSyntax() {
    }

    static final String HTML_ITALIC_STYLE_PROPERTY = "font-style: italic; ";
    static final String HTML_FONT_COLOR_PROPERTY = "color: rgb(%d, %d, %d); ";
    static final String HTML_FONT_WEIGHT_PROPERTY = "font-weight: %d; ";
    static final String HTML_FONT_SIZE_PROPERTY = "font-size: %spx; ";
    static final String HTML_POSITION_ABSOLUTE_PROPERTY = "position: absolute; ";
    static final String HTML_TOP_PROPERTY = "top: %spx; ";
    static final String HTML_LEFT_PROPERTY = "left: %spx; ";
    static final String HTML_ZERO_MARGIN_PROPERTY = "margin: 0; ";
    /** A declaration in the style element. */
    static final String HTML_STYLE_TAG_ENTRY_VALUE = "\t\t%s\n";
    /** The start of a rule in the style element, for its selector. */
    static final String HTML_STYLE_TAG_ENTRY_OPENING = "\t%s {\n";
    /** The end of a rule in the style element. */
    static final String HTML_STYLE_TAG_ENTRY_CLOSING = "\t}\n";
    static final String HTML_DEFAULT_LINE_HEIGHT_PROPERTY = "line-height: 1.0; ";
    static final String HTML_LINE_HEIGHT_PROPERTY = "line-height: %s; ";
    static final String HTML_HEIGHT_PROPERTY = "height: %spx; ";
    static final String HTML_WIDTH_PROPERTY = "width: %spx; ";
    static final String HTML_TEXT_ALIGNMENT_PROPERTY = "text-align: %s; ";
    static final String HTML_LIST_STYLE_TYPE_NONE_PROPERTY = "list-style-type: none; ";
    static final String HTML_BORDER_COLLAPSE_PROPERTY = "border-collapse: collapse; ";
    static final String HTML_VERTICAL_ALIGN_SUB_PROPERTY = "vertical-align: sub; ";
    static final String HTML_VERTICAL_ALIGN_SUPER_PROPERTY = "vertical-align: super; ";
    static final String HTML_PADDING_ZERO_PROPERTY = "padding: 0; ";
    static final String HTML_WIDTH_100_PROPERTY = "width: 100%; ";
    static final String HTML_FONT_FAMILY_PROPERTY = "font-family: %s, Times New Roman, serif; ";
    static final String HTML_DEFAULT_FONT_WEIGHT_PROPERTY = "font-weight: 400; ";
    static final String HTML_WHITE_SPACE_PROPERTY = "white-space: nowrap; ";
    static final String HTML_TRANSFORM_ROTATE_PROPERTY = "transform: rotate(%ddeg); ";
}
