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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.opendataloader.pdf.html.HtmlGenerator;
import org.opendataloader.pdf.utils.TextLinks;
import org.verapdf.wcag.algorithms.entities.content.TextChunk;
import org.verapdf.wcag.algorithms.entities.content.TextLine;
import org.verapdf.wcag.algorithms.entities.geometry.BoundingBox;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The style of each chunk of a line of formatted HTML. Ported from the tests of the
 * formatted-html branch of opendataloader-pdf, where they called
 * {@code getTextFromLineForHTML(line, sb, OutputType.FORMATTED_HTML)}.
 */
class FormattedTextStyleTest {

    /** The line as formatted HTML writes it outside a heading. */
    private static String formatted(TextLine line) {
        return formatted(line, false);
    }

    private static String formatted(TextLine line, boolean heading) {
        StringBuilder sb = new StringBuilder();
        TextLinks.OpenLink link = new TextLinks.OpenLink();
        HtmlGenerator.getTextFromLineForHTML(line, sb, link,
            chunk -> FormattedHtmlGenerator.getTextStyle(chunk, heading));
        HtmlGenerator.closeLink(link, sb);
        return sb.toString();
    }

    /**
     * A chunk with the given style. The font color is RGB in [0, 1]; an italic angle other than
     * 0 makes the chunk italic.
     */
    private static TextChunk createChunk(String text, boolean strikethrough, boolean italic,
                                         boolean colorNonBlack, double fontWeight, double fontSize, boolean underline) {
        TextChunk chunk = new TextChunk(new BoundingBox(0, 0, 10, 20, 30), text, fontSize, 100.0);
        if (strikethrough) {
            chunk.setIsStrikethroughText();
        }
        if (underline) {
            chunk.setIsUnderlinedText();
        }
        chunk.setItalicAngle(italic ? 10.0 : 0.0);
        chunk.setFontColor(colorNonBlack ? new double[] {1.0, 0.0, 0.0} : new double[] {0.0, 0.0, 0.0});
        chunk.setFontWeight(fontWeight);
        return chunk;
    }

    /** The declarations in the order of getTextStyle: decoration, style, size, color, weight. */
    private static String expectedStyle(boolean strikethrough, boolean italic,
                                        boolean colorNonBlack, double fontWeight, double fontSize, boolean underline) {
        StringBuilder style = new StringBuilder();
        if (strikethrough && underline) {
            style.append("text-decoration: line-through underline; ");
        } else if (strikethrough) {
            style.append("text-decoration: line-through; ");
        } else if (underline) {
            style.append("text-decoration: underline; ");
        }
        if (italic) {
            style.append("font-style: italic; ");
        }
        if (fontSize != 12.0) {
            style.append("font-size: ").append(String.format(Locale.ROOT, "%.3f", fontSize * 4.0 / 3.0)).append("px; ");
        }
        if (colorNonBlack) {
            style.append("color: rgb(255, 0, 0); ");
        }
        int roundedWeight = (int) Math.round(fontWeight);
        if (roundedWeight != 400) {
            style.append("font-weight: ").append(roundedWeight).append("; ");
        }
        return style.toString().trim();
    }

    static Stream<Arguments> styleCombinations() {
        List<Arguments> args = new ArrayList<>();
        boolean[] bools = {false, true};
        double[] weights = {400.0, 700.0};
        double[] sizes = {12.0, 32.0};
        for (boolean s : bools) {
            for (boolean i : bools) {
                for (boolean c : bools) {
                    for (double w : weights) {
                        for (double fs : sizes) {
                            for (boolean u : bools) {
                                args.add(Arguments.of(s, i, c, w, fs, u));
                            }
                        }
                    }
                }
            }
        }
        return args.stream();
    }

    @ParameterizedTest(name = "strikethrough={0}, italic={1}, color={2}, weight={3}, size={4}, underline={5}")
    @MethodSource("styleCombinations")
    void eachCombinationOfStylesIsOneSpan(boolean strikethrough, boolean italic, boolean colorNonBlack,
                                          double fontWeight, double fontSize, boolean underline) {
        TextChunk chunk = createChunk("A", strikethrough, italic, colorNonBlack, fontWeight, fontSize, underline);

        String expected = strikethrough || underline || italic || colorNonBlack || fontWeight != 400.0 || fontSize != 12.0
            ? "<span style=\"" + expectedStyle(strikethrough, italic, colorNonBlack, fontWeight, fontSize, underline)
                + "\">A</span>"
            : "A";
        assertThat(formatted(new TextLine(chunk))).isEqualTo(expected);
    }

