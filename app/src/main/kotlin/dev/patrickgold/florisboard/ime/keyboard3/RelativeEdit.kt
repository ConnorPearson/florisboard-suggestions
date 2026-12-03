/*
 * Copyright (C) 2026 The FlorisBoard Contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package dev.patrickgold.florisboard.ime.keyboard3

/**
 * A cursor-relative input connection operation. Unlike `setComposingRegion` with absolute offsets, these stay correct
 * even if the editor applies edits asynchronously (e.g. Firefox/GeckoView), because they never refer to positions
 * that may have shifted in the meantime.
 */
sealed interface EditOp {
    /** `finishComposingText()`: keep the composing text as is, but stop composing it. */
    data object FinishComposing : EditOp

    /** `deleteSurroundingText(count, 0)` */
    data class DeleteBefore(val count: Int) : EditOp

    /** `commitText(text, 1)` */
    data class Commit(val text: String) : EditOp

    /** `setComposingText(text, 1)`: replaces the current composing text, or inserts it at the cursor. */
    data class SetComposing(val text: String) : EditOp
}

/**
 * Plans the cursor-relative operations that turn [oldText] (the text directly before the cursor) into [newText], with
 * the cursor ending up after [newText].
 *
 * @param oldComposingStart Start index in [oldText] of the active composing region, which must end at the cursor, or
 *  null if nothing is being composed.
 * @param newComposingStart Start index in [newText] of the composing region to set, which ends at the cursor, or null
 *  if nothing should be composed afterwards.
 */
fun planRelativeEdit(
    oldText: String,
    oldComposingStart: Int?,
    newText: String,
    newComposingStart: Int?,
): List<EditOp> {
    require(oldComposingStart == null || oldComposingStart in 0..oldText.length)
    require(newComposingStart == null || newComposingStart in 0..newText.length)

    // Typing or deleting inside the word being composed: only the composing text changes
    if (oldComposingStart != null && oldComposingStart == newComposingStart &&
        newText.regionMatches(0, oldText, 0, oldComposingStart)
    ) {
        return listOf(EditOp.SetComposing(newText.substring(newComposingStart)))
    }

    val ops = mutableListOf<EditOp>()
    if (oldComposingStart != null) ops.add(EditOp.FinishComposing)
    val composeFrom = newComposingStart ?: newText.length
    val keep = minOf(commonPrefixLength(oldText, newText), composeFrom)
    if (oldText.length > keep) ops.add(EditOp.DeleteBefore(oldText.length - keep))
    if (composeFrom > keep) ops.add(EditOp.Commit(newText.substring(keep, composeFrom)))
    if (newComposingStart != null && newComposingStart < newText.length) {
        ops.add(EditOp.SetComposing(newText.substring(newComposingStart)))
    }
    return ops
}

private fun commonPrefixLength(a: String, b: String): Int {
    var n = 0
    val max = minOf(a.length, b.length)
    while (n < max && a[n] == b[n]) n++
    // Never split a surrogate pair
    if (n > 0 && n < max && a[n - 1].isHighSurrogate()) n--
    return n
}
