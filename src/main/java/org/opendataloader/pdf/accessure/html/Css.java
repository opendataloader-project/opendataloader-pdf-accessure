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

/** The CSS of formatted HTML. A declaration ends with "; ", so that declarations concatenate. */
final class Css {

    private Css() {
    }

    static final String TOP = "top: %spx; ";
    static final String LEFT = "left: %spx; ";
    static final String WIDTH = "width: %spx; ";
    static final String HEIGHT = "height: %spx; ";
    static final String WIDTH_FULL = "width: 100%; ";
    static final String POSITION_ABSOLUTE = "position: absolute; ";
    static final String MARGIN_ZERO = "margin: 0; ";
    static final String PADDING_ZERO = "padding: 0; ";

    static final String FONT_FAMILY = "font-family: %s, Times New Roman, serif; ";
    static final String FONT_SIZE = "font-size: %spx; ";
    static final String FONT_WEIGHT = "font-weight: %d; ";
    static final String FONT_WEIGHT_NORMAL = "font-weight: 400; ";
    static final String ITALIC = "font-style: italic; ";
    static final String COLOR = "color: rgb(%d, %d, %d); ";
    static final String VERTICAL_ALIGN_SUB = "vertical-align: sub; ";
    static final String VERTICAL_ALIGN_SUPER = "vertical-align: super; ";
    static final String TEXT_ALIGN = "text-align: %s; ";
    static final String LINE_HEIGHT = "line-height: %s; ";
    static final String LINE_HEIGHT_ONE = "line-height: 1.0; ";
    static final String NO_WRAP = "white-space: nowrap; ";
    static final String ROTATE = "transform: rotate(%ddeg); ";

    static final String LIST_STYLE_NONE = "list-style-type: none; ";
    static final String BORDER_COLLAPSE = "border-collapse: collapse; ";

    static final String RULE_START = "\t%s {\n";
    static final String RULE_DECLARATION = "\t\t%s\n";
    static final String RULE_END = "\t}\n";
}
