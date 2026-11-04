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

import org.opendataloader.pdf.api.Config;
import org.opendataloader.pdf.entities.SemanticFormula;
import org.opendataloader.pdf.html.HtmlGenerator;
import org.opendataloader.pdf.html.HtmlSyntax;
import org.opendataloader.pdf.processors.DocumentProcessor;
import org.opendataloader.pdf.utils.TextLinks;
import org.verapdf.gf.model.factory.chunks.ChunkParser;
import org.verapdf.wcag.algorithms.entities.BaseObject;
import org.verapdf.wcag.algorithms.entities.IObject;
import org.verapdf.wcag.algorithms.entities.SemanticHeading;
import org.verapdf.wcag.algorithms.entities.SemanticTextNode;
import org.verapdf.wcag.algorithms.entities.content.TextBlock;
import org.verapdf.wcag.algorithms.entities.content.TextChunk;
import org.verapdf.wcag.algorithms.entities.content.TextColumn;
import org.verapdf.wcag.algorithms.entities.content.TextLine;
import org.verapdf.wcag.algorithms.entities.enums.TextAlignment;
import org.verapdf.wcag.algorithms.entities.enums.TextFormat;
import org.verapdf.wcag.algorithms.entities.geometry.BoundingBox;
import org.verapdf.wcag.algorithms.entities.tables.tableBorders.TableBorder;
import org.verapdf.wcag.algorithms.entities.tables.tableBorders.TableBorderCell;
import org.verapdf.wcag.algorithms.semanticalgorithms.utils.NodeUtils;
import org.verapdf.wcag.algorithms.semanticalgorithms.utils.TextChunkUtils;

import java.awt.Color;
import java.io.File;
import java.io.IOException;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Writes HTML that keeps the layout of the PDF: each element is placed at its position on the
 * page with CSS, and text keeps its font size, weight, style and color.
 *
 * <p>Each element is positioned absolutely, relative to the element that holds it: a list, a
 * list item or a table, or the page. The pages are stacked, so an element on page n is below
 * the height of pages 1 to n-1. Each line of a text element ends with {@code <br>}.
 *
 * <p>This class overrides the extension points of {@link HtmlGenerator}; the elements and their
 * order are those of the HTML of opendataloader-pdf-core.
 */
public class FormattedHtmlGenerator extends HtmlGenerator {

    private static final ThreadLocal<DecimalFormat> FORMATTER = ThreadLocal.withInitial(() ->
        new DecimalFormat("#0.000", DecimalFormatSymbols.getInstance(Locale.ROOT)));

    /** The font size of text without a font size of its own, in pixels. */
    protected static final double DEFAULT_FONT_SIZE = 16.0;
    /** The font weight of text without a font weight of its own. */
    protected static final int DEFAULT_FONT_WEIGHT = 400;
    /** The border width of a table, in pixels, as {@code <table border="1">} writes it. */
    protected static final int TABLE_BORDER = 1;

    private static final String EMPTY_STRING = "";

    /** The elements that hold the element being written; the innermost is first. */
    private final Deque<IObject> nestedObjects = new ArrayDeque<>();
    /** The height of the pages up to and including the current page, in points. */
    private double pagesHeight = 0.0;

    /**
     * Creates the generator. It writes {@code <name>.html} in the output folder of the config.
     *
     * @param inputPdf the input PDF
     * @param config   the options
     * @throws IOException if the output file cannot be created
     */
    public FormattedHtmlGenerator(File inputPdf, Config config) throws IOException {
        super(inputPdf, config);
    }

