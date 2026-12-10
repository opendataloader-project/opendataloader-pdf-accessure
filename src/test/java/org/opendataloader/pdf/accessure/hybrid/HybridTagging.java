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
package org.opendataloader.pdf.accessure.hybrid;

import org.opendataloader.pdf.accessure.api.AccessureConfig;
import org.opendataloader.pdf.accessure.api.AccessureOutputWriter;
import org.opendataloader.pdf.api.Config;
import org.opendataloader.pdf.processors.DocumentProcessor;
import org.opendataloader.pdf.processors.ExtractionResult;

import java.io.IOException;

/**
 * Runs a conversion of the hybrid tests as the CLI of this library does: core extracts, and
 * {@link AccessureOutputWriter} writes the outputs of core and the tagged PDF of this library.
 *
 * <p>The tests came from opendataloader-pdf-core 2.5.25, where core wrote the tagged PDF and, in hybrid mode,
 * prepared the extraction for it: text drawn as outlines got the paths that draw it, and OCR text got invisible
 * copies in the content stream, but only when its tagged PDF setting was on. Each test runs twice: with that
 * setting on during the extraction, so that core prepares as before, and off, so that this library prepares.
 */
final class HybridTagging {

    private HybridTagging() {
    }

    /**
     * As {@code DocumentProcessor.processFile} of core: the tagged PDF of this library when the config asks for
     * a tagged PDF, else core alone.
     *
     * @param pdf          the input PDF
     * @param config       the config of the test; its tagged PDF setting says whether a tagged PDF is wanted
     * @param corePrepares whether core's tagged PDF setting is on during the extraction
     */
    static void processFile(String pdf, Config config, boolean corePrepares) throws IOException {
        boolean tagged = config.isGenerateTaggedPDF();
        if (!tagged) {
            DocumentProcessor.processFile(pdf, config);
            return;
        }
        AccessureConfig accessureConfig = new AccessureConfig();
        accessureConfig.setGenerateTaggedPdf(true);
        config.setGenerateTaggedPDF(corePrepares);
        try (ExtractionResult extraction = DocumentProcessor.extractContents(pdf, config)) {
            AccessureOutputWriter.writeOutputs(pdf, extraction, config, accessureConfig);
        } finally {
            config.setGenerateTaggedPDF(tagged);
        }
    }
}
