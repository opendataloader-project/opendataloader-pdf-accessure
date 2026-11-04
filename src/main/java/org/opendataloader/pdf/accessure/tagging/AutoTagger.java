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
 * <p>The tagging engine of opendataloader-pdf-core does the work. A caller uses this class
 * instead of {@code org.opendataloader.pdf.api.AutoTagger}, so it does not change when the
 * engine moves into this library.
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
     * Extracts the contents of a PDF and tags its document.
     *
     * @param inputPdf   the path of the PDF
     * @param config     the extraction options; the output formats are ignored
     * @param pdfVersion the PDF version to tag for, or null for the version of the document
     * @return the tagged document; the caller closes it
     * @throws IOException if the PDF cannot be read or tagged
     */
    public static TaggingResult tag(String inputPdf, Config config, Float pdfVersion) throws IOException {
        return new TaggingResult(org.opendataloader.pdf.api.AutoTagger.tag(inputPdf, config, pdfVersion));
    }

    /**
     * Tags the document of an extraction. Use this to write tagged PDF and other formats from
     * one extraction. Close the result before the extraction.
     *
     * @param extraction the extraction
     * @param pdfVersion the PDF version to tag for, or null for the version of the document
     * @return the tagged document; the caller closes it
     * @throws IOException if the document cannot be tagged
     */
    public static TaggingResult tag(ExtractionResult extraction, Float pdfVersion) throws IOException {
        return new TaggingResult(org.opendataloader.pdf.api.AutoTagger.tag(extraction, pdfVersion));
    }

    /** Releases the hybrid client resources. Call it when processing is complete. */
    public static void shutdown() {
        org.opendataloader.pdf.api.AutoTagger.shutdown();
    }
}
