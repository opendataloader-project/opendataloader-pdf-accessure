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
package org.opendataloader.pdf.accessure.tagging.engine;

import org.opendataloader.pdf.contentstream.ContentStreamTokens;
import org.opendataloader.pdf.entities.SemanticFormula;
import org.opendataloader.pdf.entities.TableCellTextChunk;
import org.opendataloader.pdf.hybrid.ElementMetadata;
import org.verapdf.as.ASAtom;
import org.verapdf.cos.COSBase;
import org.verapdf.cos.COSDictionary;
import org.verapdf.cos.COSDocument;
import org.verapdf.cos.COSInteger;
import org.verapdf.cos.COSName;
import org.verapdf.cos.COSObject;
import org.verapdf.cos.COSReal;
import org.verapdf.cos.COSString;
import org.verapdf.operator.Operator;
import org.verapdf.parser.Operators;
import org.verapdf.pd.PDContentStream;
import org.verapdf.pd.PDPage;
import org.verapdf.pd.PDResources;
import org.verapdf.tools.StaticResources;
import org.verapdf.wcag.algorithms.entities.IObject;
import org.verapdf.wcag.algorithms.entities.SemanticHeaderOrFooter;
import org.verapdf.wcag.algorithms.entities.SemanticTOC;
import org.verapdf.wcag.algorithms.entities.SemanticTOCI;
import org.verapdf.wcag.algorithms.entities.SemanticTextNode;
import org.verapdf.wcag.algorithms.entities.content.TextChunk;
import org.verapdf.wcag.algorithms.entities.content.TextColumn;
import org.verapdf.wcag.algorithms.entities.content.TextLine;
import org.verapdf.wcag.algorithms.entities.geometry.BoundingBox;
import org.verapdf.wcag.algorithms.entities.lists.ListItem;
import org.verapdf.wcag.algorithms.entities.lists.PDFList;
import org.verapdf.wcag.algorithms.entities.tables.tableBorders.TableBorder;
import org.verapdf.wcag.algorithms.entities.tables.tableBorders.TableBorderCell;
import org.verapdf.wcag.algorithms.entities.tables.tableBorders.TableBorderRow;
import org.verapdf.wcag.algorithms.semanticalgorithms.utils.StreamInfo;

import java.awt.geom.AffineTransform;
import java.awt.geom.NoninvertibleTransformException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.ListIterator;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Prepares the contents of a hybrid extraction for the tagged PDF. A backend node that no text operator of the
 * page drew got no {@link StreamInfo} from core, so the tagger has nothing to mark for it:
 *
 * <ol>
 *   <li>Text that the page draws as outlines, a filled path per letter, gets the paint operators inside its box
 *   ({@link PagePaints}), and its text source becomes {@code "outlines"}.</li>
 *   <li>OCR text that the page does not draw at all gets an invisible copy in the page's content stream, next to
 *   the native content before it in reading order, and a StreamInfo that points at the copy. Text that the page
 *   draws already, also text that a filter of the extraction left out ({@link DrawnGlyphs}), gets no copy.</li>
 * </ol>
 *
 * <p>Core did both while it wrote its own tagged PDF: step 1 always, step 2 only when its tagged PDF setting was
 * on. This class does them after the extraction, on the finished contents, and leaves alone every chunk that has a
 * StreamInfo already, so it gives the same contents whether core prepared them or not. The code of step 2 and of
 * the helpers is that of opendataloader-pdf-core 2.5.25; the native text of a page is read from the finished
 * contents: the chunks that carry a StreamInfo, outlines left out.
 *
 * <p>Core gave its outlines to the text as a chunk of its own class. Before step 1, each such chunk becomes a
 * {@link DrawnTextChunk} of this library with the same paths, the class that the tagger reads as outlines.
 */
public final class HybridTaggingPreparation {

    private static final Logger LOGGER = Logger.getLogger(HybridTaggingPreparation.class.getCanonicalName());

    /**
     * Font resource name reserved for the synthesized invisible OCR-fallback text (see
     * {@link #buildSynthesizedBlock}). A Standard-14 Helvetica that is never shown (render mode 3) needs no font
     * file, so the text needs no re-encoding into the fonts of the page.
     */
    private static final ASAtom OCR_FALLBACK_FONT_NAME = ASAtom.getASAtom("ODLOcrFallbackHelv");

    // PDF dictionary keys and names used to add the fallback font to a page's resources.
    private static final ASAtom FONT = ASAtom.getASAtom("Font");
    private static final ASAtom SUBTYPE = ASAtom.getASAtom("Subtype");
    private static final ASAtom TYPE1 = ASAtom.getASAtom("Type1");
    private static final ASAtom BASE_FONT = ASAtom.getASAtom("BaseFont");
    private static final ASAtom HELVETICA = ASAtom.getASAtom("Helvetica");
    private static final float OCR_FALLBACK_FONT_SIZE = 10f;

    // Text-state operators reset before the synthesized text is shown (see addTextStateReset).
    private static final String CHAR_SPACING_OPERATOR = "Tc";
    private static final String WORD_SPACING_OPERATOR = "Tw";
    private static final String HORIZONTAL_SCALING_OPERATOR = "Tz";
    private static final String TEXT_RISE_OPERATOR = "Ts";

    /**
     * The class of the chunk that core made for text drawn as outlines, in every hybrid run up to 2.5.25 at least.
     * Named, not imported, so that this library builds on a core without the class.
     */
    private static final String CORE_DRAWN_TEXT_CHUNK = "org.opendataloader.pdf.entities.DrawnTextChunk";

    private HybridTaggingPreparation() {
    }

    /**
     * Prepares the pages of a hybrid extraction for tagging, page by page: takes over the outlines that core gave,
     * then steps 1 and 2 above.
     *
     * @param contents the contents of the extraction, one list per page; changed in place
     * @param metadata the element metadata of the extraction, whose text source step 1 updates; may be null
     * @param inputPdf the input PDF, read again for the text that the pages draw; null to compare with the
     *                 extracted text only
     * @param password the password of the input PDF, or null
     */
    public static void prepare(List<List<IObject>> contents, Map<Long, ElementMetadata> metadata, String inputPdf,
                               String password) {
        try (DrawnGlyphs drawnGlyphs = inputPdf == null ? null : new DrawnGlyphs(inputPdf, password)) {
            for (int pageNumber = 0; pageNumber < contents.size(); pageNumber++) {
                List<IObject> objects = contents.get(pageNumber);
                if (objects == null || objects.isEmpty()) {
                    continue;
                }
                adoptDrawnTextOfCore(objects);
                List<TextChunk> nativeText = nativeTextChunks(objects);
                giveOutlinesTheirPaths(objects, pageNumber, nativeText, metadata);
                Set<TextChunk> overNativeText = chunksOverNativeText(objects, nativeText);
                if (drawnGlyphs != null) {
                    final int page = pageNumber;
                    overNativeText.addAll(chunksOverLeftOutText(objects, overNativeText, nativeText,
                        () -> drawnGlyphs.centres(page)));
                }
                synthesizeInvisibleTextForOcrFallback(objects, pageNumber, overNativeText);
            }
        }
    }

