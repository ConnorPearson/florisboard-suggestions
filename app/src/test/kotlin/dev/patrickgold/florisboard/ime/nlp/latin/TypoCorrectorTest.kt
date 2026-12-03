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

package dev.patrickgold.florisboard.ime.nlp.latin

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.longs.shouldBeLessThan
import io.kotest.matchers.shouldBe
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.system.measureTimeMillis

class TypoCorrectorTest : FunSpec({

    context("small dictionary") {
        val c = TypoCorrector(mapOf("the" to 255, "would" to 250, "wouldnt" to 180, "wouldn't" to 240, "hello" to 200))

        test("known words are not corrected, regardless of case") {
            c.correct("the") shouldBe null
            c.correct("The") shouldBe null
            c.correct("wouldn't") shouldBe null
        }
        test("adjacent key typo prefers the closest word over a more frequent one with an apostrophe") {
            c.correct("woildnt") shouldBe "wouldnt"
        }
        test("transposition") {
            c.correct("teh") shouldBe "the"
            c.correct("hlelo") shouldBe "hello"
        }
        test("mirrors a leading capital") {
            c.correct("Woildnt") shouldBe "Wouldnt"
            c.correct("Teh") shouldBe "The"
        }
        test("leaves short, all-caps and non-letter input alone") {
            c.correct("te") shouldBe null
            c.correct("TEH") shouldBe null
            c.correct("teh1") shouldBe null
            c.correct("") shouldBe null
        }
        test("does not correct when nothing is close enough") {
            c.correct("xyzzy") shouldBe null
            c.correct("tqx") shouldBe null
        }
    }

    context("adjacency") {
        test("QWERTY neighbours") {
            TypoCorrector.areAdjacentKeys('i', 'u') shouldBe true
            TypoCorrector.areAdjacentKeys('i', 'o') shouldBe true
            TypoCorrector.areAdjacentKeys('a', 'q') shouldBe true
            TypoCorrector.areAdjacentKeys('a', 'z') shouldBe true
            TypoCorrector.areAdjacentKeys('a', 'p') shouldBe false
            TypoCorrector.areAdjacentKeys('a', 'a') shouldBe false
        }
    }

    context("bundled dictionary (ime/dict/data.json)") {
        val file = File("src/main/assets/ime/dict/data.json")
        val dict = Json.decodeFromString(MapSerializer(String.serializer(), Int.serializer()), file.readText())
        val c = TypoCorrector(dict)

        test("corrects the example from the feature request") {
            c.correct("woildnt") shouldBe "wouldnt"
        }
        test("common typos") {
            c.correct("becuase") shouldBe "because"
            c.correct("woudl") shouldBe "would"
            c.correct("knwo") shouldBe "know"
            c.correct("beleive") shouldBe "believe"
            c.correct("keybaord") shouldBe "keyboard"
        }
        test("misspellings listed in the dictionary are treated as known words") {
            c.correct("teh") shouldBe null
        }
        test("correct words stay as they are") {
            for (word in listOf("hello", "would", "wouldn't", "keyboard", "the", "because")) {
                c.correct(word) shouldBe null
            }
        }
        test("a correction lookup is fast enough for the space key") {
            c.correct("warmup")
            val ms = measureTimeMillis {
                repeat(20) { c.correct("woildnt") }
            }
            (ms / 20) shouldBeLessThan 50L
        }
    }
})
