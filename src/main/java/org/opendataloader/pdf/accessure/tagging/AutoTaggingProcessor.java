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
 * <p>The methods call {@code org.opendataloader.pdf.processors.AutoTaggingProcessor} of
 * opendataloader-pdf-core. A caller uses this class instead, so it does not change when the
 * engine moves into this library.
 */
public final class AutoTaggingProcessor {

    private AutoTaggingProcessor() {
    }

    /**
     * Removes the code points of the Unicode Private Use Areas. PDF/UA-2 (clause 8.4.3.3) does
     * not allow them in an {@code /Alt} entry.
     *
     * @param in the text; may be null
     * @return the text without them, or {@code in} if it is null or empty
     */
    public static String stripPuaCodePoints(String in) {
        return org.opendataloader.pdf.processors.AutoTaggingProcessor.stripPuaCodePoints(in);
    }

    /**
     * Sets an attribute of a structure element, in the attribute object of {@code owner}. The
     * element gets an attribute object or an array of them as needed.
     *
     * @param structElement  the structure element
     * @param owner          the owner of the attribute, such as {@code /Layout} or {@code /List}
     * @param attributeName  the name of the attribute
     * @param attributeValue the value
     */
    public static void addAttributeToStructElem(COSObject structElement, ASAtom owner, ASAtom attributeName,
                                                COSObject attributeValue) {
        org.opendataloader.pdf.processors.AutoTaggingProcessor.addAttributeToStructElem(structElement, owner,
            attributeName, attributeValue);
    }

    /**
     * Writes the ID tree of the structure tree root ({@code /IDTree}) from the IDs of the
     * structure elements. An empty map writes nothing.
     *
     * @param structTreeRoot the structure tree root
     * @param cosDocument    the document
     * @param sortedIds      the structure element of each ID, in the order of the IDs
     */
    public static void createIDTree(COSObject structTreeRoot, COSDocument cosDocument,
                                    SortedMap<COSString, COSObject> sortedIds) {
        org.opendataloader.pdf.processors.AutoTaggingProcessor.createIDTree(structTreeRoot, cosDocument, sortedIds);
    }
}