    /**
     * Replaces each chunk of core's class for outlined text with a {@link DrawnTextChunk} that holds the same text and
     * paths. A chunk in two lines becomes one chunk in both.
     */
    private static void adoptDrawnTextOfCore(List<IObject> objects) {
        Map<TextChunk, DrawnTextChunk> adopted = new IdentityHashMap<>();
        forEachTextLine(objects, line -> {
            ListIterator<TextChunk> chunks = line.getTextChunks().listIterator();
            while (chunks.hasNext()) {
                TextChunk chunk = chunks.next();
                if (CORE_DRAWN_TEXT_CHUNK.equals(chunk.getClass().getName())) {
                    chunks.set(adopted.computeIfAbsent(chunk, HybridTaggingPreparation::drawnTextChunkOf));
                }
            }
        });
    }

    private static DrawnTextChunk drawnTextChunkOf(TextChunk chunk) {
        DrawnTextChunk drawn = new DrawnTextChunk(new BoundingBox(chunk.getBoundingBox()), chunk.getValue());
        drawn.getStreamInfos().addAll(chunk.getStreamInfos());
        return drawn;
    }

    /**
     * Visits every text line of a page: those of text nodes, list items and entries of a table of contents, in any
     * container of the page, header and footer included.
     */
    private static void forEachTextLine(List<IObject> objects, Consumer<TextLine> visitor) {
        for (IObject obj : objects) {
            if (obj instanceof SemanticTextNode) {
                for (TextColumn column : ((SemanticTextNode) obj).getColumns()) {
                    column.getLines().forEach(visitor);
                }
            } else if (obj instanceof TableBorder) {
                TableBorder table = (TableBorder) obj;
                for (int rowNumber = 0; rowNumber < table.getNumberOfRows(); rowNumber++) {
                    TableBorderRow row = table.getRow(rowNumber);
                    for (int colNumber = 0; colNumber < table.getNumberOfColumns(); colNumber++) {
                        TableBorderCell cell = row.getCell(colNumber);
                        if (cell.getRowNumber() == rowNumber && cell.getColNumber() == colNumber) {
                            forEachTextLine(cell.getContents(), visitor);
                        }
                    }
                }
            } else if (obj instanceof PDFList) {
                for (ListItem item : ((PDFList) obj).getListItems()) {
                    item.getLines().forEach(visitor);
                    forEachTextLine(item.getContents(), visitor);
                }
            } else if (obj instanceof SemanticTOC) {
                forEachTextLine(((SemanticTOC) obj).getTOCItems(), visitor);
            } else if (obj instanceof SemanticTOCI) {
                ((SemanticTOCI) obj).getLines().forEach(visitor);
                forEachTextLine(((SemanticTOCI) obj).getContents(), visitor);
            } else if (obj instanceof SemanticHeaderOrFooter) {
                forEachTextLine(((SemanticHeaderOrFooter) obj).getContents(), visitor);
            }
        }
    }

    /**
     * The text chunks of a page that a text operator of the page draws: those with a StreamInfo, in any container
     * of the page, header and footer included. A chunk of text drawn as outlines is not one of them.
     */
    private static List<TextChunk> nativeTextChunks(List<IObject> objects) {
        List<TextChunk> chunks = new ArrayList<>();
        Set<TextChunk> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        collectAllTextChunks(objects, chunk -> {
            if (!(chunk instanceof DrawnTextChunk) && !chunk.getStreamInfos().isEmpty() && seen.add(chunk)) {
                chunks.add(chunk);
            }
        });
        return chunks;
    }

    private static void collectAllTextChunks(List<IObject> objects, Consumer<TextChunk> visitor) {
        for (IObject obj : objects) {
            if (obj instanceof TextChunk) {
                visitor.accept((TextChunk) obj);
            } else if (obj instanceof SemanticTextNode) {
                for (TextColumn column : ((SemanticTextNode) obj).getColumns()) {
                    for (TextLine line : column.getLines()) {
                        line.getTextChunks().forEach(visitor);
                    }
                }
            } else if (obj instanceof TableBorder) {
                TableBorder table = (TableBorder) obj;
                for (int rowNumber = 0; rowNumber < table.getNumberOfRows(); rowNumber++) {
                    TableBorderRow row = table.getRow(rowNumber);
                    for (int colNumber = 0; colNumber < table.getNumberOfColumns(); colNumber++) {
                        TableBorderCell cell = row.getCell(colNumber);
                        if (cell.getRowNumber() == rowNumber && cell.getColNumber() == colNumber) {
                            collectAllTextChunks(cell.getContents(), visitor);
                        }
                    }
                }
            } else if (obj instanceof PDFList) {
                for (ListItem item : ((PDFList) obj).getListItems()) {
                    for (TextLine line : item.getLines()) {
                        line.getTextChunks().forEach(visitor);
                    }
                    collectAllTextChunks(item.getContents(), visitor);
                }
            } else if (obj instanceof SemanticHeaderOrFooter) {
                collectAllTextChunks(((SemanticHeaderOrFooter) obj).getContents(), visitor);
            }
        }
    }

    /**
     * Step 1: each text node whose text no text operator draws, and whose box holds no native text, takes the
     * paint operators inside its box that nothing holds yet, in the order of core's hybrid enrichment: the page,
     * then the cells of a table and the contents of list items. The node's text becomes one
     * {@link DrawnTextChunk} with those operators.
     */
    private static void giveOutlinesTheirPaths(List<IObject> objects, int pageNumber, List<TextChunk> nativeText,
                                               Map<Long, ElementMetadata> metadata) {
        PagePaints paints = new PagePaints(pageNumber);
        boolean[] marked = {false};
        visitTextNodes(objects, node -> {
            if (!lacksStreamInfo(node)) {
                return;
            }
            // Real text in the box means the words are on the page as text: a path here is an underline or a
            // bullet.
            if (holdsJavaText(node.getBoundingBox(), nativeText, 0)) {
                return;
            }
            if (!marked[0]) {
                // The paths that text drawn as outlines holds already, given by core, are not handed out again.
                List<StreamInfo> held = new ArrayList<>();
                forEachIObject(objects, obj -> {
                    if (obj instanceof DrawnTextChunk) {
                        held.addAll(obj.getStreamInfos());
                    }
                });
                paints.markTaken(held);
                marked[0] = true;
            }
            // Taken before the text is checked, as core did: a node with no text still keeps its paths from the
            // nodes after it.
            List<StreamInfo> outlines = paints.takeInside(node.getBoundingBox(), TEXT_MATCH_TOLERANCE);
            String text = node.getValue();
            if (outlines.isEmpty() || text == null || text.isBlank()) {
                return;
            }
            DrawnTextChunk drawn = new DrawnTextChunk(new BoundingBox(node.getBoundingBox()), text);
            drawn.getStreamInfos().addAll(outlines);
            node.getColumns().clear();
            TextColumn column = new TextColumn();
            column.add(new TextLine(drawn));
            node.getColumns().add(column);
            recordTextSource(node, "outlines", metadata);
        });
    }

