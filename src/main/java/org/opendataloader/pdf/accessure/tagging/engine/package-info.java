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

/**
 * The tagging engine: it builds the structure tree and the marked content of a tagged PDF.
 *
 * <p>The engine started as a copy of the tagging engine of opendataloader-pdf-core 2.5.24
 * ({@code org.opendataloader.pdf.api.AutoTagger} and {@code TaggingResult},
 * {@code org.opendataloader.pdf.processors.AutoTaggingProcessor}, and
 * {@code org.opendataloader.pdf.autotagging.ChunksWriter}, {@code FormUses} and
 * {@code OperatorStreamKey}), and {@link HybridTaggingPreparation} as a copy of the hybrid
 * preparation of core 2.5.25. The package and the imports differ, and {@code AutoTaggingProcessor}
 * also gives each of two annotations in one place its element. Core 2.6.0 and later have no
 * tagged PDF output.
 *
 * <p>This package is not an API. Callers use {@link org.opendataloader.pdf.accessure.tagging}. A caller
 * that builds the contents of a page itself also uses {@link PagePaints} and {@link DrawnTextChunk}, for
 * text that the page draws as outlines.
 */
package org.opendataloader.pdf.accessure.tagging.engine;
