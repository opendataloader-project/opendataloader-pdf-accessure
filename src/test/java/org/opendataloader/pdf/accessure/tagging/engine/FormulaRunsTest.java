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
package org.opendataloader.pdf.accessure.tagging.engine;

import org.junit.jupiter.api.Test;
import org.verapdf.wcag.algorithms.semanticalgorithms.utils.StreamInfo;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The runs of a formula's stream infos that one operator draws. */
class FormulaRunsTest {

    @Test
    void aSpaceInsertedInOneOperatorStartsNoRun() {
        // veraPDF gives -1 to a space it inserts between the strings of one TJ: the run of that TJ goes on.
        StreamInfo x = new StreamInfo(4, null, 0, 1);
        StreamInfo space = new StreamInfo(-1, null, 0, 1);
        StreamInfo two = new StreamInfo(4, null, 1, 2);
        assertThat(AutoTaggingProcessor.runsOfOneOperator(List.of(x, space, two))).hasSize(1);
    }

    @Test
    void twoOperatorsMakeTwoRuns() {
        StreamInfo x = new StreamInfo(4, null, 0, 1);
        StreamInfo two = new StreamInfo(7, null, 0, 1);
        assertThat(AutoTaggingProcessor.runsOfOneOperator(List.of(x, two))).hasSize(2);
    }
}
