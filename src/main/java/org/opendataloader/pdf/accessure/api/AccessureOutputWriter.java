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
package org.opendataloader.pdf.accessure.api;

import org.opendataloader.pdf.accessure.html.FormattedHtmlGenerator;
import org.opendataloader.pdf.accessure.tagging.engine.AutoTaggingProcessor;
import org.opendataloader.pdf.accessure.tagging.engine.HybridTaggingPreparation;
import org.opendataloader.pdf.api.Config;
import org.opendataloader.pdf.api.OutputWriter;
import org.opendataloader.pdf.processors.ExtractionResult;
import org.verapdf.tools.StaticResources;

import java.io.File;
import java.io.IOException;

/**
 * Writes the outputs of an extraction: those of opendataloader-pdf-core and those of this
 * library.
 *
 * <pre>{@code
 * try (ExtractionResult extraction = DocumentProcessor.extractContents(input, config)) {
 *     AccessureOutputWriter.writeOutputs(input, extraction, config, accessureConfig);
 * }
 * }</pre>
 */
public final class AccessureOutputWriter {

    private AccessureOutputWriter() {
    }

    /**
     * Writes the outputs that the two configs ask for. The extraction stays open.
     *
     * <ul>
     *   <li>Tagged PDF: the tagging engine of this library writes it, after the outputs of core.
     *   Core writes no tagged PDF here. Tagged PDF is not written to stdout.</li>
     *   <li>Formatted HTML: core writes its outputs with HTML on, so that the images and links
     *   of the HTML are prepared as for its own HTML. Then formatted HTML replaces
     *   {@code <name>.html}. Formatted HTML is not written to stdout.</li>
     * </ul>
     *
     * <p>{@code config} is changed during the call and then set back, so one config is not for
     * concurrent calls.
     */
    public static void writeOutputs(String inputPdfName, ExtractionResult extraction, Config config,
                                    AccessureConfig accessureConfig) throws IOException {
        boolean formattedHtml = accessureConfig.isGenerateFormattedHtml() && !config.isOutputStdout();
        boolean html = config.isGenerateHtml();
        boolean coreTaggedPdf = config.isGenerateTaggedPDF();
        boolean taggedPdf = (coreTaggedPdf || accessureConfig.isGenerateTaggedPdf()) && !config.isOutputStdout();
        config.setGenerateHtml(html || formattedHtml);
        config.setGenerateTaggedPDF(false);
        try {
            if (taggedPdf && config.isHybridEnabled()) {
                // Before the outputs of core, so that their text sources say "outlines" where step 1 finds
                // outlines, as when core prepared the extraction itself.
                HybridTaggingPreparation.prepare(extraction.getContents(), extraction.getElementMetadata(),
                    inputPdfName, config.getPassword());
            }
            OutputWriter.writeOutputs(inputPdfName, extraction, config);
            if (taggedPdf) {
                AutoTaggingProcessor.createTaggedPDF(new File(inputPdfName), config.getOutputFolder(),
                    StaticResources.getDocument(), extraction.getContents());
            }
            if (formattedHtml) {
                writeFormattedHtml(inputPdfName, extraction, config);
            }
        } finally {
            config.setGenerateHtml(html);
            config.setGenerateTaggedPDF(coreTaggedPdf);
        }
    }

    private static void writeFormattedHtml(String inputPdfName, ExtractionResult extraction, Config config)
            throws IOException {
        try (FormattedHtmlGenerator generator = new FormattedHtmlGenerator(new File(inputPdfName), config)) {
            generator.writeToHtml(extraction.getContents());
        }
    }
}