    @Override
    protected void writeHeadContent() throws IOException {
        htmlWriter.write("<style>\n");
        writeStyleRule("ul, p, h1, h2, h3, h4, h5, h6, table, figcaption, img, li, figure",
            FormattedHtmlSyntax.HTML_POSITION_ABSOLUTE_PROPERTY,
            FormattedHtmlSyntax.HTML_ZERO_MARGIN_PROPERTY,
            FormattedHtmlSyntax.HTML_DEFAULT_FONT_WEIGHT_PROPERTY,
            FormattedHtmlSyntax.HTML_WHITE_SPACE_PROPERTY,
            FormattedHtmlSyntax.HTML_DEFAULT_LINE_HEIGHT_PROPERTY);
        writeStyleRule("ul",
            FormattedHtmlSyntax.HTML_LIST_STYLE_TYPE_NONE_PROPERTY,
            FormattedHtmlSyntax.HTML_PADDING_ZERO_PROPERTY,
            FormattedHtmlSyntax.HTML_WIDTH_100_PROPERTY);
        writeStyleRule("table", FormattedHtmlSyntax.HTML_BORDER_COLLAPSE_PROPERTY);
        writeStyleRule("td, th",
            FormattedHtmlSyntax.HTML_ZERO_MARGIN_PROPERTY,
            FormattedHtmlSyntax.HTML_PADDING_ZERO_PROPERTY);
        writeStyleRule("span", FormattedHtmlSyntax.HTML_DEFAULT_FONT_WEIGHT_PROPERTY);
        htmlWriter.write("</style>\n");
    }

    private void writeStyleRule(String selector, String... declarations) throws IOException {
        htmlWriter.write(String.format(FormattedHtmlSyntax.HTML_STYLE_TAG_ENTRY_OPENING, selector));
        for (String declaration : declarations) {
            htmlWriter.write(String.format(FormattedHtmlSyntax.HTML_STYLE_TAG_ENTRY_VALUE, declaration));
        }
        htmlWriter.write(FormattedHtmlSyntax.HTML_STYLE_TAG_ENTRY_CLOSING);
    }

    @Override
    protected void startPage(int pageNumber) {
        pagesHeight += pageBox(pageNumber).getHeight();
    }

    /** Writes the separator centered at the top of the page. */
    @Override
    protected void writePageSeparator(int pageNumber) throws IOException {
        if (htmlPageSeparator.isEmpty()) {
            return;
        }
        String style = String.format(FormattedHtmlSyntax.HTML_TOP_PROPERTY, px(pagesHeight))
            + String.format(FormattedHtmlSyntax.HTML_WIDTH_PROPERTY, px(pageBox(pageNumber).getWidth()))
            + String.format(FormattedHtmlSyntax.HTML_TEXT_ALIGNMENT_PROPERTY,
                TextAlignment.CENTER.name().toLowerCase(Locale.ROOT));
        htmlWriter.write(startTag(HtmlSyntax.HTML_PARAGRAPH_TAG, styleAttribute(style)));
        htmlWriter.write(htmlPageSeparator.contains(Config.PAGE_NUMBER_STRING)
            ? htmlPageSeparator.replace(Config.PAGE_NUMBER_STRING, String.valueOf(pageNumber + 1))
            : htmlPageSeparator);
        htmlWriter.write(HtmlSyntax.HTML_PARAGRAPH_CLOSE_TAG);
        htmlWriter.write(HtmlSyntax.HTML_LINE_BREAK);
    }

    private static BoundingBox pageBox(int pageNumber) {
        return Objects.requireNonNull(DocumentProcessor.getPageBoundingBox(pageNumber),
            "no bounding box for page " + pageNumber);
    }

    @Override
    protected void enterContainer(IObject container) {
        nestedObjects.push(container);
    }

    @Override
    protected void leaveContainer(IObject container) {
        nestedObjects.pop();
    }

    @Override
    protected String getListAttributes(BaseObject list) {
        return styleAttribute(getPositionProperty(list, false));
    }

    /**
     * The offset of the item in its list. Without vertical text, an item is placed below the
     * items before it: by the distance from the top of the first item to the top of this one.
     * Vertical text is placed along the x axis instead.
     */
    @Override
    protected String getListItemAttributes(List<? extends IObject> items, int index) {
        IObject list = nestedObjects.peek();
        double nestedItemsHeight = getNestedItemsHeight(items, index);
        boolean isFirstListItem = index == 0;
        IObject item = items.get(index);
        String itemStyle = EMPTY_STRING;
        if (item instanceof TextBlock && list != null) {
            TextBlock block = (TextBlock) item;
            TextChunk firstChunk = block.getFirstLine().getFirstTextChunk();
            if (firstChunk.isBottomUpVerticalText()) {
                itemStyle += String.format(FormattedHtmlSyntax.HTML_TOP_PROPERTY, px(list.getHeight() - block.getWidth()));
                itemStyle += String.format(FormattedHtmlSyntax.HTML_LEFT_PROPERTY, px(nestedItemsHeight));
            } else if (firstChunk.isUpBottomVerticalText()) {
                if (isFirstListItem) {
                    itemStyle += String.format(FormattedHtmlSyntax.HTML_LEFT_PROPERTY, px(list.getWidth() - block.getWidth()));
                } else {
                    itemStyle += String.format(FormattedHtmlSyntax.HTML_LEFT_PROPERTY, px(nestedItemsHeight));
                }
            }
        }
        if (itemStyle.isEmpty() && nestedItemsHeight != 0.0) {
            itemStyle = String.format(FormattedHtmlSyntax.HTML_TOP_PROPERTY, px(nestedItemsHeight));
        }
        return itemStyle.isEmpty() ? EMPTY_STRING : styleAttribute(itemStyle);
    }

