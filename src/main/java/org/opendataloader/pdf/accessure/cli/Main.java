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
import org.apache.commons.cli.HelpFormatter;
import org.apache.commons.cli.Options;
import org.apache.commons.cli.ParseException;
import org.opendataloader.pdf.accessure.api.AccessureConfig;
import org.opendataloader.pdf.accessure.api.AccessureOutputWriter;
import org.opendataloader.pdf.api.Config;
import org.opendataloader.pdf.api.OpenDataLoaderPDF;
import org.opendataloader.pdf.api.cli.CLIOptions;
import org.opendataloader.pdf.exceptions.EncryptedTaggedPdfNotSupportedException;
import org.opendataloader.pdf.exceptions.InvalidPdfFileException;
import org.opendataloader.pdf.exceptions.TempDirectoryNotWritableException;
import org.opendataloader.pdf.processors.DocumentProcessor;
import org.opendataloader.pdf.processors.ExtractionResult;
import org.opendataloader.pdf.utils.SanitizationRuleException;
import org.verapdf.exceptions.InvalidPasswordException;
import org.verapdf.wcag.algorithms.semanticalgorithms.containers.StaticContainers;

import java.io.File;
import java.util.Locale;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The command line of this library. It takes the options of the opendataloader-pdf CLI and
 * {@code --formatted-html}, and processes files and folders as that CLI does: the messages and
 * exit codes are the same. Each file is extracted once, and its outputs are written by
 * {@link AccessureOutputWriter}.
 *
 * <p>Exit codes: 0 when every file succeeded, 1 when a file failed, 2 for an invalid command
 * line, 3 when the environment is not usable (the temporary directory cannot be written).
 */
public final class Main {

    private static final Logger LOGGER = Logger.getLogger(Main.class.getCanonicalName());

    private static final String HELP = "[options] <INPUT FILE OR FOLDER>...\n Options:";

    private enum InputSource { CLI_ARGUMENT, DIRECTORY_CHILD }

    /** Stops the run when the environment is not usable, so that the cause is reported once. */
    private static final class EnvironmentNotUsableException extends RuntimeException {

        private static final long serialVersionUID = 1L;

        private EnvironmentNotUsableException(Throwable cause) {
            super(cause.getMessage(), cause);
        }
    }

    /** Whether all files under a path succeeded, and the number of PDF files under it. */
    private static final class PathResult {
        final boolean allSucceeded;
        final int pdfCount;

        PathResult(boolean allSucceeded, int pdfCount) {
            this.allSucceeded = allSucceeded;
            this.pdfCount = pdfCount;
        }
    }

    private Main() {
    }

    public static void main(String[] args) {
        int exitCode = run(args);
        if (exitCode != 0) {
            System.exit(exitCode);
        }
    }

    /**
     * Runs the command line.
     *
     * @param args the arguments
     * @return the exit code
     */
    static int run(String[] args) {
        Options options = AccessureOptions.defineOptions();
        HelpFormatter formatter = new HelpFormatter();
        CommandLine commandLine;
        try {
            commandLine = new DefaultParser().parse(options, args);
        } catch (ParseException e) {
            System.out.println(e.getMessage());
            formatter.printHelp(HELP, options);
            return 2;
        }

        if (commandLine.getArgs().length < 1) {
            formatter.printHelp(HELP, options);
            return 0;
        }

        Config config;
        AccessureConfig accessureConfig;
        boolean quiet;
        try {
            config = CLIOptions.createConfigFromCommandLine(commandLine);
            accessureConfig = AccessureOptions.applyAllTo(config, commandLine);
            quiet = commandLine.hasOption(CLIOptions.QUIET_OPTION) || commandLine.hasOption("quiet");
        } catch (IllegalArgumentException exception) {
            System.out.println(exception.getMessage());
            formatter.printHelp(HELP, options);
            return 2;
        }
        configureLogging(quiet);
        boolean hasFailure = false;
        try {
            for (String argument : commandLine.getArgs()) {
                if (!processPath(new File(argument), config, accessureConfig, InputSource.CLI_ARGUMENT).allSucceeded) {
                    hasFailure = true;
                }
            }
        } catch (EnvironmentNotUsableException exception) {
            System.out.println("Error: " + exception.getMessage());
            return 3;
        } finally {
            OpenDataLoaderPDF.shutdown();
        }
        return hasFailure ? 1 : 0;
    }

