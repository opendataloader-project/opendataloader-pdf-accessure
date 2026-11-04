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
package org.opendataloader.pdf.accessure;

import org.opendataloader.pdf.api.Config;

import java.io.File;
import java.nio.file.Path;
import java.nio.file.Paths;

/** The sample PDFs of the tests, from the samples of opendataloader-pdf. */
public final class TestPdfs {

    /** A paper with headings, lists, tables, figures and captions over 15 pages. */
    public static final String PAPER = path("1901.03003.pdf");
    /** One page of text. */
    public static final String LOREM = path("lorem.pdf");
    /** One heading in Helvetica (the text has a line through it, which core does not detect). */
    public static final String HEADING = path("strikethrough.pdf");
    /** A PDF that opens only with a password. */
    public static final String PASSWORD_PROTECTED = path("password-protected.pdf");

    private TestPdfs() {
    }

    private static String path(String name) {
        return new File("src/test/resources/pdf/" + name).getAbsolutePath();
    }

    /** A config that writes no output but those a test turns on, to {@code folder}. */
    public static Config noOutputs(Path folder) {
        Config config = new Config();
        config.setOutputFolder(folder.toString());
        config.setGenerateJSON(false);
        return config;
    }

    /** The name of the PDF without its extension. */
    public static String baseName(String pdf) {
        String name = Paths.get(pdf).getFileName().toString();
        return name.substring(0, name.length() - ".pdf".length());
    }
}