    private static void visitTextNodes(List<IObject> objects, Consumer<SemanticTextNode> visitor) {
        for (IObject obj : objects) {
            if (obj instanceof SemanticFormula) {
                continue;
            }
            if (obj instanceof SemanticTextNode) {
                visitor.accept((SemanticTextNode) obj);
            } else if (obj instanceof TableBorder) {
                TableBorder table = (TableBorder) obj;
                for (int rowNumber = 0; rowNumber < table.getNumberOfRows(); rowNumber++) {
                    TableBorderRow row = table.getRow(rowNumber);
                    for (int colNumber = 0; colNumber < table.getNumberOfColumns(); colNumber++) {
                        TableBorderCell cell = row.getCell(colNumber);
                        if (cell.getRowNumber() == rowNumber && cell.getColNumber() == colNumber) {
                            visitTextNodes(cell.getContents(), visitor);
                        }
                    }
                }
            } else if (obj instanceof PDFList) {
                for (ListItem item : ((PDFList) obj).getListItems()) {
                    visitTextNodes(item.getContents(), visitor);
                }
            }
        }
    }

    /** Whether a node has text and no chunk of it carries a StreamInfo: no text operator drew it. */
    private static boolean lacksStreamInfo(SemanticTextNode node) {
        boolean hasChunk = false;
        for (TextColumn column : node.getColumns()) {
            for (TextLine line : column.getLines()) {
                for (TextChunk chunk : line.getTextChunks()) {
                    if (!chunk.getStreamInfos().isEmpty()) {
                        return false;
                    }
                    hasChunk = true;
                }
            }
        }
        return hasChunk;
    }

    /** Whether a native text chunk has its centre in the box, widened by {@code tol} on every side. */
    private static boolean holdsJavaText(BoundingBox box, List<TextChunk> javaTextChunks, double tol) {
        for (TextChunk chunk : javaTextChunks) {
            if (!chunk.getStreamInfos().isEmpty()
                && chunk.getCenterX() >= box.getLeftX() - tol && chunk.getCenterX() <= box.getRightX() + tol
                && chunk.getCenterY() >= box.getBottomY() - tol && chunk.getCenterY() <= box.getTopY() + tol) {
                return true;
            }
        }
        return false;
    }

    private static void recordTextSource(SemanticTextNode node, String source, Map<Long, ElementMetadata> metadata) {
        if (metadata == null || node.getRecognizedStructureId() == null) {
            return;
        }
        ElementMetadata meta = metadata.get(node.getRecognizedStructureId());
        if (meta != null) {
            meta.setTextSource(source);
        }
    }


    /**
     * The tokens that show one OCR-fallback chunk as invisible text, {@code q BT /ODLOcrFallbackHelv
     * 10 Tf 3 Tr 1 0 0 1 x y Tm (text) Tj ET Q}. They are built before the page is changed, so the
     * shift an insertion causes in the tokens after it is the length of the block itself, with no
     * count to keep in step with the code that builds it.
     */
    private static final class SynthesizedBlock {
        final TextChunk chunk;
        final List<Object> tokens;
        /** Index of the {@code Tj} operator within {@link #tokens}. */
        final int showOperatorIndex;
        /** Length of the text shown, which is the length of the chunk's {@link StreamInfo}. */
        final int textLength;

        SynthesizedBlock(TextChunk chunk, List<Object> tokens, int showOperatorIndex, int textLength) {
            this.chunk = chunk;
            this.tokens = tokens;
            this.showOperatorIndex = showOperatorIndex;
            this.textLength = textLength;
        }
    }

    /** How far, in points, a chunk's centre may lie outside a node's box and still count as under it. */
    private static final double TEXT_MATCH_TOLERANCE = 5.0;

    /** Text render mode 3: neither filled, stroked nor clipped, so the text is not drawn. */
    private static final int INVISIBLE_TEXT_RENDER_MODE = 3;

    /** The non-embedded Standard-14 font encodes printable ASCII, 0x20 to 0x7E, and nothing wider. */
    private static final char PRINTABLE_ASCII_MIN = 0x20;
    private static final char PRINTABLE_ASCII_MAX = 0x7E;
    private static final char REPLACEMENT_CHAR = '?';

    /** Path-construction operators — starting or extending a path that isn't painted/cleared yet. */
    private static final Set<String> PATH_CONSTRUCTION_OPERATORS = Set.of(
        Operators.M_MOVE_TO, Operators.L_LINE_TO, Operators.C_CURVE_TO, Operators.V, Operators.Y,
        Operators.H_CLOSEPATH, Operators.RE);

    /**
     * Path-painting (and no-op path-clearing, {@code n}) operators — every operator that consumes
     * and terminates whatever path is currently under construction.
     */
    private static final Set<String> PATH_PAINTING_OPERATORS = Set.of(
        Operators.S_STROKE, Operators.S_CLOSE_STROKE, Operators.F_FILL, Operators.F_FILL_OBSOLETE,
        Operators.F_STAR_FILL, Operators.B_FILL_STROKE, Operators.B_STAR_EOFILL_STROKE,
        Operators.B_CLOSEPATH_FILL_STROKE, Operators.B_STAR_CLOSEPATH_EOFILL_STROKE, Operators.N);

    /**
     * Walks the IObject tree (see {@link #forEachIObject}) collecting every TextChunk in
     * reading order, and for each one that still has no StreamInfo after enrichment, records where
     * a synthesized invisible operator for it should be inserted into the page's content stream —
     * immediately after the nearest preceding TextChunk that does have real StreamInfo (i.e., the
     * closest native/already-tagged content before it in reading order), or at the very start of
     * the stream if no such content precedes it on the page.
     *
     * <p>The operators go next to their anchor, not at the end of the stream: anything that reads
     * the raw content-stream order (a plain text extractor, "select all" in a viewer) then sees the
     * fallback text where it belongs on the page. All of a page's insertions are made in one
     * rewrite of the content stream (see {@link #rewritePageContentStream}).
     *
     * @param objects the page's content tree after enrichment; chunks without a StreamInfo get one
     * @param pageNumber the page the tree belongs to
     * @param overNativeText chunks (by identity) with text the page already shows under them; they
     *     get no invisible copy, so a plain text extractor reads that text once
     */
    private static void synthesizeInvisibleTextForOcrFallback(
            List<IObject> objects, int pageNumber, Set<TextChunk> overNativeText) {
        try {
            addOcrFallbackText(objects, pageNumber, overNativeText);
        } catch (IOException | RuntimeException e) {
            // Nothing the tagger reads is changed until a page's new content stream exists, so a page
            // that fails is skipped as it was. Nothing may escape from here: the caller would fall back
            // to the Java path for every page, with the pages already done rewritten.
            LOGGER.log(Level.WARNING,
                "Failed to synthesize invisible text for OCR-fallback chunks on page {0}: {1}",
                new Object[]{pageNumber, e.getMessage()});
        }
    }

