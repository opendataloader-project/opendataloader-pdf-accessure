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
import org.opendataloader.pdf.accessure.exceptions.EncryptedTaggedPdfNotSupportedException;
import org.opendataloader.pdf.api.Config;
import org.opendataloader.pdf.api.OpenDataLoaderPDF;
import org.opendataloader.pdf.api.cli.CLIOptions;
import org.opendataloader.pdf.exceptions.InvalidPdfFileException;
import org.opendataloader.pdf.exceptions.TempDirectoryNotWritableException;
import org.opendataloader.pdf.processors.DocumentProcessor;
import org.opendataloader.pdf.processors.ExtractionResult;
import org.opendataloader.pdf.utils.SanitizationRuleException;
import org.verapdf.exceptions.InvalidPasswordException;
import org.verapdf.wcag.algorithms.semanticalgorithms.containers.StaticContainers;

import java.io.File;
import java.io.IOException;
import java.util.Locale;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The command line of this library. It takes the options of the opendataloader-pdf CLI and
 * {@code --formatted-html}, and processes files and folders as that CLI does: the messages and
 * exit codes are the same. Each file is extracted once, and its outputs are written by
 * {@link AccessureOutputWriter}. Without {@code --output-dir}, they go next to that file, where
 * that CLI writes the outputs of all files to the folder of the first argument.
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

    private static final class PathResult {
        final boolean allSucceeded;
        final int pdfCount;

        PathResult(boolean allSucceeded, int pdfCount) {
            this.allSucceeded = allSucceeded;
            this.pdfCount = pdfCount;
        }
    }

    private final Config config;
    private final AccessureConfig accessureConfig;
    /** True without {@code --output-dir}: the outputs of each file go into the folder of that file. */
    private final boolean outputNextToInput;

    private Main(Config config, AccessureConfig accessureConfig, boolean outputNextToInput) {
        this.config = config;
        this.accessureConfig = accessureConfig;
        this.outputNextToInput = outputNextToInput;
    }

    public static void main(String[] args) {
        int exitCode = run(args);
        if (exitCode != 0) {
            System.exit(exitCode);
        }
    }

    static int run(String[] args) {
        Options options = AccessureOptions.defineOptions();
        CommandLine commandLine;
        Main main;
        try {
            commandLine = new DefaultParser().parse(options, args);
            if (commandLine.getArgs().length < 1) {
                printHelp(options);
                return 0;
            }
            main = new Main(AccessureOptions.createCoreConfigFromCommandLine(commandLine),
                AccessureOptions.createConfigFromCommandLine(commandLine),
                !commandLine.hasOption(CLIOptions.FOLDER_OPTION));
        } catch (ParseException | IllegalArgumentException exception) {
            System.out.println(exception.getMessage());
            printHelp(options);
            return 2;
        }
        configureLogging(commandLine.hasOption(CLIOptions.QUIET_OPTION) || commandLine.hasOption("quiet"));
        return main.convertAll(commandLine.getArgs());
    }

    private static void printHelp(Options options) {
        new HelpFormatter().printHelp(HELP, options);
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

    private int convertAll(String[] paths) {
        try {
            boolean allSucceeded = true;
            for (String path : paths) {
                allSucceeded &= convertPath(new File(path), InputSource.CLI_ARGUMENT).allSucceeded;
            }
            return allSucceeded ? 0 : 1;
        } catch (EnvironmentNotUsableException exception) {
            System.out.println("Error: " + exception.getMessage());
            return 3;
        } finally {
            OpenDataLoaderPDF.shutdown();
        }
    }

    private PathResult convertPath(File file, InputSource source) {
        if (!file.exists()) {
            LOGGER.log(Level.WARNING, "File or folder " + file.getAbsolutePath() + " not found.");
            return new PathResult(false, 0);
        }
        if (file.isDirectory()) {
            return convertDirectory(file, source);
        }
        if (file.isFile()) {
            boolean isPdf = isPdfFile(file);
            if (source == InputSource.CLI_ARGUMENT && !isPdf) {
                System.out.println("Error: '" + file.getName()
                    + "' is not a PDF file. Input must be a PDF file or a folder containing PDF files.");
                return new PathResult(false, 0);
            }
            return new PathResult(convertFile(file, source), isPdf ? 1 : 0);
        }
        return new PathResult(true, 0);
    }

    private PathResult convertDirectory(File directory, InputSource source) {
        File[] children = directory.listFiles();
        if (children == null) {
            LOGGER.log(Level.WARNING, "Unable to read folder " + directory.getAbsolutePath());
            return new PathResult(false, 0);
        }
        boolean allSucceeded = true;
        int pdfCount = 0;
        for (File child : children) {
            PathResult childResult = convertPath(child, InputSource.DIRECTORY_CHILD);
            allSucceeded &= childResult.allSucceeded;
            pdfCount += childResult.pdfCount;
        }
        if (source == InputSource.CLI_ARGUMENT) {
            printPdfCount(directory, pdfCount);
        }
        return new PathResult(allSucceeded, pdfCount);
    }

    private static void printPdfCount(File directory, int pdfCount) {
        if (pdfCount == 0) {
            System.out.println("No PDF files found in '" + directory.getPath() + "'.");
        } else {
            System.out.println("Processed " + pdfCount + " PDF file"
                + (pdfCount == 1 ? "" : "s") + " in '" + directory.getPath() + "'.");
        }
    }

    /** False when the file failed; a file skipped as not a PDF did not fail. */
    private boolean convertFile(File file, InputSource source) {
        if (!isPdfFile(file)) {
            LOGGER.log(Level.FINE, "Skipping non-PDF file " + file.getAbsolutePath());
            return true;
        }
        try {
            convert(file.getAbsoluteFile());
            return true;
        } catch (InvalidPdfFileException invalid) {
            if (source == InputSource.CLI_ARGUMENT) {
                System.out.println("Error: " + invalid.getMessage());
                return false;
            }
            LOGGER.log(Level.WARNING, invalid.getMessage() + " Skipping.");
            return true;
        } catch (InvalidPasswordException exception) {
            System.out.println(passwordError(file));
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

    private void convert(File pdf) throws IOException {
        if (outputNextToInput) {
            // The config of core has one output folder for the whole run: that of the first argument.
            config.setOutputFolder(pdf.getParent());
        }
        String pdfPath = pdf.getPath();
        try (ExtractionResult extraction = DocumentProcessor.extractContents(pdfPath, config)) {
            AccessureOutputWriter.writeOutputs(pdfPath, extraction, config, accessureConfig);
        }
    }

    private String passwordError(File file) {
        String password = config.getPassword();
        return password == null || password.isEmpty()
            ? "Error: '" + file.getName() + "' is password-protected. Use --password option."
            : "Error: Incorrect password for '" + file.getName() + "'.";
    }

    private static boolean isPdfFile(File file) {
        return file.isFile() && file.getName().toLowerCase(Locale.ROOT).endsWith(".pdf");
    }
}