    /**
     * The distance of the item from the first item of its list, in points. A list item and a
     * table of contents item are text blocks; an inner table of contents adds no distance.
     */
    private static double getNestedItemsHeight(List<? extends IObject> items, int index) {
        double nestedItemsHeight = 0.0;
        for (int i = 0; i < index; i++) {
            IObject item = items.get(i);
            IObject next = items.get(i + 1);
            if (item instanceof TextBlock && next instanceof TextBlock) {
                nestedItemsHeight = calculateNestedItemsHeight((TextBlock) item, (TextBlock) next, nestedItemsHeight,
                    i == 0);
            }
        }
        return nestedItemsHeight;
    }

    private static double calculateNestedItemsHeight(TextBlock block, TextBlock nextBlock, double nestedListHeight,
                                                     boolean isFirstListItem) {
        TextChunk firstChunk = block.getFirstLine().getFirstTextChunk();
        if (firstChunk.isBottomUpVerticalText()) {
            return nestedListHeight + nextBlock.getLeftX() - block.getLeftX();
        } else if (firstChunk.isUpBottomVerticalText()) {
            if (isFirstListItem) {
                return nestedListHeight;
            }
            return nestedListHeight + nextBlock.getRightX() - block.getRightX();
        }
        return nestedListHeight + block.getTopY() - nextBlock.getTopY();
    }

    @Override
    protected String getListItemTextAttributes(TextBlock block) {
        String style = String.format(FormattedHtmlSyntax.HTML_WIDTH_PROPERTY, px(block.getWidth()))
            + String.format(FormattedHtmlSyntax.HTML_FONT_SIZE_PROPERTY, px(block.getMostCommonFontSize()));
        TextChunk firstChunk = block.getFirstLine().getFirstTextChunk();
        style += getLineHeightProperty(block.getLinesNumber(),
            heightOfLines(block.getFirstLine(), block.getLastLine()), block.getFontSize());
        style += getRotationProperty(firstChunk);
        return styleAttribute(style);
    }

    @Override
    protected String getTextNodeAttributes(SemanticTextNode node) {
        TextChunk firstChunk = node.getFirstLine().getFirstTextChunk();
        String style = getPositionProperty(node, firstChunk.isBottomUpVerticalText()) + getTextAlignmentProperty(node)
            + String.format(FormattedHtmlSyntax.HTML_WIDTH_PROPERTY, px(node.getWidth()))
            + String.format(FormattedHtmlSyntax.HTML_FONT_SIZE_PROPERTY, px(node.getFontSize()));
        style += getLineHeightProperty(node.getLinesNumber(),
            heightOfLines(node.getFirstLine(), node.getLastLine()), node.getFontSize());
        style += getRotationProperty(firstChunk);
        return styleAttribute(style);
    }

    @Override
    protected String getImageAttributes(BaseObject image) {
        return styleAttribute(getObjectStyle(image));
    }

    @Override
    protected String getFormulaAttributes(SemanticFormula formula) {
        return styleAttribute(FormattedHtmlSyntax.HTML_POSITION_ABSOLUTE_PROPERTY + getObjectStyle(formula));
    }

    @Override
    protected String getTableAttributes(TableBorder table) {
        return styleAttribute(getObjectStyle(table)
            + String.format(FormattedHtmlSyntax.HTML_HEIGHT_PROPERTY, px(table.getHeight())));
    }

    @Override
    protected String getCellAttributes(TableBorderCell cell) {
        return styleAttribute(String.format(FormattedHtmlSyntax.HTML_WIDTH_PROPERTY, px(cell.getWidth()))
            + String.format(FormattedHtmlSyntax.HTML_HEIGHT_PROPERTY,
                FORMATTER.get().format(convertPtToPx(cell.getHeight()) - TABLE_BORDER)));
    }

