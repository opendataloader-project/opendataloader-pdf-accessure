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
package org.opendataloader.pdf.accessure.cli;

import org.apache.commons.cli.CommandLine;
import org.apache.commons.cli.Option;
import org.apache.commons.cli.Options;
import org.opendataloader.pdf.accessure.api.AccessureConfig;
import org.opendataloader.pdf.api.cli.CLIOptions;

/**
 * The command line options of this library, beside those of opendataloader-pdf-core
 * ({@link CLIOptions}). {@code --format tagged-pdf} is a value of a core option: core reads it into
 * its config, and {@link org.opendataloader.pdf.accessure.api.AccessureOutputWriter} writes it.
 */
public final class AccessureOptions {

    public static final String FORMATTED_HTML_LONG_OPTION = "formatted-html";
    private static final String FORMATTED_HTML_DESC =
        "Write the HTML output as formatted HTML: each element at its position on the page, "
            + "with the font size, weight, style and color of its text. Implies --format html.";

    private AccessureOptions() {
    }

    /** The options of core and of this library. */
    public static Options defineOptions() {
        Options options = CLIOptions.defineOptions();
        addAllTo(options);
        return options;
    }

    /** Adds the options of this library, for a caller that defines its own options too. */
    public static void addAllTo(Options options) {
        options.addOption(Option.builder().longOpt(FORMATTED_HTML_LONG_OPTION).desc(FORMATTED_HTML_DESC).build());
    }

    /** The outputs of this library that the command line asks for. */
    public static AccessureConfig createConfigFromCommandLine(CommandLine commandLine) {
        AccessureConfig accessureConfig = new AccessureConfig();
        accessureConfig.setGenerateFormattedHtml(commandLine.hasOption(FORMATTED_HTML_LONG_OPTION));
        return accessureConfig;
    }
}