    /**
     * Finds the chunks of one page that need invisible text and writes it into the page's content
     * stream; see {@link #synthesizeInvisibleTextForOcrFallback}.
     *
     * @param objects the page's content tree after enrichment
     * @param pageNumber the page the tree belongs to
     * @param overNativeText chunks to leave out because the page shows their text already
     * @throws IOException if the new content stream cannot be written
     */
    private static void addOcrFallbackText(
            List<IObject> objects, int pageNumber, Set<TextChunk> overNativeText) throws IOException {
        List<TextChunk> orderedChunks = new ArrayList<>();
        // By identity: a chunk reached twice must get one operator, not two.
        Set<TextChunk> seenChunks = Collections.newSetFromMap(new IdentityHashMap<>());
        forEachIObject(objects, obj -> {
            if (obj instanceof TextChunk && seenChunks.add((TextChunk) obj)) {
                orderedChunks.add((TextChunk) obj);
            }
        });

        Map<Integer, List<TextChunk>> pendingByInsertIndex = new HashMap<>();
        int anchorTokenIndex = 0;
        for (TextChunk chunk : orderedChunks) {
            List<StreamInfo> streamInfos = chunk.getStreamInfos();
            if (!streamInfos.isEmpty()) {
                int anchorOperatorIndex = -1;
                for (StreamInfo streamInfo : streamInfos) {
                    if (streamInfo.getXObjectName() == null) {
                        anchorOperatorIndex = Math.max(anchorOperatorIndex, streamInfo.getOperatorIndex());
                    }
                }
                if (anchorOperatorIndex >= 0) {
                    anchorTokenIndex = anchorOperatorIndex + 1;
                }
                continue;
            }
            if (overNativeText.contains(chunk)) {
                continue;
            }
            if (toAsciiOrReplacementChar(chunk.getValue()).isEmpty()) {
                continue;
            }
            // The position comes from the backend's box: a NaN or infinite value would write an
            // invalid number into the content stream.
            if (!Double.isFinite(chunk.getLeftX()) || !Double.isFinite(chunk.getBottomY())) {
                continue;
            }
            pendingByInsertIndex.computeIfAbsent(anchorTokenIndex, k -> new ArrayList<>()).add(chunk);
        }

        if (pendingByInsertIndex.isEmpty()) {
            return;
        }
        rewritePageContentStream(pageNumber, objects, pendingByInsertIndex);
    }

    /**
     * The chunks of a page that have no StreamInfo although the page shows text under them: some
     * native text chunk has its centre in the chunk's box, widened by the matching tolerance. Such a
     * chunk is not OCR text the page lacks; its words are drawn already (another node took them, or
     * they are drawn text the tagger reads from the stream), and an invisible copy would make a
     * reader see them twice. Compared by identity, like the walk in {@link #addOcrFallbackText}.
     */
    private static Set<TextChunk> chunksOverNativeText(List<IObject> objects, List<TextChunk> javaTextChunks) {
        Set<TextChunk> over = Collections.newSetFromMap(new IdentityHashMap<>());
        if (javaTextChunks.isEmpty()) {
            return over;
        }
        forEachIObject(objects, obj -> {
            if (obj instanceof TextChunk && ((TextChunk) obj).getStreamInfos().isEmpty()
                    && holdsJavaText(drawnBox(obj), javaTextChunks, TEXT_MATCH_TOLERANCE)) {
                over.add((TextChunk) obj);
            }
        });
        return over;
    }

    /** How far a glyph centre can lie outside the box of the extracted chunk that holds it. */
    private static final double GLYPH_IN_CHUNK_TOLERANCE = 1.0;

    /**
     * The chunks of a page that have no StreamInfo, that {@code already} does not hold, and whose
     * box (widened by the matching tolerance) holds a glyph that the page draws outside every
     * extracted chunk: text that a filter of the extraction left out. Such a chunk is not OCR text
     * the page lacks either: the page draws its words, and a tagged copy would put into the
     * structure tree text that the extraction keeps out of it. The glyphs are read only if the
     * page has such a chunk. If they cannot be read, each such chunk counts, so the page gets no
     * copy.
     *
     * @param objects        the backend's elements of the page
     * @param already        the chunks that {@link #chunksOverNativeText} found
     * @param javaTextChunks the extracted text chunks of the page
     * @param drawnGlyphs    the centres of the glyphs the page draws, or null if they cannot be read
     * @return the chunks to leave without a copy, by identity
     */
    private static Set<TextChunk> chunksOverLeftOutText(List<IObject> objects, Set<TextChunk> already,
            List<TextChunk> javaTextChunks, Supplier<List<double[]>> drawnGlyphs) {
        Set<TextChunk> over = Collections.newSetFromMap(new IdentityHashMap<>());
        List<TextChunk> candidates = new ArrayList<>();
        forEachIObject(objects, obj -> {
            if (obj instanceof TextChunk && ((TextChunk) obj).getStreamInfos().isEmpty() && !already.contains(obj)) {
                candidates.add((TextChunk) obj);
            }
        });
        if (candidates.isEmpty()) {
            return over;
        }
        List<double[]> glyphs = drawnGlyphs.get();
        List<double[]> leftOut = new ArrayList<>();
        if (glyphs != null) {
            for (double[] glyph : glyphs) {
                if (!insideAnyChunk(glyph, javaTextChunks)) {
                    leftOut.add(glyph);
                }
            }
        }
        for (TextChunk chunk : candidates) {
            if (glyphs == null || holdsPoint(drawnBox(chunk), leftOut, TEXT_MATCH_TOLERANCE)) {
                over.add(chunk);
            }
        }
        return over;
    }

    /** Whether {@code point} lies in the box of one of {@code chunks}, widened by {@link #GLYPH_IN_CHUNK_TOLERANCE}. */
    private static boolean insideAnyChunk(double[] point, List<TextChunk> chunks) {
        double tol = GLYPH_IN_CHUNK_TOLERANCE;
        for (TextChunk chunk : chunks) {
            if (point[0] >= chunk.getLeftX() - tol && point[0] <= chunk.getRightX() + tol
                    && point[1] >= chunk.getBottomY() - tol && point[1] <= chunk.getTopY() + tol) {
                return true;
            }
        }
        return false;
    }

    /** Whether one of {@code points} lies in {@code box}, widened by {@code tol} on every side. */
    private static boolean holdsPoint(BoundingBox box, List<double[]> points, double tol) {
        for (double[] point : points) {
            if (point[0] >= box.getLeftX() - tol && point[0] <= box.getRightX() + tol
                    && point[1] >= box.getBottomY() - tol && point[1] <= box.getTopY() + tol) {
                return true;
            }
        }
        return false;
    }