    /** The lines, each with the style of its chunks, ending with {@code <br>} but the last. */
    @Override
    protected String getTextFromLines(List<TextLine> lines) {
        TextLinks.OpenLink link = new TextLinks.OpenLink();
        return closeLink(textOfLines(lines, link, false), link);
    }

    /**
     * The text of each block of the node, as {@link #getTextFromLines} writes it; the blocks are
     * apart by the line end of plain text. The text of a heading always has its font size.
     */
    @Override
    protected String getTextFromTextNode(SemanticTextNode node) {
        boolean heading = node instanceof SemanticHeading;
        TextLinks.OpenLink link = new TextLinks.OpenLink();
        StringBuilder stringBuilder = new StringBuilder();
        for (TextColumn column : node.getColumns()) {
            List<TextBlock> blocks = column.getBlocks();
            for (int i = 0; i < blocks.size() - 1; i++) {
                stringBuilder.append(textOfLines(blocks.get(i).getLines(), link, heading));
                TextChunkUtils.formatLineEnd(stringBuilder);
            }
            stringBuilder.append(textOfLines(blocks.get(blocks.size() - 1).getLines(), link, heading));
        }
        return closeLink(stringBuilder.toString(), link);
    }

    /** The lines in a builder of their own: a link that goes on from the lines before ends at its start. */
    private static String textOfLines(List<TextLine> lines, TextLinks.OpenLink link, boolean heading) {
        StringBuilder stringBuilder = new StringBuilder();
        for (int i = 0; i < lines.size() - 1; i++) {
            getTextFromLineForHTML(lines.get(i), stringBuilder, link, chunk -> getTextStyle(chunk, heading));
            stringBuilder.append(HtmlSyntax.HTML_LINE_BREAK_TAG);
        }
        getTextFromLineForHTML(lines.get(lines.size() - 1), stringBuilder, link, chunk -> getTextStyle(chunk, heading));
        return stringBuilder.toString();
    }

    private static String closeLink(String text, TextLinks.OpenLink link) {
        if (link.getUri() == null) {
            return text;
        }
        StringBuilder stringBuilder = new StringBuilder(text);
        closeLink(link, stringBuilder);
        return stringBuilder.toString();
    }

    /**
     * The CSS declarations of a chunk: its text decoration, font family, style, vertical
     * alignment, size, color and weight. The size, color and weight are left out at their
     * defaults (16px, black, 400); the text of a heading always has its size.
     *
     * @param chunk   the chunk
     * @param heading whether the chunk is in a heading
     * @return the declarations, or an empty string
     */
    public static String getTextStyle(TextChunk chunk, boolean heading) {
        StringBuilder style = new StringBuilder();
        if (chunk.getIsStrikethroughText() || chunk.getIsUnderlinedText()) {
            style.append(String.format(HtmlSyntax.HTML_TEXT_DECORATION_STYLE_PROPERTY,
                (chunk.getIsStrikethroughText() ? HtmlSyntax.HTML_STRIKETHROUGH_VALUE : "") +
                    (chunk.getIsUnderlinedText() ? HtmlSyntax.HTML_UNDERLINE_VALUE : "")));
        }
        String fontFamily = ChunkParser.fontNameToFontFamilyMap.get(chunk.getFontName());
        if (fontFamily != null) {
            style.append(String.format(FormattedHtmlSyntax.HTML_FONT_FAMILY_PROPERTY, fontFamily));
        }
        if (chunk.isItalic()) {
            style.append(FormattedHtmlSyntax.HTML_ITALIC_STYLE_PROPERTY);
        }
        if (chunk.getTextFormat() == TextFormat.SUBSCRIPT) {
            style.append(FormattedHtmlSyntax.HTML_VERTICAL_ALIGN_SUB_PROPERTY);
        } else if (chunk.getTextFormat() == TextFormat.SUPERSCRIPT) {
            style.append(FormattedHtmlSyntax.HTML_VERTICAL_ALIGN_SUPER_PROPERTY);
        }
        double fontSizeInPx = convertPtToPx(chunk.getFontSize());
        if (!NodeUtils.areCloseNumbers(fontSizeInPx, DEFAULT_FONT_SIZE) || heading) {
            style.append(String.format(FormattedHtmlSyntax.HTML_FONT_SIZE_PROPERTY,
                FORMATTER.get().format(fontSizeInPx)));
        }
        Color color = chunk.getTextColor();
        if (color != null && (color.getRGB() & 0x00FFFFFF) != (Color.BLACK.getRGB() & 0x00FFFFFF)) {
            style.append(String.format(FormattedHtmlSyntax.HTML_FONT_COLOR_PROPERTY,
                color.getRed(), color.getGreen(), color.getBlue()));
        }
        int fontWeight = chunk.getRoundedFontWeight();
        if (fontWeight != DEFAULT_FONT_WEIGHT) {
            style.append(String.format(FormattedHtmlSyntax.HTML_FONT_WEIGHT_PROPERTY, fontWeight));
        }
        return style.toString();
    }

