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

import org.verapdf.wcag.algorithms.entities.content.TextChunk;
import org.verapdf.wcag.algorithms.entities.geometry.BoundingBox;

/**
 * Text the page draws as graphics, not as text: letters filled as outlines,
 * read by OCR.
 *
 * <p>Its value is what OCR read, and its stream infos are the paint operators
 * that draw it. The tagger marks those operators as the element's content and
 * gives the element the value as /ActualText, which is what a reader hears;
 * the operators themselves carry no text a reader could extract.
 *
 * <p>{@link HybridTaggingPreparation} makes them for a hybrid extraction of core. A caller that
 * builds the contents of a page itself makes one for each text it reads off outlines, adds the
 * operators that {@link PagePaints#takeInside} gives for its box to {@link #getStreamInfos()},
 * and puts it in a text line of the node. The tagger then tags the node as above.
 *
 * <p>It started as a copy of the class of opendataloader-pdf-core 2.5.25, whose hybrid mode gave
 * the outlines to the text for its own tagged PDF.
 */
public final class DrawnTextChunk extends TextChunk {

    /** A size for the line's geometry; the drawing has no font. */
    private static final double FONT_SIZE = 12.0;

    /**
     * A chunk with no stream infos yet.
     *
     * @param boundingBox where the page draws the text
     * @param text        what OCR read, the /ActualText of the element
     */
    public DrawnTextChunk(BoundingBox boundingBox, String text) {
        super(boundingBox, text, FONT_SIZE, FONT_SIZE);
        adjustSymbolEndsToBoundingBox(null);
    }
}