    /**
     * Where the page draws a chunk's text. A table cell's chunk keeps the cell's even-split box, so
     * the backend's box for the text itself is used instead.
     *
     * @param chunk a chunk of backend text
     * @return the box the backend gave a table cell's text, else the chunk's own box
     */
    private static BoundingBox drawnBox(IObject chunk) {
        return chunk instanceof TableCellTextChunk
            ? ((TableCellTextChunk) chunk).getTextBox() : chunk.getBoundingBox();
    }

    /**
     * Visits every IObject reachable from {@code objects} — each top-level node itself, plus
     * (recursively) SemanticTextNode's TextChunks, TableBorder cells' contents in row/column order,
     * and PDFList items' nested contents. {@code getStreamInfos()} is declared on {@code IObject}
     * itself, so this single generic walk is enough both to collect TextChunks (see
     * {@link #synthesizeInvisibleTextForOcrFallback}) and to reach every StreamInfo-bearing object
     * on a page — text, image, and formula alike — when that page's content stream is about to be
     * rewritten (see {@link #rewritePageContentStream}).
     *
     * <p>These are the containers in which core's hybrid enrichment gives a chunk its StreamInfo. A node that it
     * does not enter, such as the header or footer node the backend returns for a page header (a
     * {@code SemanticHeaderOrFooter}), holds no StreamInfo for this walk to shift or to anchor on, so skipping it
     * is consistent.
     *
     * @param objects the nodes to walk
     * @param visitor called once for each object reached
     */
    private static void forEachIObject(List<IObject> objects, Consumer<IObject> visitor) {
        for (IObject obj : objects) {
            visitor.accept(obj);
            if (obj instanceof SemanticTextNode) {
                SemanticTextNode textNode = (SemanticTextNode) obj;
                for (TextColumn col : textNode.getColumns()) {
                    for (TextLine line : col.getLines()) {
                        for (TextChunk chunk : line.getTextChunks()) {
                            visitor.accept(chunk);
                        }
                    }
                }
            } else if (obj instanceof TableBorder) {
                TableBorder table = (TableBorder) obj;
                for (int rowNumber = 0; rowNumber < table.getNumberOfRows(); rowNumber++) {
                    TableBorderRow row = table.getRow(rowNumber);
                    for (int colNumber = 0; colNumber < table.getNumberOfColumns(); colNumber++) {
                        TableBorderCell cell = row.getCell(colNumber);
                        // A merged cell is returned at every grid position it covers: visit it once, at its origin.
                        if (cell.getRowNumber() == rowNumber && cell.getColNumber() == colNumber) {
                            forEachIObject(cell.getContents(), visitor);
                        }
                    }
                }
            } else if (obj instanceof PDFList) {
                PDFList list = (PDFList) obj;
                for (ListItem item : list.getListItems()) {
                    // ListItem (via TextBlock) can hold TextChunks directly in getLines(), separate
                    // from getContents() — miss these and their OCR-fallback text/StreamInfo remap
                    // never happens.
                    for (TextLine line : item.getLines()) {
                        for (TextChunk chunk : line.getTextChunks()) {
                            visitor.accept(chunk);
                        }
                    }
                    forEachIObject(item.getContents(), visitor);
                }
            }
        }
    }

    /**
     * Rewrites a page's content stream once, splicing a synthesized, invisible (render mode 3)
     * text-showing operator sequence in for each pending OCR-fallback chunk, at the token position
     * {@link #synthesizeInvisibleTextForOcrFallback} anchored it to, and gives each chunk a
     * {@link StreamInfo} pointing at its operator in the rewritten stream. The tagger then wraps
     * these operators like native content, so it needs no change.
     *
     * <p>An insertion shifts the token index of everything after it. Every pre-existing
     * {@link StreamInfo} of the page's main content stream is therefore moved to where its operator
     * lands (one scoped to a Form XObject, with a non-null {@code xObjectName}, lives in another
     * stream and is left alone). Left stale, these indices tag the wrong content, or make
     * {@code ChunksWriter} fail when two entries point at the same operator.
     *
     * <p>All or nothing: the new stream is built first, and the StreamInfos and the page are
     * changed only after every step that can fail has succeeded.
     *
     * @param pageNumber the page to rewrite
     * @param objects the page's content tree, whose existing {@link StreamInfo}s are shifted
     * @param pendingByInsertIndex the chunks to add, keyed by the token index they are anchored to
     * @throws IOException if the new content stream cannot be written
     */
    private static void rewritePageContentStream(
            int pageNumber, List<IObject> objects, Map<Integer, List<TextChunk>> pendingByInsertIndex)
            throws IOException {
        PDPage page = StaticResources.getDocument().getPage(pageNumber);
        PDContentStream contentStream = page.getContent();
        if (contentStream == null) {
            // A page with no /Contents has no stream to splice into (and nothing for OCR to recover).
            LOGGER.log(Level.FINE, "Page {0} has no content stream; skipping OCR-fallback synthesis", pageNumber);
            return;
        }
        List<Object> originalTokens = ContentStreamTokens.getTokens(contentStream);
        int originalLength = originalTokens.size();

        // A native chunk's anchor (its Tj/TJ operator index + 1) is usually still inside the
        // enclosing BT/ET text object. PDF forbids nesting a text object in another, and readers
        // then break or skip content, so real text would vanish. Snap every insertion point
        // forward to the nearest boundary outside any BT/ET span, open path and marked-content span.
        Map<Integer, List<TextChunk>> boundaryAlignedPending =
            alignToTopLevelBoundaries(originalTokens, pendingByInsertIndex);

        // The shift an insertion causes is the length of the block, so build the blocks first.
        ASAtom fontName = chooseOcrFallbackFontName(page);
        AffineTransform[] ctmBefore = ctmBeforeEachToken(originalTokens);
        int[] tokensInsertedBefore = new int[originalLength + 1];
        Map<Integer, List<SynthesizedBlock>> blocksBefore = new HashMap<>();
        for (Map.Entry<Integer, List<TextChunk>> entry : boundaryAlignedPending.entrySet()) {
            // The block places its text in page coordinates, so it has to undo the matrix that q ... cm
            // has set where it lands. A matrix that cannot be undone has no place for the text.
            AffineTransform ctm = ctmBefore[entry.getKey()];
            AffineTransform undo = null;
            if (!ctm.isIdentity()) {
                undo = inverseOrNull(ctm);
                if (undo == null) {
                    LOGGER.log(Level.FINE,
                        "Page {0}: no OCR-fallback text where the transformation matrix cannot be undone", pageNumber);
                    continue;
                }
            }
            List<SynthesizedBlock> blocks = new ArrayList<>();
            for (TextChunk chunk : entry.getValue()) {
                SynthesizedBlock block = buildSynthesizedBlock(chunk, undo, fontName);
                blocks.add(block);
                tokensInsertedBefore[entry.getKey()] += block.tokens.size();
            }
            blocksBefore.put(entry.getKey(), blocks);
        }
        // An operator at original index k moves to k + shiftOfOperator[k].
        int[] shiftOfOperator = new int[originalLength + 1];
        int runningShift = 0;
        for (int i = 0; i <= originalLength; i++) {
            runningShift += tokensInsertedBefore[i];
            shiftOfOperator[i] = runningShift;
        }

        List<Object> finalTokens = new ArrayList<>(originalLength + runningShift);
        List<TextChunk> synthesizedChunks = new ArrayList<>();
        List<StreamInfo> synthesizedInfos = new ArrayList<>();
        for (int index = 0; index <= originalLength; index++) {
            List<SynthesizedBlock> blocksHere = blocksBefore.get(index);
            if (blocksHere != null) {
                for (SynthesizedBlock block : blocksHere) {
                    int blockStart = finalTokens.size();
                    finalTokens.addAll(block.tokens);
                    synthesizedInfos.add(
                        new StreamInfo(blockStart + block.showOperatorIndex, null, 0, block.textLength));
                    synthesizedChunks.add(block.chunk);
                }
            }
            if (index < originalLength) {
                finalTokens.add(originalTokens.get(index));
            }
        }

        // Before the new stream is registered: a font left on the page is harmless, an orphan stream is not.
        ensureOcrFallbackFont(page, fontName);
        COSDocument cosDocument = StaticResources.getDocument().getDocument();
        COSObject newContents = AutoTaggingProcessor.createContentsIndirect(cosDocument, finalTokens);

        // The new stream exists. Nothing the tagger reads has been changed until now: shift the
        // pre-existing StreamInfos, then give each synthesized chunk its own, in this order so the
        // shift never touches the new entries.
        remapExistingStreamInfoIndexes(objects, shiftOfOperator);
        for (int i = 0; i < synthesizedChunks.size(); i++) {
            synthesizedChunks.get(i).getStreamInfos().add(synthesizedInfos.get(i));
        }
        // Both the cached PDContentStream wrapper (what ChunksWriter.getTokens reads) and the
        // page dictionary's own /Contents key need updating — PDPage#getContent() returns a
        // cached field, not a live read of /Contents, so mutating only the dictionary would be
        // invisible to the later tagging pass.
        contentStream.setContents(newContents);
        page.getObject().setKey(ASAtom.CONTENTS, newContents);
        cosDocument.addChangedObject(page.getObject());
    }

