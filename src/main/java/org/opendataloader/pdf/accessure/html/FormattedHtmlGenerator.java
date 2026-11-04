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
import java.util.function.Function;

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

    private static final ThreadLocal<DecimalFormat> THREE_DECIMALS = ThreadLocal.withInitial(() ->
        new DecimalFormat("#0.000", DecimalFormatSymbols.getInstance(Locale.ROOT)));

    private static final double DEFAULT_FONT_SIZE_PX = 16.0;
    private static final int DEFAULT_FONT_WEIGHT = 400;
    private static final int TABLE_BORDER_PX = 1;

    private final Deque<IObject> containers = new ArrayDeque<>();
    private double stackedPagesHeight = 0.0;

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
        writeRule("ul, p, h1, h2, h3, h4, h5, h6, table, figcaption, img, li, figure",
            Css.POSITION_ABSOLUTE, Css.MARGIN_ZERO, Css.FONT_WEIGHT_NORMAL, Css.NO_WRAP, Css.LINE_HEIGHT_ONE);
        writeRule("ul", Css.LIST_STYLE_NONE, Css.PADDING_ZERO, Css.WIDTH_FULL);
        writeRule("table", Css.BORDER_COLLAPSE);
        writeRule("td, th", Css.MARGIN_ZERO, Css.PADDING_ZERO);
        writeRule("span", Css.FONT_WEIGHT_NORMAL);
        htmlWriter.write("</style>\n");
    }

    private void writeRule(String selector, String... declarations) throws IOException {
        htmlWriter.write(String.format(Css.RULE_START, selector));
        for (String declaration : declarations) {
            htmlWriter.write(String.format(Css.RULE_DECLARATION, declaration));
        }
        htmlWriter.write(Css.RULE_END);
    }

    @Override
    protected void startPage(int pageNumber) {
        stackedPagesHeight += pageBox(pageNumber).getHeight();
    }

    @Override
    protected void writePageSeparator(int pageNumber) throws IOException {
        if (htmlPageSeparator.isEmpty()) {
            return;
        }
        String style = top(stackedPagesHeight) + width(pageBox(pageNumber).getWidth())
            + String.format(Css.TEXT_ALIGN, "center");
        htmlWriter.write(startTag(HtmlSyntax.HTML_PARAGRAPH_TAG, styleAttribute(style)));
        htmlWriter.write(htmlPageSeparator.replace(Config.PAGE_NUMBER_STRING, String.valueOf(pageNumber + 1)));
        htmlWriter.write(HtmlSyntax.HTML_PARAGRAPH_CLOSE_TAG);
        htmlWriter.write(HtmlSyntax.HTML_LINE_BREAK);
    }

    private static BoundingBox pageBox(int pageNumber) {
        return Objects.requireNonNull(DocumentProcessor.getPageBoundingBox(pageNumber),
            "no bounding box for page " + pageNumber);
    }

    @Override
    protected void enterContainer(IObject container) {
        containers.push(container);
    }

    @Override
    protected void leaveContainer(IObject container) {
        containers.pop();
    }

    @Override
    protected String getListAttributes(BaseObject list) {
        return styleAttribute(position(list));
    }

    /** An item is below the items before it; a list of vertical text runs along the x axis instead. */
    @Override
    protected String getListItemAttributes(List<? extends IObject> items, int index) {
        double offset = offsetFromFirstItem(items, index);
        IObject item = items.get(index);
        String style = item instanceof TextBlock
            ? verticalTextItemPosition((TextBlock) item, containers.peek(), offset, index == 0)
            : "";
        if (style.isEmpty() && offset != 0.0) {
            style = top(offset);
        }
        return style.isEmpty() ? "" : styleAttribute(style);
    }

    private static String verticalTextItemPosition(TextBlock item, IObject list, double offset, boolean first) {
        TextChunk firstChunk = item.getFirstLine().getFirstTextChunk();
        if (firstChunk.isBottomUpVerticalText()) {
            return top(list.getHeight() - item.getWidth()) + left(offset);
        }
        if (firstChunk.isUpBottomVerticalText()) {
            return left(first ? list.getWidth() - item.getWidth() : offset);
        }
        return "";
    }

    /** In points. An inner table of contents is not a text block and adds nothing. */
    private static double offsetFromFirstItem(List<? extends IObject> items, int index) {
        double offset = 0.0;
        for (int i = 0; i < index; i++) {
            if (items.get(i) instanceof TextBlock && items.get(i + 1) instanceof TextBlock) {
                offset = offsetOfNext((TextBlock) items.get(i), (TextBlock) items.get(i + 1), offset, i == 0);
            }
        }
        return offset;
    }

    private static double offsetOfNext(TextBlock item, TextBlock next, double offset, boolean first) {
        TextChunk firstChunk = item.getFirstLine().getFirstTextChunk();
        if (firstChunk.isBottomUpVerticalText()) {
            return offset + next.getLeftX() - item.getLeftX();
        }
        if (firstChunk.isUpBottomVerticalText()) {
            return first ? offset : offset + next.getRightX() - item.getRightX();
        }
        return offset + item.getTopY() - next.getTopY();
    }

    @Override
    protected String getListItemTextAttributes(TextBlock item) {
        return styleAttribute(width(item.getWidth()) + fontSize(item.getMostCommonFontSize())
            + lineHeight(item.getLinesNumber(), textHeight(item.getFirstLine(), item.getLastLine()), item.getFontSize())
            + rotation(item.getFirstLine().getFirstTextChunk()));
    }

    @Override
    protected String getTextNodeAttributes(SemanticTextNode node) {
        TextChunk firstChunk = node.getFirstLine().getFirstTextChunk();
        return styleAttribute(position(node, rotationShift(node, firstChunk)) + textAlign(node)
            + width(node.getWidth()) + fontSize(node.getFontSize())
            + lineHeight(node.getLinesNumber(), textHeight(node.getFirstLine(), node.getLastLine()), node.getFontSize())
            + rotation(firstChunk));
    }

    /** Bottom-up text is rotated about its center, which moves its top by its height less its width. */
    private static double rotationShift(SemanticTextNode node, TextChunk firstChunk) {
        return firstChunk.isBottomUpVerticalText() ? node.getHeight() - node.getWidth() : 0;
    }

    @Override
    protected String getImageAttributes(BaseObject image) {
        return styleAttribute(placement(image));
    }

    @Override
    protected String getFormulaAttributes(SemanticFormula formula) {
        return styleAttribute(Css.POSITION_ABSOLUTE + placement(formula));
    }

    @Override
    protected String getTableAttributes(TableBorder table) {
        return styleAttribute(placement(table) + height(table.getHeight()));
    }

    @Override
    protected String getCellAttributes(TableBorderCell cell) {
        return styleAttribute(width(cell.getWidth())
            + String.format(Css.HEIGHT, threeDecimals(toPixels(cell.getHeight()) - TABLE_BORDER_PX)));
    }

    @Override
    protected String getTextFromLines(List<TextLine> lines) {
        TextLinks.OpenLink link = new TextLinks.OpenLink();
        return closeLink(textOfLines(lines, link, FormattedHtmlGenerator::textStyle), link);
    }

    /** The blocks of the node are apart by the line end of plain text. */
    @Override
    protected String getTextFromTextNode(SemanticTextNode node) {
        Function<TextChunk, String> style = node instanceof SemanticHeading
            ? FormattedHtmlGenerator::headingTextStyle
            : FormattedHtmlGenerator::textStyle;
        TextLinks.OpenLink link = new TextLinks.OpenLink();
        StringBuilder text = new StringBuilder();
        for (TextColumn column : node.getColumns()) {
            List<TextBlock> blocks = column.getBlocks();
            for (int i = 0; i < blocks.size() - 1; i++) {
                text.append(textOfLines(blocks.get(i).getLines(), link, style));
                TextChunkUtils.formatLineEnd(text);
            }
            text.append(textOfLines(blocks.get(blocks.size() - 1).getLines(), link, style));
        }
        return closeLink(text.toString(), link);
    }

    /** A builder of their own, as core writes a block: a link open from the lines before ends at its start. */
    private static String textOfLines(List<TextLine> lines, TextLinks.OpenLink link, Function<TextChunk, String> style) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < lines.size() - 1; i++) {
            getTextFromLineForHTML(lines.get(i), text, link, style);
            text.append(HtmlSyntax.HTML_LINE_BREAK_TAG);
        }
        getTextFromLineForHTML(lines.get(lines.size() - 1), text, link, style);
        return text.toString();
    }

    private static String closeLink(String text, TextLinks.OpenLink link) {
        if (link.getUri() == null) {
            return text;
        }
        StringBuilder closed = new StringBuilder(text);
        closeLink(link, closed);
        return closed.toString();
    }

    /**
     * The CSS declarations of a chunk outside a heading: its text decoration, font family, style,
     * vertical alignment, and its size, color and weight unless they are the defaults (16px,
     * black, 400).
     *
     * @param chunk the chunk
     * @return the declarations, or an empty string
     */
    public static String textStyle(TextChunk chunk) {
        return textStyle(chunk, hasDefaultFontSize(chunk) ? "" : fontSize(chunk.getFontSize()));
    }

    /**
     * The CSS declarations of a chunk in a heading: those of {@link #textStyle(TextChunk)}, with the
     * font size also at its default.
     *
     * @param chunk the chunk
     * @return the declarations
     */
    public static String headingTextStyle(TextChunk chunk) {
        return textStyle(chunk, fontSize(chunk.getFontSize()));
    }

    private static String textStyle(TextChunk chunk, String fontSize) {
        return decoration(chunk) + fontFamily(chunk) + italic(chunk) + verticalAlign(chunk)
            + fontSize + color(chunk) + fontWeight(chunk);
    }

    private static String decoration(TextChunk chunk) {
        return HtmlGenerator.getTextStyle(chunk);
    }

    private static String fontFamily(TextChunk chunk) {
        String fontFamily = ChunkParser.fontNameToFontFamilyMap.get(chunk.getFontName());
        return fontFamily == null ? "" : String.format(Css.FONT_FAMILY, fontFamily);
    }

    private static String italic(TextChunk chunk) {
        return chunk.isItalic() ? Css.ITALIC : "";
    }

    private static String verticalAlign(TextChunk chunk) {
        if (chunk.getTextFormat() == TextFormat.SUBSCRIPT) {
            return Css.VERTICAL_ALIGN_SUB;
        }
        if (chunk.getTextFormat() == TextFormat.SUPERSCRIPT) {
            return Css.VERTICAL_ALIGN_SUPER;
        }
        return "";
    }

    private static boolean hasDefaultFontSize(TextChunk chunk) {
        return NodeUtils.areCloseNumbers(toPixels(chunk.getFontSize()), DEFAULT_FONT_SIZE_PX);
    }

    private static String color(TextChunk chunk) {
        Color color = chunk.getTextColor();
        if (color == null || isBlack(color)) {
            return "";
        }
        return String.format(Css.COLOR, color.getRed(), color.getGreen(), color.getBlue());
    }

    private static boolean isBlack(Color color) {
        return (color.getRGB() & 0x00FFFFFF) == (Color.BLACK.getRGB() & 0x00FFFFFF);
    }

    private static String fontWeight(TextChunk chunk) {
        int fontWeight = chunk.getRoundedFontWeight();
        return fontWeight == DEFAULT_FONT_WEIGHT ? "" : String.format(Css.FONT_WEIGHT, fontWeight);
    }

    private String placement(BaseObject object) {
        return position(object) + width(object.getWidth());
    }

    private String position(BaseObject object) {
        return position(object, 0);
    }

    /** The top and left of the object in its container, or in the stacked pages. */
    private String position(BaseObject object, double topShift) {
        IObject container = containers.peek();
        double top = (container == null ? stackedPagesHeight : container.getTopY()) - object.getTopY() + topShift;
        double left = container == null ? object.getLeftX() : object.getLeftX() - container.getLeftX();
        return top(top) + left(left);
    }

    private static String textAlign(SemanticTextNode node) {
        TextAlignment alignment = node.getColumns().get(0).getBlocks().get(0).getTextAlignment();
        if (alignment == null || alignment == TextAlignment.LEFT) {
            return "";
        }
        return String.format(Css.TEXT_ALIGN, alignment.name().toLowerCase(Locale.ROOT));
    }

    private static String lineHeight(int linesNumber, double textHeight, double fontSize) {
        if (linesNumber <= 1) {
            return "";
        }
        double lineHeight = textHeight / linesNumber / fontSize;
        return lineHeight == 0.0 ? "" : String.format(Css.LINE_HEIGHT, threeDecimals(lineHeight));
    }

    private static String rotation(TextChunk chunk) {
        if (chunk.isBottomUpVerticalText()) {
            return String.format(Css.ROTATE, 270);
        }
        if (chunk.isUpBottomVerticalText()) {
            return String.format(Css.ROTATE, 90);
        }
        return "";
    }

    /** Across the text direction, from the top of the first line to the baseline of the last. */
    private static double textHeight(TextLine firstLine, TextLine lastLine) {
        TextChunk firstChunk = firstLine.getFirstTextChunk();
        if (firstChunk.isUpBottomVerticalText()) {
            return firstLine.getRightX() - lastLine.getLeftX();
        }
        if (firstChunk.isBottomUpVerticalText()) {
            return firstLine.getLeftX() - lastLine.getRightX();
        }
        return firstLine.getTopY() - lastLine.getBaseLine();
    }

    private static String styleAttribute(String declarations) {
        return String.format(HtmlSyntax.HTML_STYLE_ATTRIBUTE, declarations.trim());
    }

    private static String top(double points) {
        return String.format(Css.TOP, pixels(points));
    }

    private static String left(double points) {
        return String.format(Css.LEFT, pixels(points));
    }

    private static String width(double points) {
        return String.format(Css.WIDTH, pixels(points));
    }

    private static String height(double points) {
        return String.format(Css.HEIGHT, pixels(points));
    }

    private static String fontSize(double points) {
        return String.format(Css.FONT_SIZE, pixels(points));
    }

    private static String pixels(double points) {
        return threeDecimals(toPixels(points));
    }

    /** 72 points and 96 pixels are an inch. Kept as {@code * 4 / 3}, which rounds differently from {@code * 96 / 72}. */
    private static double toPixels(double points) {
        return points * 4.0 / 3.0;
    }

    private static String threeDecimals(double value) {
        return THREE_DECIMALS.get().format(value);
    }
}
