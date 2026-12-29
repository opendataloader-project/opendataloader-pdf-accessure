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
package org.opendataloader.pdf.accessure.tagging;

import com.fasterxml.jackson.databind.JsonNode;
import org.opendataloader.pdf.hybrid.ElementMetadata;
import org.verapdf.pd.PDDocument;

import java.io.IOException;
import java.util.Map;
import java.util.Objects;

/**
 * The result of {@link AutoTagger#tag}: the tagged document in memory, processing times, and tag counts.
 * Close it to release the document.
 */
public final class TaggingResult implements AutoCloseable {

    private final org.opendataloader.pdf.accessure.tagging.engine.TaggingResult result;

    TaggingResult(org.opendataloader.pdf.accessure.tagging.engine.TaggingResult result) {
        this.result = Objects.requireNonNull(result, "result");
    }

    /** The tagged document. Close this result, not the document. */
    public PDDocument getDocument() {
        return result.getDocument();
    }

    /** The time of the extraction (parsing, layout and content extraction), in nanoseconds. */
    public long getExtractionNs() {
        return result.getExtractionNs();
    }

    /** The time of the tagging (the structure tree), in nanoseconds. */
    public long getTaggingNs() {
        return result.getTaggingNs();
    }

    /** The time of each step of the hybrid backend, or null without hybrid mode. */
    public JsonNode getHybridTimings() {
        return result.getHybridTimings();
    }

    /** The metadata of each element from the hybrid backend; empty if there is none. */
    public Map<Long, ElementMetadata> getElementMetadata() {
        return result.getElementMetadata();
    }

    /** Number of structure elements created for each PDF tag type, keyed by its structure type. */
    public Map<String, Integer> getTagCounts() {
        return result.getTagCounts();
    }

    /** Total number of structure elements created during auto-tagging. */
    public int getTotalTagCount() {
        return result.getTotalTagCount();
    }

    public void saveTo(String outputPath) throws IOException {
        result.saveTo(outputPath);
    }

    /**
     * Closes the tagged document. While another document is current on this thread, the tagged
     * document is closed on a new thread, so the current document keeps its state.
     */
    @Override
    public void close() {
        result.close();
    }
}
