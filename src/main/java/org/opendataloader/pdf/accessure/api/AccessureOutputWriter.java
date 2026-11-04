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
import org.opendataloader.pdf.api.Config;
import org.opendataloader.pdf.api.OutputWriter;
import org.opendataloader.pdf.processors.ExtractionResult;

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
     * Writes the outputs that the two configs select.
     *
     * <ul>
     *   <li>Tagged PDF: the tagging engine of opendataloader-pdf-core writes it, in its place
     *   among the other outputs of core.</li>
     *   <li>Formatted HTML: core writes its outputs with HTML on, so that the images and links
     *   of the HTML are prepared as for its own HTML. Then formatted HTML replaces
     *   {@code <name>.html}. Formatted HTML is not written to stdout.</li>
     * </ul>
     *
     * <p>{@code config} is changed while the outputs are written and then set back, so one
     * config is not for concurrent calls.
     *
     * @param inputPdfName    the path of the input PDF
     * @param extraction      the extraction of that PDF; it stays open
     * @param config          the options and outputs of core
     * @param accessureConfig the outputs of this library
     * @throws IOException if an output cannot be written
     */
    public static void writeOutputs(String inputPdfName, ExtractionResult extraction, Config config,
                                    AccessureConfig accessureConfig) throws IOException {
        boolean html = config.isGenerateHtml();
        boolean taggedPdf = config.isGenerateTaggedPDF();
        boolean formattedHtml = accessureConfig.isGenerateFormattedHtml() && !config.isOutputStdout();
        config.setGenerateHtml(html || formattedHtml);
        config.setGenerateTaggedPDF(taggedPdf || accessureConfig.isGenerateTaggedPdf());
        try {
            OutputWriter.writeOutputs(inputPdfName, extraction, config);
            if (formattedHtml) {
                try (FormattedHtmlGenerator generator = new FormattedHtmlGenerator(new File(inputPdfName), config)) {
                    generator.writeToHtml(extraction.getContents());
                }
            }
        } finally {
            config.setGenerateHtml(html);
            config.setGenerateTaggedPDF(taggedPdf);
        }
    }
}