    /**
     * The current transformation matrix before each token of the stream: what {@code q}, {@code Q}
     * and {@code cm} have made of it by then. It is the matrix a block inserted before that token
     * runs under. A {@code Q} with no {@code q} is ignored, and so is an operand that is not a
     * number, as in {@code PaintBounds}. The transforms are never changed once stored, so entries
     * can share an instance while the matrix does not change.
     *
     * @param tokens the page's content-stream tokens
     * @return the matrix before each token and after the last one, so one more entry than there are
     *     tokens
     */
    private static AffineTransform[] ctmBeforeEachToken(List<Object> tokens) {
        AffineTransform[] before = new AffineTransform[tokens.size() + 1];
        Deque<AffineTransform> saved = new ArrayDeque<>();
        AffineTransform current = new AffineTransform();
        List<Double> operands = new ArrayList<>();
        for (int i = 0; i < tokens.size(); i++) {
            before[i] = current;
            Object token = tokens.get(i);
            if (!(token instanceof Operator)) {
                if (token instanceof COSBase) {
                    Double number = ((COSBase) token).getReal();
                    if (number != null) {
                        operands.add(number);
                    }
                }
                continue;
            }
            String operator = ((Operator) token).getOperator();
            if (Operators.Q_GSAVE.equals(operator)) {
                saved.push(current);
            } else if (Operators.Q_GRESTORE.equals(operator)) {
                if (!saved.isEmpty()) {
                    current = saved.pop();
                }
            } else if (Operators.CM_CONCAT.equals(operator) && operands.size() >= 6) {
                // A cm with fewer than six numbers is ignored. The new matrix applies to a point
                // first and the matrix in force before it second, which is concatenate().
                int first = operands.size() - 6;
                AffineTransform next = new AffineTransform(current);
                next.concatenate(new AffineTransform(operands.get(first), operands.get(first + 1),
                    operands.get(first + 2), operands.get(first + 3), operands.get(first + 4),
                    operands.get(first + 5)));
                current = next;
            }
            // The operands belong to the operator just read; left in the list they would leak into
            // the next cm.
            operands.clear();
        }
        before[tokens.size()] = current;
        return before;
    }

    /**
     * @param transform the matrix to undo
     * @return the matrix that undoes it, or null when it has none or the result is not finite (a
     *     page can state a matrix whose inverse overflows)
     */
    private static AffineTransform inverseOrNull(AffineTransform transform) {
        try {
            AffineTransform inverse = transform.createInverse();
            double[] entries = new double[6];
            inverse.getMatrix(entries);
            for (double entry : entries) {
                if (!Double.isFinite(entry)) {
                    return null;
                }
            }
            return inverse;
        } catch (NoninvertibleTransformException e) {
            return null;
        }
    }

    /**
     * Remaps every key in {@code pendingByInsertIndex} forward to the nearest index that is both
     * outside any BT/ET (text object) span and outside any open (unpainted) path-construction
     * sequence in {@code originalTokens}, merging insertion lists together whenever more than one
     * original key lands on the same aligned boundary.
     *
     * <p>An insertion point is unsafe in three places:
     * <ul>
     *   <li>Inside an open BT: PDF forbids nesting a text object in another, and a reader then
     *   drops or misrenders the native text, although the inserted operators are invisible.</li>
     *   <li>In the middle of a path built over several construction operators (e.g.
     *   {@code m l l l h}) and painted only at the end (e.g. {@code f}): even a self-contained
     *   {@code q ... Q} block spliced in there has no defined meaning, and the shape is lost.
     *   Pages saved with "Print to PDF" draw headings and bullets as such paths.</li>
     *   <li>Inside a BMC/BDC ... EMC marked-content span: the inserted block would be nested in
     *   unrelated marked content instead of staying top-level.</li>
     * </ul>
     * BT/ET is not nestable per spec (at most one is open at a time) and a path is either open or
     * not, so a single forward scan tracking those two as booleans is enough to find every span's end.
     * Marked content *is* nestable, so that's tracked as a depth counter instead of a boolean.
     *
     * @param originalTokens the page's content-stream tokens before any insertion
     * @param pendingByInsertIndex the chunks to insert, keyed by the token index they are anchored to
     * @return the same chunks keyed by the nearest safe token index at or after their anchor
     */
    private static Map<Integer, List<TextChunk>> alignToTopLevelBoundaries(
            List<Object> originalTokens, Map<Integer, List<TextChunk>> pendingByInsertIndex) {
        int originalLength = originalTokens.size();
        boolean[] safeToInsertBefore = new boolean[originalLength + 1];
        boolean inTextObject = false;
        boolean pathOpen = false;
        int markedContentDepth = 0;
        safeToInsertBefore[0] = true;
        for (int i = 0; i < originalLength; i++) {
            Object token = originalTokens.get(i);
            if (token instanceof Operator) {
                String operatorName = ((Operator) token).getOperator();
                if (Operators.BT.equals(operatorName)) {
                    inTextObject = true;
                } else if (Operators.ET.equals(operatorName)) {
                    inTextObject = false;
                } else if (PATH_CONSTRUCTION_OPERATORS.contains(operatorName)) {
                    pathOpen = true;
                } else if (PATH_PAINTING_OPERATORS.contains(operatorName)) {
                    pathOpen = false;
                } else if (Operators.BMC.equals(operatorName) || Operators.BDC.equals(operatorName)) {
                    markedContentDepth++;
                } else if (Operators.EMC.equals(operatorName)) {
                    // A stray EMC in a malformed stream must not leave the depth negative, which would
                    // make every later insertion point unsafe.
                    markedContentDepth = Math.max(0, markedContentDepth - 1);
                }
            }
            safeToInsertBefore[i + 1] = !inTextObject && !pathOpen && markedContentDepth == 0;
        }

        Map<Integer, List<TextChunk>> aligned = new HashMap<>();
        for (Map.Entry<Integer, List<TextChunk>> entry : pendingByInsertIndex.entrySet()) {
            int target = Math.max(0, Math.min(entry.getKey(), originalLength));
            while (target < originalLength && !safeToInsertBefore[target]) {
                target++;
            }
            aligned.computeIfAbsent(target, k -> new ArrayList<>()).addAll(entry.getValue());
        }
        return aligned;
    }

