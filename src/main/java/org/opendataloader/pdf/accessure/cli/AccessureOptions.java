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
import org.apache.commons.cli.DefaultParser;
import org.apache.commons.cli.Option;
import org.apache.commons.cli.Options;
import org.apache.commons.cli.ParseException;
import org.opendataloader.pdf.accessure.api.AccessureConfig;
import org.opendataloader.pdf.api.Config;
import org.opendataloader.pdf.api.cli.CLIOptions;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The command line options of this library, beside those of opendataloader-pdf-core
 * ({@link CLIOptions}). {@code tagged-pdf} is a value of {@code --format} that only this
 * library reads: core gets the command line without it, and
 * {@link org.opendataloader.pdf.accessure.api.AccessureOutputWriter} writes the tagged PDF.
 */
public final class AccessureOptions {

    public static final String FORMATTED_HTML_LONG_OPTION = "formatted-html";
    /** The value of {@code --format} that asks for {@code <name>_tagged.pdf}. */
    public static final String TAGGED_PDF_FORMAT = "tagged-pdf";
    private static final String FORMATTED_HTML_DESC =
        "Write the HTML output as formatted HTML: each element at its position on the page, "
            + "with the font size, weight, style and color of its text. Implies --format html.";
    private static final String TAGGED_PDF_DESC =
        " Also tagged-pdf: <name>_tagged.pdf, the PDF with a structure tree. "
            + "An encrypted PDF cannot be tagged, even with its password.";
    /** The {@code --to-stdout} option of core. */
    private static final String TO_STDOUT_LONG_OPTION = "to-stdout";
    private static final String STDOUT_DESC =
        "Option --to-stdout supports exactly one format: --format text or --format markdown.";

    private AccessureOptions() {
    }

    /** The options of core and of this library. */
    public static Options defineOptions() {
        Options options = CLIOptions.defineOptions();
        addAllTo(options);
        return options;
    }

    /**
     * Adds the options of this library, for a caller that defines its own options too, and names the
     * {@code tagged-pdf} value in the help of {@code --format} if core does not name it.
     */
    public static void addAllTo(Options options) {
        options.addOption(Option.builder().longOpt(FORMATTED_HTML_LONG_OPTION).desc(FORMATTED_HTML_DESC).build());
        Option format = options.getOption(CLIOptions.FORMAT_LONG_OPTION);
        if (format != null && format.getDescription() != null
                && !format.getDescription().contains(TAGGED_PDF_FORMAT)) {
            format.setDescription(format.getDescription() + TAGGED_PDF_DESC);
        }
    }

    /** The outputs of this library that the command line asks for. */
    public static AccessureConfig createConfigFromCommandLine(CommandLine commandLine) {
        AccessureConfig accessureConfig = new AccessureConfig();
        accessureConfig.setGenerateFormattedHtml(commandLine.hasOption(FORMATTED_HTML_LONG_OPTION));
        accessureConfig.setGenerateTaggedPdf(formats(commandLine).contains(TAGGED_PDF_FORMAT));
        return accessureConfig;
    }

    /**
     * The config of core for the command line. Core gets the command line without {@code tagged-pdf}. When
     * {@code --format} names only {@code tagged-pdf}, core writes none of its outputs, as for any other
     * {@code --format} that does not name {@code json}. A tagged PDF is not written to stdout.
     *
     * @throws ParseException           if the command line for core cannot be made
     * @throws IllegalArgumentException if an option has a value that core or this library refuses
     */
    public static Config createCoreConfigFromCommandLine(CommandLine commandLine) throws ParseException {
        CommandLine coreCommandLine = checkedCoreCommandLine(commandLine);
        Config config = CLIOptions.createConfigFromCommandLine(coreCommandLine);
        writeNoJsonForTaggedPdfAlone(config, commandLine, coreCommandLine);
        return config;
    }

