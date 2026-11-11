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

import org.verapdf.as.ASAtom;
import org.verapdf.cos.COSDocument;
import org.verapdf.cos.COSObject;
import org.verapdf.cos.COSString;

import java.util.SortedMap;

/**
 * The structure tree helpers of the tagging engine that a caller uses on a tagged document.
 *
 * <p>The methods call the tagging engine of this library
 * ({@code org.opendataloader.pdf.accessure.tagging.engine}). A caller uses this class, not the
 * engine, so it does not change when the engine changes.
 */
public final class AutoTaggingProcessor {

    private AutoTaggingProcessor() {
    }

    /**
     * Removes the code points of the Unicode Private Use Areas, which PDF/UA-2 (clause 8.4.3.3) does
     * not allow in an {@code /Alt} entry. A null or empty {@code in} is returned as it is.
     */
    public static String stripPuaCodePoints(String in) {
        return org.opendataloader.pdf.accessure.tagging.engine.AutoTaggingProcessor.stripPuaCodePoints(in);
    }

    /**
     * Sets an attribute of a structure element, in the attribute object of {@code owner}, such as
     * {@code /Layout} or {@code /List}. The element gets an attribute object, or an array of them, as
     * needed.
     */
    public static void addAttributeToStructElem(COSObject structElement, ASAtom owner, ASAtom attributeName,
                                                COSObject attributeValue) {
        org.opendataloader.pdf.accessure.tagging.engine.AutoTaggingProcessor.addAttributeToStructElem(
            structElement, owner, attributeName, attributeValue);
    }

    /**
     * Writes the {@code /IDTree} of the structure tree root from the structure element of each ID, in
     * the order of the IDs. An empty map writes nothing.
     */
    public static void createIDTree(COSObject structTreeRoot, COSDocument cosDocument,
                                    SortedMap<COSString, COSObject> sortedIds) {
        org.opendataloader.pdf.accessure.tagging.engine.AutoTaggingProcessor.createIDTree(structTreeRoot,
            cosDocument, sortedIds);
    }
}
