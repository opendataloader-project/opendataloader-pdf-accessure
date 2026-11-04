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

/**
 * The outputs of this library. The other options and outputs are those of the
 * {@link org.opendataloader.pdf.api.Config} of opendataloader-pdf-core, which
 * {@link AccessureOutputWriter} takes beside this one.
 */
public class AccessureConfig {

    private boolean generateTaggedPdf = false;
    private boolean generateFormattedHtml = false;

    /** Whether to write {@code <name>_tagged.pdf}: the PDF with a structure tree. */
    public boolean isGenerateTaggedPdf() {
        return generateTaggedPdf;
    }

    /**
     * Sets whether to write {@code <name>_tagged.pdf}. An encrypted PDF cannot be tagged.
     *
     * @param generateTaggedPdf true to write it
     */
    public void setGenerateTaggedPdf(boolean generateTaggedPdf) {
        this.generateTaggedPdf = generateTaggedPdf;
    }

    /**
     * Whether the HTML output is formatted HTML. Formatted HTML is written to
     * {@code <name>.html}, also when the HTML format is not selected.
     */
    public boolean isGenerateFormattedHtml() {
        return generateFormattedHtml;
    }

    /**
     * Sets whether the HTML output is formatted HTML (see {@link #isGenerateFormattedHtml()}).
     *
     * @param generateFormattedHtml true for formatted HTML
     */
    public void setGenerateFormattedHtml(boolean generateFormattedHtml) {
        this.generateFormattedHtml = generateFormattedHtml;
    }
}