    /**
     * Gives every pre-existing, main-content-stream StreamInfo reachable from {@code objects} (text,
     * image, and formula alike — see {@link #forEachIObject}) the operator index it has in the
     * rewritten stream, via {@code shiftOfOperator} (see {@link #rewritePageContentStream}).
     * Entries scoped to a Form XObject's own stream ({@code xObjectName != null}) are left alone,
     * since their indices are relative to a stream this method never touches.
     *
     * <p>{@code StreamInfo.operatorIndex} is final, so each moved StreamInfo is replaced in its
     * chunk's list by a copy with the new index. One copy is made per original instance and used
     * wherever that instance appeared, so chunks that share a StreamInfo still share it, and a copy
     * is never moved a second time. No MCID is assigned yet at this point (the tagger does that
     * later, when it reads these lists), and the copy keeps every other field of the original.
     *
     * @param objects the page's content tree
     * @param shiftOfOperator for each original operator index, how far the insertions move it
     */
    private static void remapExistingStreamInfoIndexes(List<IObject> objects, int[] shiftOfOperator) {
        Map<StreamInfo, StreamInfo> copyOf = new IdentityHashMap<>();
        Set<StreamInfo> copies = Collections.newSetFromMap(new IdentityHashMap<>());
        forEachIObject(objects, obj -> {
            List<StreamInfo> streamInfos = obj.getStreamInfos();
            for (int i = 0; i < streamInfos.size(); i++) {
                StreamInfo streamInfo = streamInfos.get(i);
                if (streamInfo.getXObjectName() != null || copies.contains(streamInfo)) {
                    continue;
                }
                int original = streamInfo.getOperatorIndex();
                if (original < 0 || original >= shiftOfOperator.length) {
                    continue;
                }
                int shifted = original + shiftOfOperator[original];
                if (shifted == original) {
                    continue;
                }
                StreamInfo copy = copyOf.computeIfAbsent(streamInfo, info -> new StreamInfo(shifted,
                    info.getXObjectName(), info.getXImageObjectKey(), info.getStartIndex(), info.getEndIndex(),
                    info.getLength(), info.getMcid()));
                copies.add(copy);
                streamInfos.set(i, copy);
            }
        });
    }

    /**
     * Builds the invisible text-showing operator sequence for one chunk. The caller splices it into
     * the page's new content stream (see {@link #rewritePageContentStream}) and points the chunk's
     * {@link StreamInfo} at the {@code Tj} operator, which is how {@code ChunksWriter.processTokens}
     * indexes operators when it later re-parses the serialized stream.
     *
     * <p>ASCII-only: non-ASCII characters become {@code '?'}, because the non-embedded Standard-14
     * font has no wider encoding. Embedding a font for full Unicode is out of scope here.
     *
     * <p>Wrapped in {@code q ... Q}, not just {@code BT ... ET}: font ({@code Tf}) and rendering
     * mode ({@code Tr}) are graphics state and survive {@code ET}. Without {@code q}/{@code Q} the
     * {@code 3 Tr} (invisible) would leak into the native content that follows and hide it.
     *
     * <p>The chunk's position is in page coordinates, so where a {@code cm} is in force at the
     * insertion point the block starts with the matrix that undoes it (inside the {@code q}, so it
     * ends with the block).
     *
     * @param chunk the OCR-fallback chunk; its position comes from its bounding box
     * @param undoCtm the inverse of the transformation matrix at the insertion point, or null when
     *     that matrix is the identity
     * @param fontName the page's font resource name for the fallback font
     * @return the tokens, and where the {@code Tj} operator is among them
     */
    private static SynthesizedBlock buildSynthesizedBlock(TextChunk chunk, AffineTransform undoCtm,
            ASAtom fontName) {
        String text = toAsciiOrReplacementChar(chunk.getValue());
        List<Object> tokens = new ArrayList<>();
        tokens.add(Operator.getOperator(Operators.Q_GSAVE));
        if (undoCtm != null) {
            double[] entries = new double[6]; // a b c d e f, the order cm takes
            undoCtm.getMatrix(entries);
            for (double entry : entries) {
                tokens.add(COSReal.construct(entry).getDirectBase());
            }
            tokens.add(Operator.getOperator(Operators.CM_CONCAT));
        }
        tokens.add(Operator.getOperator(Operators.BT));
        tokens.add(COSName.construct(fontName).getDirectBase());
        tokens.add(COSReal.construct(OCR_FALLBACK_FONT_SIZE).getDirectBase());
        tokens.add(Operator.getOperator(Operators.TF));
        tokens.add(COSInteger.construct(INVISIBLE_TEXT_RENDER_MODE).getDirectBase());
        tokens.add(Operator.getOperator(Operators.TR));
        // Text state outlives ET: spacing, scaling and rise set by earlier native text would shift or
        // stretch this text, so each is set to its default.
        addTextStateReset(tokens);
        tokens.add(COSReal.construct(1).getDirectBase());
        tokens.add(COSReal.construct(0).getDirectBase());
        tokens.add(COSReal.construct(0).getDirectBase());
        tokens.add(COSReal.construct(1).getDirectBase());
        tokens.add(COSReal.construct(chunk.getLeftX()).getDirectBase());
        tokens.add(COSReal.construct(chunk.getBottomY()).getDirectBase());
        tokens.add(Operator.getOperator(Operators.TM));
        tokens.add(COSString.construct(text.getBytes(StandardCharsets.US_ASCII), false).getDirectBase());
        int showOperatorIndex = tokens.size();
        tokens.add(Operator.getOperator(Operators.TJ_SHOW));
        tokens.add(Operator.getOperator(Operators.ET));
        tokens.add(Operator.getOperator(Operators.Q_GRESTORE));
        return new SynthesizedBlock(chunk, tokens, showOperatorIndex, text.length());
    }