    private static void configureLogging(boolean quiet) {
        if (!quiet) {
            return;
        }
        Logger rootLogger = Logger.getLogger("");
        rootLogger.setLevel(Level.OFF);
        for (Handler handler : rootLogger.getHandlers()) {
            handler.setLevel(Level.OFF);
        }
        LOGGER.setLevel(Level.OFF);
    }

    /**
     * Processes a file or a folder. A file that is not a PDF is an error on the command line and
     * is skipped in a folder.
     */
    private static PathResult processPath(File file, Config config, AccessureConfig accessureConfig,
                                          InputSource source) {
        if (!file.exists()) {
            LOGGER.log(Level.WARNING, "File or folder " + file.getAbsolutePath() + " not found.");
            return new PathResult(false, 0);
        }
        if (file.isDirectory()) {
            return processDirectory(file, config, accessureConfig, source);
        }
        if (file.isFile()) {
            boolean isPdf = isPdfFile(file);
            if (source == InputSource.CLI_ARGUMENT && !isPdf) {
                System.out.println("Error: '" + file.getName()
                    + "' is not a PDF file. Input must be a PDF file or a folder containing PDF files.");
                return new PathResult(false, 0);
            }
            return new PathResult(processFile(file, config, accessureConfig, source), isPdf ? 1 : 0);
        }
        return new PathResult(true, 0);
    }

    /** Processes the files of a folder; for a folder on the command line, prints how many PDFs it had. */
    private static PathResult processDirectory(File file, Config config, AccessureConfig accessureConfig,
                                               InputSource source) {
        File[] children = file.listFiles();
        if (children == null) {
            LOGGER.log(Level.WARNING, "Unable to read folder " + file.getAbsolutePath());
            return new PathResult(false, 0);
        }
        boolean allSucceeded = true;
        int pdfCount = 0;
        for (File child : children) {
            PathResult childResult = processPath(child, config, accessureConfig, InputSource.DIRECTORY_CHILD);
            if (!childResult.allSucceeded) {
                allSucceeded = false;
            }
            pdfCount += childResult.pdfCount;
        }
        if (source == InputSource.CLI_ARGUMENT) {
            if (pdfCount == 0) {
                System.out.println("No PDF files found in '" + file.getPath() + "'.");
            } else {
                System.out.println("Processed " + pdfCount + " PDF file"
                    + (pdfCount == 1 ? "" : "s") + " in '" + file.getPath() + "'.");
            }
        }
        return new PathResult(allSucceeded, pdfCount);
    }

    /**
     * Processes one PDF. A file that is not a valid PDF fails the run on the command line and is
     * skipped in a folder.
     *
     * @return true if it succeeded or was skipped
     */
    private static boolean processFile(File file, Config config, AccessureConfig accessureConfig,
                                       InputSource source) {
        if (!isPdfFile(file)) {
            LOGGER.log(Level.FINE, "Skipping non-PDF file " + file.getAbsolutePath());
            return true;
        }
        try {
            String path = file.getAbsolutePath();
            try (ExtractionResult extraction = DocumentProcessor.extractContents(path, config)) {
                AccessureOutputWriter.writeOutputs(path, extraction, config, accessureConfig);
            }
            return true;
        } catch (InvalidPdfFileException invalid) {
            if (source == InputSource.CLI_ARGUMENT) {
                System.out.println("Error: " + invalid.getMessage());
                return false;
            }
            LOGGER.log(Level.WARNING, invalid.getMessage() + " Skipping.");
            return true;
        } catch (InvalidPasswordException exception) {
            String password = config.getPassword();
            String message = (password == null || password.isEmpty())
                ? "Error: '" + file.getName() + "' is password-protected. Use --password option."
                : "Error: Incorrect password for '" + file.getName() + "'.";
            System.out.println(message);
            return false;
        } catch (EncryptedTaggedPdfNotSupportedException exception) {
            System.out.println("Error: " + exception.getMessage());
            return false;
        } catch (SanitizationRuleException exception) {
            System.out.println("Error: '" + file.getName() + "': " + exception.getMessage());
            return false;
        } catch (TempDirectoryNotWritableException exception) {
            throw new EnvironmentNotUsableException(exception);
        } catch (Exception exception) {
            LOGGER.log(Level.SEVERE, "Exception during processing file " + file.getAbsolutePath() + ": " +
                exception.getMessage());
            return false;
        } finally {
            StaticContainers.closeImagesUtils();
        }
    }

    private static boolean isPdfFile(File file) {
        if (!file.isFile()) {
            return false;
        }
        return file.getName().toLowerCase(Locale.ROOT).endsWith(".pdf");
    }
}
