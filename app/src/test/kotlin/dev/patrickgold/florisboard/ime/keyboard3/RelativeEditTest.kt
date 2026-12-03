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

import dev.patrickgold.florisboard.ime.keyboard3.EditOp.Commit
import dev.patrickgold.florisboard.ime.keyboard3.EditOp.DeleteBefore
import dev.patrickgold.florisboard.ime.keyboard3.EditOp.FinishComposing
import dev.patrickgold.florisboard.ime.keyboard3.EditOp.SetComposing
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class RelativeEditTest : FunSpec({

    /**
     * Minimal model of an input connection: text before the cursor plus the composing region start (which always
     * ends at the cursor here), to check that applying the planned ops gives the expected result.
     */
    fun apply(oldText: String, oldComposingStart: Int?, ops: List<EditOp>): Pair<String, Int?> {
        var text = oldText
        var composingStart = oldComposingStart
        for (op in ops) {
            when (op) {
                FinishComposing -> composingStart = null
                is DeleteBefore -> {
                    text = text.dropLast(op.count)
                    composingStart = null
                }
                is Commit -> {
                    text = (if (composingStart != null) text.substring(0, composingStart) else text) + op.text
                    composingStart = null
                }
                is SetComposing -> {
                    val start = composingStart ?: text.length
                    text = text.substring(0, start) + op.text
                    composingStart = start
                }
            }
        }
        return text to composingStart
    }

    fun check(oldText: String, oldComposingStart: Int?, newText: String, newComposingStart: Int?): List<EditOp> {
        val ops = planRelativeEdit(oldText, oldComposingStart, newText, newComposingStart)
        apply(oldText, oldComposingStart, ops) shouldBe (newText to newComposingStart)
        return ops
    }

    context("typing inside a composed word only updates the composing text") {
        test("typing 'the' letter by letter (regression: Firefox gave 'thehe')") {
            check("", null, "t", 0) shouldBe listOf(SetComposing("t"))
            check("t", 0, "th", 0) shouldBe listOf(SetComposing("th"))
            check("th", 0, "the", 0) shouldBe listOf(SetComposing("the"))
        }
        test("word after other text") {
            check("hello w", 6, "hello wo", 6) shouldBe listOf(SetComposing("wo"))
        }
        test("backspace inside the word") {
            check("the", 0, "th", 0) shouldBe listOf(SetComposing("th"))
        }
    }

    context("finishing and starting words") {
        test("space after a word commits the space without rewriting the word") {
            check("the", 0, "the ", null) shouldBe listOf(FinishComposing, Commit(" "))
        }
        test("first letter of the next word") {
            check("the ", null, "the a", 4) shouldBe listOf(SetComposing("a"))
        }
        test("backspace of the space recomposes the previous word") {
            check("the ", null, "the", 0) shouldBe listOf(DeleteBefore(4), SetComposing("the"))
        }
        test("backspace of the only letter") {
            check("a", 0, "", null) shouldBe listOf(FinishComposing, DeleteBefore(1))
        }
    }

    context("without composing") {
        test("appending only commits the new text") {
            check("abc", null, "abcd", null) shouldBe listOf(Commit("d"))
        }
        test("backspace only deletes") {
            check("abcd", null, "abc", null) shouldBe listOf(DeleteBefore(1))
        }
        test("replacement deletes the changed tail and commits the new one") {
            check("I woildnt", null, "I wouldnt ", null) shouldBe listOf(DeleteBefore(5), Commit("uldnt "))
        }
        test("no change does nothing") {
            check("abc", null, "abc", null) shouldBe emptyList()
        }
    }

    context("completions and corrections") {
        test("completion of a composed word") {
            check("I said hel", 7, "I said hello ", null) shouldBe listOf(FinishComposing, Commit("lo "))
        }
        test("auto-correction of a composed word") {
            check("woildnt", 0, "wouldnt ", null) shouldBe listOf(FinishComposing, DeleteBefore(5), Commit("uldnt "))
        }
        test("undoing an auto-correction") {
            check("wouldnt ", null, "woildnt", 0) shouldBe listOf(DeleteBefore(8), SetComposing("woildnt"))
        }
    }

    test("does not split a surrogate pair") {
        val ops = check("a\uD83D\uDE00", null, "a\uD83D\uDE01", null)
        ops shouldBe listOf(DeleteBefore(2), Commit("\uD83D\uDE01"))
    }
})