    /**
     * Sets character spacing, word spacing, horizontal scaling and text rise to their defaults.
     *
     * @param tokens the block being built; the operators are appended to it
     */
    private static void addTextStateReset(List<Object> tokens) {
        tokens.add(COSReal.construct(0).getDirectBase());
        tokens.add(Operator.getOperator(CHAR_SPACING_OPERATOR));
        tokens.add(COSReal.construct(0).getDirectBase());
        tokens.add(Operator.getOperator(WORD_SPACING_OPERATOR));
        tokens.add(COSReal.construct(100).getDirectBase());
        tokens.add(Operator.getOperator(HORIZONTAL_SCALING_OPERATOR));
        tokens.add(COSReal.construct(0).getDirectBase());
        tokens.add(Operator.getOperator(TEXT_RISE_OPERATOR));
    }

    /**
     * Picks the font resource name the synthesized text will use: {@link #OCR_FALLBACK_FONT_NAME}, or
     * that name with a number after it when the page already has a font under it (say, a document
     * this tool has converted before), so the text is never shown in the page's own font.
     *
     * @param page the page that will show the synthesized text
     * @return a name no font on the page uses
     */
    private static ASAtom chooseOcrFallbackFontName(PDPage page) {
        COSObject fonts = fontDictionaryOf(page);
        ASAtom name = OCR_FALLBACK_FONT_NAME;
        if (fonts == null || fonts.empty()) {
            return name;
        }
        // getKey gives an empty object, not null, for a name nothing uses. A Helvetica already under the
        // name (left by an earlier conversion, or added through a /Font dictionary pages share) is reused.
        for (int n = 1; !fonts.getKey(name).empty() && !isHelvetica(fonts.getKey(name)); n++) {
            name = ASAtom.getASAtom(OCR_FALLBACK_FONT_NAME.getValue() + n);
        }
        return name;
    }

    /**
     * @param page the page whose font resources are wanted
     * @return the page's {@code /Font} dictionary (inherited included), or null when it has none
     */
    private static COSObject fontDictionaryOf(PDPage page) {
        PDResources resources = page.getResources();
        return resources == null ? null : resources.getObject().getKey(FONT);
    }

    private static boolean isHelvetica(COSObject font) {
        return TYPE1.equals(font.getNameKey(SUBTYPE)) && HELVETICA.equals(font.getNameKey(BASE_FONT));
    }

    /**
     * Adds a minimal Standard-14 Helvetica font resource under {@code fontName} to the page.
     *
     * <p>If the page has no {@code /Resources} of its own (inherited from an ancestor /Pages node,
     * or missing entirely), {@link #localizePageResources} gives it a page-owned copy first, so the
     * font is not added to the resources that sibling pages share.
     *
     * @param page the page that will show the synthesized text
     * @param fontName the name from {@link #chooseOcrFallbackFontName}, which no font on the page has
     */
    private static void ensureOcrFallbackFont(PDPage page, ASAtom fontName) {
        PDResources resources = page.getResources();
        COSObject existingFonts = fontDictionaryOf(page);
        if (existingFonts != null && !existingFonts.empty() && !existingFonts.getKey(fontName).empty()) {
            return; // chooseOcrFallbackFontName only leaves a name that is taken when it holds Helvetica
        }
        if (resources == null || Boolean.TRUE.equals(page.isInheritedResources())) {
            resources = localizePageResources(page, resources);
        }
        COSObject resourcesObj = resources.getObject();
        COSObject fontDictObj = resourcesObj.getKey(FONT);
        if (fontDictObj == null || fontDictObj.empty()) {
            fontDictObj = COSDictionary.construct();
            resourcesObj.setKey(FONT, fontDictObj);
        }
        COSObject fontEntry = COSDictionary.construct();
        fontEntry.setKey(ASAtom.TYPE, COSName.construct(FONT));
        fontEntry.setKey(SUBTYPE, COSName.construct(TYPE1));
        fontEntry.setKey(BASE_FONT, COSName.construct(HELVETICA));
        fontDictObj.setKey(fontName, fontEntry);
    }

    /**
     * Gives {@code page} its own {@code /Resources} dictionary — a copy of {@code inherited} (or
     * empty, if the page had none) — and assigns it via {@code page.setResources}, which also
     * writes the page's own {@code /Resources} key. Top-level entries are copied by reference
     * (their targets aren't mutated, so sharing them back is fine); {@code /Font} is deep-copied
     * one level so {@link #ensureOcrFallbackFont}'s write can't land in a Font dict another page
     * still shares.
     *
     * @param page the page to give its own resources
     * @param inherited the resources the page currently resolves to, or null if it has none
     * @return the page's new own resources
     */
    private static PDResources localizePageResources(PDPage page, PDResources inherited) {
        COSObject localResourcesObj = COSDictionary.construct();
        if (inherited != null) {
            COSObject inheritedObj = inherited.getObject();
            for (ASAtom key : inheritedObj.getKeySet()) {
                localResourcesObj.setKey(key, inheritedObj.getKey(key));
            }
            COSObject inheritedFontDict = inheritedObj.getKey(FONT);
            if (inheritedFontDict != null && !inheritedFontDict.empty()) {
                COSObject localFontDict = COSDictionary.construct();
                for (ASAtom fontName : inheritedFontDict.getKeySet()) {
                    localFontDict.setKey(fontName, inheritedFontDict.getKey(fontName));
                }
                localResourcesObj.setKey(FONT, localFontDict);
            }
        }
        PDResources localResources = new PDResources(localResourcesObj);
        page.setResources(localResources);
        return localResources;
    }

    /**
     * Whether the non-embedded Standard-14 font can show this character.
     *
     * @param c the character to test
     * @return true for printable ASCII, 0x20 to 0x7E
     */
    private static boolean isPrintableAscii(char c) {
        return c >= PRINTABLE_ASCII_MIN && c <= PRINTABLE_ASCII_MAX;
    }

    /**
     * Replaces every character outside printable ASCII with {@code '?'}. A non-embedded Standard-14
     * base font's default encoding (used by {@link #buildSynthesizedBlock}) has no broader
     * coverage — full Unicode font embedding is out of scope
     * here.
     *
     * @param text the text to convert, or null
     * @return the text with each character outside printable ASCII replaced; empty for null
     */
    private static String toAsciiOrReplacementChar(String text) {
        if (text == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            sb.append(isPrintableAscii(c) ? c : REPLACEMENT_CHAR);
        }
        return sb.toString();
    }
}
