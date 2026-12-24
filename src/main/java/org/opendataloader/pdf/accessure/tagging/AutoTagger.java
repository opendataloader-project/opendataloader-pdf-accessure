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

import org.opendataloader.pdf.api.Config;
import org.opendataloader.pdf.processors.ExtractionResult;

import java.io.IOException;

/**
 * Tags a PDF in memory: it adds a structure tree and marked content to the document.
 *
 * <p>The tagging engine of this library ({@code org.opendataloader.pdf.accessure.tagging.engine})
 * does the work. A caller uses this class, not the engine, so it does not change when the
 * engine changes.
 *
 * <pre>{@code
 * try (ExtractionResult extraction = DocumentProcessor.extractContents("input.pdf", config);
 *      TaggingResult tagged = AutoTagger.tag(extraction, null)) {
 *     tagged.saveTo("input_tagged.pdf");
 * }
 * }</pre>
 */
public final class AutoTagger {

    private AutoTagger() {
    }

    /**
     * Extracts the contents of a PDF and tags its document. The output formats of {@code config} are
     * ignored, and a null {@code pdfVersion} tags for the version of the document. The caller closes
     * the result.
     */
    public static TaggingResult tag(String inputPdf, Config config, Float pdfVersion) throws IOException {
        return new TaggingResult(
            org.opendataloader.pdf.accessure.tagging.engine.AutoTagger.tag(inputPdf, config, pdfVersion));
    }

    /**
     * Extracts and tags a PDF, then saves it as {@code <input-name>_tagged.pdf} in the output folder from
     * {@code config}.
     * The returned result remains open for access to the tagged document and tag counts; close it when finished.
     */
    public static TaggingResult tagAndSave(String inputPdf, Config config, Float pdfVersion) throws IOException {
        return new TaggingResult(
            org.opendataloader.pdf.accessure.tagging.engine.AutoTagger.tagAndSave(inputPdf, config, pdfVersion));
    }

    /**
     * Tags the document of an extraction, to write tagged PDF and other formats from one extraction.
     * A null {@code pdfVersion} tags for the version of the document. Close the result before the
     * extraction.
     *
     * <p>An extraction with hybrid timings or element metadata is taken for a hybrid extraction of
     * core, and is prepared for tagging first: text drawn as outlines gets its paths, and OCR text
     * that the page does not draw gets an invisible copy in the content stream.
     *
     * <p>Text chunk stream infos are updated with their tagged MCIDs. A chunk that crosses a link
     * boundary can have its stream infos replaced by separate ranges, each with its own MCID.
     */
    public static TaggingResult tag(ExtractionResult extraction, Float pdfVersion) throws IOException {
        return new TaggingResult(org.opendataloader.pdf.accessure.tagging.engine.AutoTagger.tag(extraction,
            pdfVersion));
    }

    /**
     * As {@link #tag(ExtractionResult, Float)}, but tags the contents as they are, with no preparation
     * for hybrid mode. For a caller that builds the contents of the pages itself, with a layout backend
     * of its own, and gives text drawn as outlines its paths with
     * {@link org.opendataloader.pdf.accessure.tagging.engine.DrawnTextChunk}: its extraction can carry
     * hybrid timings, and the preparation would change its contents.
     */
    public static TaggingResult tagAsIs(ExtractionResult extraction, Float pdfVersion) throws IOException {
        return new TaggingResult(org.opendataloader.pdf.accessure.tagging.engine.AutoTagger.tagAsIs(extraction,
            pdfVersion));
    }

    /** Releases the hybrid client resources. Call it when processing is complete. */
    public static void shutdown() {
        org.opendataloader.pdf.accessure.tagging.engine.AutoTagger.shutdown();
    }
}
