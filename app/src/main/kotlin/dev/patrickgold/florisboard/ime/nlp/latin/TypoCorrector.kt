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

import kotlin.math.abs

/**
 * Pure (Android-free) spelling correction over a word frequency dictionary.
 *
 * A word is only corrected if it is not in the dictionary and a dictionary word is within a small weighted edit
 * distance of it. Substituting a key with one of its QWERTY neighbours costs less than other edits, and inserting a
 * missing apostrophe costs a little more, so that e.g. "woildnt" becomes "wouldnt" rather than "wouldn't".
 *
 * @param frequencies Map of word to frequency (0..255). Keys are normalized to lowercase; if two keys collide after
 *  lowercasing, the higher frequency wins.
 */
class TypoCorrector(frequencies: Map<String, Int>) {
    private val freqs: Map<String, Int>
    private val wordsByLength: Map<Int, List<String>>

    init {
        val normalized = HashMap<String, Int>(frequencies.size)
        for ((word, freq) in frequencies) {
            if (word.isEmpty()) continue
            val key = word.lowercase()
            val old = normalized[key]
            if (old == null || freq > old) normalized[key] = freq
        }
        freqs = normalized
        wordsByLength = normalized.keys.groupBy { it.length }
    }

    fun isKnownWord(word: String): Boolean = word.lowercase() in freqs

    /**
     * Returns the correction for [typedWord], with its capitalization mirrored, or null if the word is known, is not
     * eligible for correction (too short, contains non-letters, all caps), or has no close enough dictionary match.
     */
    fun correct(typedWord: String): String? {
        if (typedWord.count { it.isLetter() } < MIN_WORD_LENGTH) return null
        if (!typedWord.all { it.isLetter() || it == '\'' }) return null
        // All-caps input is most likely an acronym, leave it alone
        if (typedWord.none { it.isLowerCase() }) return null
        val typed = typedWord.lowercase()
        if (typed in freqs) return null

        val maxCost = if (typed.length <= 4) 1.0 else 2.0
        var bestWord: String? = null
        var bestCost = Double.MAX_VALUE
        var bestFreq = -1
        val maxLenDiff = maxCost.toInt()
        for (len in (typed.length - maxLenDiff)..(typed.length + maxLenDiff)) {
            val candidates = wordsByLength[len] ?: continue
            for (candidate in candidates) {
                val cost = weightedDistance(typed, candidate, maxCost)
                if (cost > maxCost) continue
                val freq = freqs.getValue(candidate)
                val isBetter = when {
                    cost < bestCost - EPSILON -> true
                    cost > bestCost + EPSILON -> false
                    else -> freq > bestFreq
                }
                if (isBetter) {
                    bestWord = candidate
                    bestCost = cost
                    bestFreq = freq
                }
            }
        }
        return bestWord?.let { matchCapitalization(typedWord, it) }
    }

    private fun matchCapitalization(typedWord: String, word: String): String {
        return if (typedWord.first().isUpperCase()) word.replaceFirstChar { it.uppercase() } else word
    }

    companion object {
        const val MIN_WORD_LENGTH = 3
        private const val EPSILON = 1e-9
        private const val ADJACENT_SUBSTITUTION_COST = 0.6
        private const val EDIT_COST = 1.0
        private const val APOSTROPHE_INSERTION_COST = 0.5

        private val qwertyRows = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
        private val qwertyRowOffsets = listOf(0.0, 0.5, 1.5)
        private val keyPositions: Map<Char, Pair<Int, Double>> = buildMap {
            qwertyRows.forEachIndexed { row, keys ->
                keys.forEachIndexed { col, key -> put(key, row to col + qwertyRowOffsets[row]) }
            }
        }

        internal fun areAdjacentKeys(a: Char, b: Char): Boolean {
            val (rowA, xA) = keyPositions[a] ?: return false
            val (rowB, xB) = keyPositions[b] ?: return false
            return a != b && abs(rowA - rowB) <= 1 && abs(xA - xB) <= 1.0
        }

        private fun substitutionCost(a: Char, b: Char): Double = when {
            a == b -> 0.0
            areAdjacentKeys(a, b) -> ADJACENT_SUBSTITUTION_COST
            else -> EDIT_COST
        }

        /**
         * Weighted Damerau-Levenshtein (optimal string alignment) distance turning [typed] into [target]. Returns a
         * value greater than [maxCost] as soon as the result is known to exceed it.
         */
        internal fun weightedDistance(typed: String, target: String, maxCost: Double): Double {
            val n = typed.length
            val m = target.length
            if (abs(n - m) > maxCost) return maxCost + 1.0
            val dp = Array(n + 1) { DoubleArray(m + 1) }
            for (i in 0..n) dp[i][0] = i * EDIT_COST
            for (j in 1..m) dp[0][j] = dp[0][j - 1] + insertionCost(target[j - 1])
            for (i in 1..n) {
                var rowMin = dp[i][0]
                for (j in 1..m) {
                    var cost = minOf(
                        dp[i - 1][j] + EDIT_COST,
                        dp[i][j - 1] + insertionCost(target[j - 1]),
                        dp[i - 1][j - 1] + substitutionCost(typed[i - 1], target[j - 1]),
                    )
                    if (i > 1 && j > 1 && typed[i - 1] == target[j - 2] && typed[i - 2] == target[j - 1]) {
                        cost = minOf(cost, dp[i - 2][j - 2] + EDIT_COST)
                    }
                    dp[i][j] = cost
                    if (cost < rowMin) rowMin = cost
                }
                if (rowMin > maxCost + EPSILON) return maxCost + 1.0
            }
            return dp[n][m]
        }

        private fun insertionCost(c: Char): Double = if (c == '\'') APOSTROPHE_INSERTION_COST else EDIT_COST
    }
}
