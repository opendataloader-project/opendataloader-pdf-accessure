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
import org.opendataloader.pdf.utils.FileUtils;
import org.opendataloader.pdf.utils.SanitizationRuleException;
import org.verapdf.exceptions.InvalidPasswordException;
import org.verapdf.wcag.algorithms.semanticalgorithms.containers.StaticContainers;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The command line of this library. It takes the options of the opendataloader-pdf CLI and
 * {@code --formatted-html}, and processes files and folders as that CLI does: the messages and
 * exit codes are the same. Each file is extracted once, and its outputs are written by
 * {@link AccessureOutputWriter}.
 *
 * <p>The outputs of all files go into the {@code -o} folder; without {@code -o}, those of each
 * file go next to it. When two files would write the same output, the run stops before any file
 * is converted.
 *
 * <p>Exit codes: 0 when every file succeeded, 1 when a file failed, 2 for an invalid command
 * line or two files with the same output, 3 when the environment is not usable (the temporary
 * directory cannot be written).
 */
public final class Main {

    private static final Logger LOGGER = Logger.getLogger(Main.class.getCanonicalName());

    private static final String HELP = "[options] <INPUT FILE OR FOLDER>...\n Options:";

    /** Core looks for the PDF header in this many bytes. */
    private static final int PDF_HEADER_SCAN_BYTES = 1024;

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
    /** Whether all outputs go into the one folder of {@code -o}, and not next to each file. */
    private final boolean oneOutputFolder;

    private Main(Config config, AccessureConfig accessureConfig, boolean oneOutputFolder) {
        this.config = config;
        this.accessureConfig = accessureConfig;
        this.oneOutputFolder = oneOutputFolder;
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
                commandLine.hasOption(CLIOptions.FOLDER_OPTION));
        } catch (ParseException | IllegalArgumentException exception) {
            System.out.println(exception.getMessage());
            printHelp(options);
            return 2;
        }
        if (main.reportOutputCollision(commandLine.getArgs())) {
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

    /** True when two files would write the same output: the later one would replace that of the earlier one. */
    private boolean reportOutputCollision(String[] paths) {
        if (config.isOutputStdout()) {
            return false;
        }
        Map<String, File> filesByOutput = new HashMap<>();
        for (String path : paths) {
            if (reportOutputCollision(new File(path), filesByOutput)) {
                return true;
            }
        }
        return false;
    }

    private boolean reportOutputCollision(File file, Map<String, File> filesByOutput) {
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                if (reportOutputCollision(child, filesByOutput)) {
                    return true;
                }
            }
            return false;
        }
        if (!isPdfFile(file) || !hasPdfHeader(file)) {
            return false;
        }
        File previous = filesByOutput.putIfAbsent(outputKey(file), file);
        if (previous == null || isSameFile(previous, file)) {
            return false;
        }
        System.out.println("Error: Output filename collision for '" + previous.getPath() + "' and '"
            + file.getPath() + "'. Both inputs would use the same output basename in the output directory.");
        return true;
    }

    /**
     * Equal for two files whose outputs have the same path. The default volumes of Windows and macOS hold one file
     * for names that differ only in case, and those of macOS also for composed and decomposed letters.
     */
    private String outputKey(File file) {
        String baseName = Normalizer.normalize(FileUtils.getOutputBaseName(file.getName()), Normalizer.Form.NFC);
        // Uppercase turns the sharp s into SS, but keeps the capital sharp s.
        String name = baseName.toUpperCase(Locale.ROOT).replace("\u1E9E", "SS");
        return oneOutputFolder ? name : realFolder(file).resolve(name).toString();
    }

    private static Path realFolder(File file) {
        Path folder = file.toPath().toAbsolutePath().getParent();
        try {
            return folder.toRealPath();
        } catch (IOException exception) {
            return folder.normalize();
        }
    }

    /** False also when the file cannot be read: the conversion reports that. */
    private static boolean hasPdfHeader(File file) {
        try (InputStream in = new FileInputStream(file)) {
            return new String(in.readNBytes(PDF_HEADER_SCAN_BYTES), StandardCharsets.ISO_8859_1).contains("%PDF-");
        } catch (IOException exception) {
            return false;
        }
    }

    private static boolean isSameFile(File first, File second) {
        try {
            return Files.isSameFile(first.toPath(), second.toPath());
        } catch (IOException exception) {
            return false;
        }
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

    private void convert(File file) throws IOException {
        if (!oneOutputFolder) {
            config.setOutputFolder(file.getParent());
        }
        String pdfPath = file.getPath();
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