    @Test
    void anEmptyLineIsEmpty() {
        assertThat(formatted(new TextLine())).isEmpty();
    }

    @Test
    void aChunkWithoutAColorHasNoColor() {
        TextChunk chunk = new TextChunk(new BoundingBox(0, 0, 10, 20, 30), "x", 12, 100.0) {
            @Override
            public Color getTextColor() {
                return null;
            }
        };
        chunk.setFontWeight(400);

        assertThat(formatted(new TextLine(chunk))).isEqualTo("x");
    }

    @Test
    void translucentBlackIsBlack() {
        Color blackAlpha = new Color(0, 0, 0, 128);
        TextChunk chunk = new TextChunk(new BoundingBox(0, 0, 10, 20, 30), "y", 12, 100.0) {
            @Override
            public Color getTextColor() {
                return blackAlpha;
            }
        };
        chunk.setFontWeight(400.0);

        assertThat(formatted(new TextLine(chunk))).isEqualTo("y");
    }

    @Test
    void aFontWeightOfZeroIsTheLightestWeight() {
        TextChunk chunk = createChunk("z", false, false, false, 0.0, 12.0, false);

        assertThat(formatted(new TextLine(chunk))).isEqualTo("<span style=\"font-weight: 100;\">z</span>");
    }

    @Test
    void eachChunkHasItsOwnSpan() {
        TextChunk hello = new TextChunk(new BoundingBox(0, 0, 10, 20, 30), "Hello", 12, 100.0);
        hello.setItalicAngle(1.0);
        hello.setFontColor(new double[] {0.0, 0.0, 1.0});
        hello.setFontWeight(400.0);
        TextLine line = new TextLine(hello);
        line.add(createChunk(" ", false, false, false, 400.0, 12.0, false));
        line.add(createChunk("World", true, true, true, 700.0, 12.0, false));

        assertThat(formatted(line)).isEqualTo("<span style=\"font-style: italic; color: rgb(0, 0, 255);\">Hello</span>"
            + " "
            + "<span style=\"text-decoration: line-through; font-style: italic; "
            + "color: rgb(255, 0, 0); font-weight: 700;\">World</span>");
    }

    @Test
    void theDeclarationsKeepTheirOrder() {
        TextChunk chunk = new TextChunk(new BoundingBox(0, 0, 10, 20, 30), "order", 12, 100.0);
        chunk.setIsStrikethroughText();
        chunk.setItalicAngle(1.0);
        chunk.setFontColor(new double[] {0.0, 1.0, 0.0});
        chunk.setFontWeight(300.0);

        assertThat(formatted(new TextLine(chunk))).isEqualTo("<span style=\"text-decoration: line-through; "
            + "font-style: italic; color: rgb(0, 255, 0); font-weight: 300;\">order</span>");
    }

    @Test
    void theTextOfAHeadingAlwaysHasItsFontSize() {
        TextChunk chunk = createChunk("Title", false, false, false, 400.0, 12.0, false);

        assertThat(formatted(new TextLine(chunk), false)).isEqualTo("Title");
        assertThat(formatted(new TextLine(chunk), true)).isEqualTo("<span style=\"font-size: 16.000px;\">Title</span>");
    }

    @Test
    void theTextIsEscaped() {
        TextChunk plain = createChunk("<script>alert(1)</script>&", false, false, false, 400.0, 12.0, false);
        TextChunk styled = createChunk("<img src=x onerror=alert(1)>", false, true, false, 400.0, 12.0, false);
        TextChunk escaped = createChunk("&lt; & &amp;", false, false, false, 400.0, 12.0, false);

        assertThat(formatted(new TextLine(plain))).isEqualTo("&lt;script&gt;alert(1)&lt;/script&gt;&amp;");
        assertThat(formatted(new TextLine(styled)))
            .isEqualTo("<span style=\"font-style: italic;\">&lt;img src=x onerror=alert(1)&gt;</span>");
        assertThat(formatted(new TextLine(escaped))).isEqualTo("&amp;lt; &amp; &amp;amp;");
    }
}
