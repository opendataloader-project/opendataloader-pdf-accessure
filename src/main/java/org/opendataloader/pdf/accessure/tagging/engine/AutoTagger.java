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

import org.opendataloader.pdf.api.Config;
import org.opendataloader.pdf.api.OpenDataLoaderPDF;
import org.opendataloader.pdf.processors.DocumentProcessor;
import org.opendataloader.pdf.processors.ExtractionResult;
import org.verapdf.pd.PDDocument;
import org.verapdf.tools.StaticResources;

import java.io.File;
import java.io.IOException;
import java.util.Map;

/**
 * Public API for standalone PDF auto-tagging.
 *
 * <p>Returns an in-memory tagged {@link PDDocument} without writing intermediate files.
 * Use {@link OpenDataLoaderPDF#processFile} for the full extraction + output pipeline.
 *
 * <p>Example usage:
 * <pre>{@code
 * Config config = new Config();
 * config.setHybrid("docling-fast");
 *
 * try (TaggingResult result = AutoTagger.tag("input.pdf", config, null)) {
 *     PDDocument tagged = result.getDocument();
 *     // use tagged document...
 *     result.saveTo("output_tagged.pdf");
 * }
 * AutoTagger.shutdown();
 * }</pre>
 */
public final class AutoTagger {

    private AutoTagger() {
    }

    /**
     * Extract content from a PDF and produce a tagged PDF document in-memory.
     * Output format flags in config are ignored — this method only produces
     * a tagged PDDocument.
     *
     * @param inputPdf path to the input PDF file
     * @param config   configuration (extraction + hybrid fields are used;
     *                 output format flags are ignored)
     * @return result containing the tagged PDDocument and timing metadata
     * @throws IOException if unable to read or process the PDF
     */
    public static TaggingResult tag(String inputPdf, Config config, Float pdfVersion) throws IOException {
        ExtractionResult extraction = DocumentProcessor.extractContents(inputPdf, config);
        try {
            if (config.isHybridEnabled()) {
                HybridTaggingPreparation.prepare(extraction.getContents(), extraction.getElementMetadata(), inputPdf,
                    config.getPassword());
            }
            return tagPrepared(extraction, pdfVersion);
        } catch (Throwable failure) {
            // The caller gets no TaggingResult to close.
            extraction.close();
            throw failure;
        }
    }

    /**
     * Extracts and tags a PDF, then saves it as {@code <input-name>_tagged.pdf} in the folder from
     * {@code config}.
     * The folder must already exist. The returned result remains open so callers can inspect tag counts
     * or use the in-memory document; close it when finished.
     *
     * @param inputPdf path to the input PDF file
     * @param config extraction, hybrid, and output-folder configuration
     * @param pdfVersion PDF version to tag for, or {@code null} to use the document's version
     * @return the tagged document, timings, and per-type tag counts
     * @throws IOException if unable to read, tag, or save the PDF
     */
    public static TaggingResult tagAndSave(String inputPdf, Config config, Float pdfVersion) throws IOException {
        String outputFolder = config.getOutputFolder();
        if (outputFolder == null || outputFolder.trim().isEmpty()) {
            throw new IllegalArgumentException("config output folder must not be blank");
        }
        String outputFileName = AutoTaggingProcessor.getTaggedPdfOutputPath(new File(inputPdf), outputFolder);
        TaggingResult result = tag(inputPdf, config, pdfVersion);
        boolean saved = false;
        try {
            result.saveTo(outputFileName);
            saved = true;
            return result;
        } finally {
            if (!saved) {
                result.close();
            }
        }
    }

    /**
     * Tag a PDF document from a previously computed {@link ExtractionResult}.
     * Use this when you need both tagged PDF and other output formats from the
     * same extraction — call {@link DocumentProcessor#extractContents} once,
     * then pass the result here and to other output generators.
     *
     * <p>The returned result uses the document of the extraction. Close it before
     * you close the extraction.
     *
     * @param extraction pre-computed extraction result
     * @return result containing the tagged PDDocument and timing metadata
     * @throws IOException if unable to tag the document
     */
    public static TaggingResult tag(ExtractionResult extraction, Float pdfVersion) throws IOException {
        if (extraction.getHybridTimings() != null
                || (extraction.getElementMetadata() != null && !extraction.getElementMetadata().isEmpty())) {
            // A hybrid extraction. Without the input file, the text that the pages draw is not read again: OCR text
            // gets a copy only where no extracted text lies.
            HybridTaggingPreparation.prepare(extraction.getContents(), extraction.getElementMetadata(), null, null);
        }
        return tagPrepared(extraction, pdfVersion);
    }

    /**
     * Tags the contents of an extraction as they are, with no {@link HybridTaggingPreparation}: for a caller that
     * builds the contents itself. Close the result before the extraction.
     */
    public static TaggingResult tagAsIs(ExtractionResult extraction, Float pdfVersion) throws IOException {
        return tagPrepared(extraction, pdfVersion);
    }

    /** Tags an extraction that {@link HybridTaggingPreparation} has prepared, if it is a hybrid one. */
    private static TaggingResult tagPrepared(ExtractionResult extraction, Float pdfVersion) throws IOException {
        long t0 = System.nanoTime();
        PDDocument document = StaticResources.getDocument();
        Map<String, Integer> tagCounts =
            AutoTaggingProcessor.tagDocumentAndGetTagCounts(document, extraction.getContents(), pdfVersion);
        long taggingNs = System.nanoTime() - t0;

        return new TaggingResult(document, extraction.getExtractionNs(), taggingNs,
            extraction.getHybridTimings(), extraction.getElementMetadata(), tagCounts);
    }

    /**
     * Release hybrid client resources. Call when processing is complete.
     */
    public static void shutdown() {
        OpenDataLoaderPDF.shutdown();
    }
}