    /**
     * As {@link CLIOptions#applyAllTo}, for a caller that sets up the config of core itself: applies the options
     * of core on the command line to {@code config}, as {@link #createCoreConfigFromCommandLine} does. Core gets
     * the command line without {@code tagged-pdf}; when {@code --format} names only {@code tagged-pdf}, core
     * writes none of its outputs. Read the {@code tagged-pdf} value with {@link #createConfigFromCommandLine}.
     *
     * @throws ParseException           if the command line for core cannot be made
     * @throws IllegalArgumentException if an option has a value that core or this library refuses
     */
    public static void applyCoreOptionsTo(Config config, CommandLine commandLine) throws ParseException {
        CommandLine coreCommandLine = checkedCoreCommandLine(commandLine);
        CLIOptions.applyAllTo(config, coreCommandLine);
        writeNoJsonForTaggedPdfAlone(config, commandLine, coreCommandLine);
    }

    private static CommandLine checkedCoreCommandLine(CommandLine commandLine) throws ParseException {
        if (formats(commandLine).contains(TAGGED_PDF_FORMAT) && commandLine.hasOption(TO_STDOUT_LONG_OPTION)) {
            throw new IllegalArgumentException(STDOUT_DESC);
        }
        return coreCommandLine(commandLine);
    }

    private static void writeNoJsonForTaggedPdfAlone(Config config, CommandLine commandLine,
                                                     CommandLine coreCommandLine) {
        if (commandLine.hasOption(CLIOptions.FORMAT_LONG_OPTION)
                && !coreCommandLine.hasOption(CLIOptions.FORMAT_LONG_OPTION)) {
            config.setGenerateJSON(false);
        }
    }

    /**
     * The command line without the {@code tagged-pdf} value of {@code --format}. The option goes away when no
     * other value is left. The other options and the arguments stay as they are.
     *
     * @throws ParseException if the {@code --format} of the other values cannot be parsed again
     */
    static CommandLine coreCommandLine(CommandLine commandLine) throws ParseException {
        if (!formats(commandLine).contains(TAGGED_PDF_FORMAT)) {
            return commandLine;
        }
        CommandLine.Builder builder = CommandLine.builder();
        for (Option option : commandLine.getOptions()) {
            if (!isFormat(option)) {
                builder.addOption(option);
            }
        }
        List<String> others = new ArrayList<>();
        for (String format : rawFormats(commandLine)) {
            if (!TAGGED_PDF_FORMAT.equals(format.trim().toLowerCase(Locale.ROOT))) {
                others.add(format);
            }
        }
        if (!others.isEmpty()) {
            Options formatOnly = new Options();
            formatOnly.addOption((Option) CLIOptions.defineOptions().getOption(CLIOptions.FORMAT_LONG_OPTION).clone());
            CommandLine format = new DefaultParser().parse(formatOnly,
                new String[] {"--" + CLIOptions.FORMAT_LONG_OPTION, String.join(",", others)});
            for (Option option : format.getOptions()) {
                builder.addOption(option);
            }
        }
        for (String argument : commandLine.getArgList()) {
            builder.addArg(argument);
        }
        return builder.get();
    }

    /** The values of {@code --format}, split at commas, trimmed and in lower case, as core reads them. */
    private static Set<String> formats(CommandLine commandLine) {
        Set<String> formats = new LinkedHashSet<>();
        for (String format : rawFormats(commandLine)) {
            String value = format.trim().toLowerCase(Locale.ROOT);
            if (!value.isEmpty()) {
                formats.add(value);
            }
        }
        return formats;
    }

    /** The values of {@code --format}, split at commas, as the command line gives them. */
    private static List<String> rawFormats(CommandLine commandLine) {
        List<String> formats = new ArrayList<>();
        String[] values = commandLine.getOptionValues(CLIOptions.FORMAT_LONG_OPTION);
        if (values == null) {
            return formats;
        }
        for (String value : values) {
            if (value == null) {
                continue;
            }
            for (String format : value.split(",")) {
                if (!format.trim().isEmpty()) {
                    formats.add(format);
                }
            }
        }
        return formats;
    }

    private static boolean isFormat(Option option) {
        return CLIOptions.FORMAT_LONG_OPTION.equals(option.getLongOpt());
    }
}