    private String getObjectStyle(BaseObject object) {
        return getPositionProperty(object, false)
            + String.format(FormattedHtmlSyntax.HTML_WIDTH_PROPERTY, px(object.getWidth()));
    }

    /**
     * The top and left of the object in the element that holds it, or in the stacked pages.
     * Bottom-up vertical text is rotated about its center, so its top moves by the difference
     * of its height and width.
     */
    private String getPositionProperty(BaseObject object, boolean isBottomUpText) {
        IObject holder = nestedObjects.peek();
        double top = (holder == null ? pagesHeight : holder.getTopY()) - object.getTopY()
            + (isBottomUpText ? object.getHeight() - object.getWidth() : 0);
        double left = holder == null ? object.getLeftX() : object.getLeftX() - holder.getLeftX();
        return String.format(FormattedHtmlSyntax.HTML_TOP_PROPERTY, px(top))
            + String.format(FormattedHtmlSyntax.HTML_LEFT_PROPERTY, px(left));
    }

    private static String getTextAlignmentProperty(SemanticTextNode node) {
        TextAlignment textAlignment = node.getColumns().get(0).getBlocks().get(0).getTextAlignment();
        if (textAlignment == null || textAlignment == TextAlignment.LEFT) {
            return EMPTY_STRING;
        }
        return String.format(FormattedHtmlSyntax.HTML_TEXT_ALIGNMENT_PROPERTY,
            textAlignment.name().toLowerCase(Locale.ROOT));
    }

    private static String getLineHeightProperty(int linesNumber, double height, double fontSize) {
        if (linesNumber > 1) {
            double lineHeight = height / linesNumber / fontSize;
            if (lineHeight != 0.0) {
                return String.format(FormattedHtmlSyntax.HTML_LINE_HEIGHT_PROPERTY, FORMATTER.get().format(lineHeight));
            }
        }
        return EMPTY_STRING;
    }

    private static String getRotationProperty(TextChunk chunk) {
        if (chunk.isBottomUpVerticalText()) {
            return String.format(FormattedHtmlSyntax.HTML_TRANSFORM_ROTATE_PROPERTY, 270);
        } else if (chunk.isUpBottomVerticalText()) {
            return String.format(FormattedHtmlSyntax.HTML_TRANSFORM_ROTATE_PROPERTY, 90);
        }
        return EMPTY_STRING;
    }

    /** The extent of the lines across the text direction, from the first line to the baseline of the last. */
    private static double heightOfLines(TextLine firstLine, TextLine lastLine) {
        TextChunk firstChunk = firstLine.getFirstTextChunk();
        if (firstChunk.isUpBottomVerticalText()) {
            return firstLine.getRightX() - lastLine.getLeftX();
        }
        if (firstChunk.isBottomUpVerticalText()) {
            return firstLine.getLeftX() - lastLine.getRightX();
        }
        return firstLine.getTopY() - lastLine.getBaseLine();
    }

    private static String styleAttribute(String style) {
        return String.format(HtmlSyntax.HTML_STYLE_ATTRIBUTE, style.trim());
    }

    /** Points to CSS pixels: 72 points and 96 pixels are an inch. */
    private static double convertPtToPx(double sizeInPt) {
        return sizeInPt * 4.0 / 3.0;
    }

    /** The length in points, as CSS pixels with three decimals. */
    private static String px(double sizeInPt) {
        return FORMATTER.get().format(convertPtToPx(sizeInPt));
    }
}
