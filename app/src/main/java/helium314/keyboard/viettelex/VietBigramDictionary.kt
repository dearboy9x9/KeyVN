// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.viettelex

import android.content.Context
import com.viettelex.keyboard.AdjacentKeyFixer
import helium314.keyboard.latin.R
import java.io.BufferedReader
import java.io.File
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Compact, lock-free offline Vietnamese 2-word Bigram dictionary (`res/raw/viet_bigrams.txt`, ~66 KB)
 * with 2-lane safety separation:
 *
 * - **Lane 1 (Auto-fix on Space):** High-confidence contextual fixes only when (a) separated by
 *   exactly 1 tone / hỏi-ngã error (or strict QWERTY-adjacent slip, never onset `tr/ch`, `s/x`, `l/n`),
 *   (b) Bigram score strongly dominates the current pair with a clear margin over any runner-up,
 *   (c) at least one word carries a Vietnamese diacritic (protects intentional unaccented typing),
 *   and (d) neither the word nor the pair is in the user's Ignore List.
 * - **Lane 2 (Soft 3-Slot Suggestions):** Contextual + frequency ranking for unaccented words
 *   (`khong`, `duoc`, `nguoi`, `ngay`, `chuyen`...), hỏi/ngã variants, and onset confusions
 *   (`tr/ch`, `s/x`, `l/n`) — displayed softly on the 3-slot strip without auto-replacing on Space.
 */
object VietBigramDictionary {

    private val VI_LOCALE = Locale("vi", "VN")

    private const val TONE_AUTOFIX_MIN_SCORE = 185
    private const val TONE_AUTOFIX_MIN_MARGIN = 40
    private const val TONE_AUTOFIX_DOMINANCE_DIFF = 120
    private const val TONE_AUTOFIX_DOMINANCE_RATIO = 5

    private const val ADJACENT_AUTOFIX_MIN_SCORE = 220
    private const val ADJACENT_AUTOFIX_MIN_MARGIN = 60
    private const val ADJACENT_AUTOFIX_MAX_CURR_UNIGRAM = 185

    private const val RETRO_AUTOFIX_MIN_SCORE = 210
    private const val RETRO_AUTOFIX_MIN_MARGIN = 40

    private val EXTRA_UNIGRAM_FREQS: Map<String, Int> = hashMapOf(
        "khống" to 136,
        "khổng" to 132,
        "khòng" to 95,
        "đuốc" to 126,
        "nguội" to 134,
        "nguôi" to 128,
        "ngây" to 132,
        "ngáy" to 122,
        "nãy" to 136,
        "nảy" to 128,
        "nẩy" to 112,
        "sủa" to 126,
        "truyện" to 156,
        "xao" to 130,
        "xảo" to 124,
        "nhãn" to 142,
        "chẩn" to 128,
        "sẳn" to 80,
        "hổ" to 148,
        "củ" to 144,
        "mải" to 136,
        "ngẫm" to 126,
        "gỡ" to 142,
        "cởi" to 134,
        "nỗ" to 144,
        "chữa" to 154,
        "ngợi" to 130,
    )

    private data class VnDecomp(val base: Char, val mod: Char?, val tone: Char?)

    private val VN_CHAR_MAP: Map<Char, VnDecomp> = buildMap {
        fun addFamily(chars: String, base: Char, mod: Char?) {
            val tones = charArrayOf('\u0000', 's', 'f', 'r', 'x', 'j')
            for (i in chars.indices) {
                val t = if (tones[i] == '\u0000') null else tones[i]
                put(chars[i], VnDecomp(base, mod, t))
            }
        }
        addFamily("aáàảãạ", 'a', null)
        addFamily("ăắằẳẵặ", 'a', 'w')
        addFamily("âấầẩẫậ", 'a', 'a')
        addFamily("eéèẻẽẹ", 'e', null)
        addFamily("êếềểễệ", 'e', 'e')
        addFamily("iíìỉĩị", 'i', null)
        addFamily("oóòỏõọ", 'o', null)
        addFamily("ôốồổỗộ", 'o', 'o')
        addFamily("ơớờởỡợ", 'o', 'w')
        addFamily("uúùủũụ", 'u', null)
        addFamily("ưứừửữự", 'u', 'w')
        addFamily("yýỳỷỹỵ", 'y', null)
        put('đ', VnDecomp('d', 'd', null))
    }

    private data class Snapshot(
        val forward: Map<String, Map<String, Int>>,
        val backward: Map<String, Map<String, Int>>,
        val strippedIndex: Map<String, List<String>>,
        val tonelessIndex: Map<String, List<String>>,
        val vocabulary: Set<String>,
        val bigramCount: Int,
    )

    data class BigramFix(
        val fixedWord: String,
        val candidateScore: Int,
        val currentScore: Int,
        val isToneOnly: Boolean,
    )

    private val EMPTY_SNAPSHOT = buildSnapshot(emptyMap())

    @Volatile
    private var snapshot: Snapshot = EMPTY_SNAPSHOT

    @Volatile
    private var loaded: Boolean = false

    private val preloadStarted = AtomicBoolean(false)

    val isLoaded: Boolean get() = loaded
    val bigramCount: Int get() = snapshot.bigramCount
    val prevWordCount: Int get() = snapshot.forward.size

    /**
     * Loads `res/raw/viet_bigrams.txt` lazily on a lightweight background daemon thread so
     * keyboard startup is never blocked.
     */
    @JvmStatic
    fun preloadAsync(context: Context) {
        if (loaded || !preloadStarted.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        Thread({
            try {
                appContext.resources.openRawResource(R.raw.viet_bigrams).use { stream ->
                    loadFromStream(stream)
                }
            } catch (_: Throwable) {
                preloadStarted.set(false)
            }
        }, "VietBigramLoader").apply {
            isDaemon = true
            priority = Thread.NORM_PRIORITY - 1
            start()
        }
    }

    /** Synchronous loader from an [InputStream] (also used by JVM unit tests). */
    @JvmStatic
    fun loadFromStream(input: InputStream): Int {
        val forward = HashMap<String, LinkedHashMap<String, Int>>(640)
        BufferedReader(InputStreamReader(input, StandardCharsets.UTF_8)).use { reader ->
            var line = reader.readLine()
            while (line != null) {
                if (line.isNotEmpty() && line[0] != '#') {
                    val tabIdx = line.indexOf('\t')
                    if (tabIdx > 0 && tabIdx + 1 < line.length) {
                        val prev = line.substring(0, tabIdx)
                        val rhs = line.substring(tabIdx + 1)
                        val map = forward.getOrPut(prev) { LinkedHashMap(16) }
                        var start = 0
                        val len = rhs.length
                        while (start < len) {
                            var comma = rhs.indexOf(',', start)
                            if (comma < 0) comma = len
                            val colon = rhs.indexOf(':', start)
                            if (colon in (start + 1) until comma) {
                                val nextWord = rhs.substring(start, colon)
                                val score = rhs.substring(colon + 1, comma).toIntOrNull() ?: 0
                                if (score > 0) {
                                    val old = map[nextWord] ?: 0
                                    if (score > old) map[nextWord] = score
                                }
                            }
                            start = comma + 1
                        }
                    }
                }
                line = reader.readLine()
            }
        }
        snapshot = buildSnapshot(forward)
        loaded = true
        return snapshot.bigramCount
    }

    /** Synchronous loader from a local UTF-8 file (primarily for JVM tests). */
    @JvmStatic
    fun loadFromFile(file: File): Int = file.inputStream().use { loadFromStream(it) }

    /** Resets loaded data (for isolated unit tests). */
    @JvmStatic
    fun clearForTest() {
        snapshot = EMPTY_SNAPSHOT
        loaded = false
        preloadStarted.set(false)
    }

    private fun buildSnapshot(forward: Map<String, Map<String, Int>>): Snapshot {
        val backward = HashMap<String, HashMap<String, Int>>(1024)
        val vocab = HashSet<String>(2400)
        vocab.addAll(VietCommonSyllables.frequencies.keys)
        vocab.addAll(EXTRA_UNIGRAM_FREQS.keys)

        var total = 0
        for ((w1, nexts) in forward) {
            vocab.add(w1)
            for ((w2, sc) in nexts) {
                vocab.add(w2)
                total++
                val rev = backward.getOrPut(w2) { HashMap(8) }
                val old = rev[w1] ?: 0
                if (sc > old) rev[w1] = sc
            }
        }

        val strippedBuckets = HashMap<String, ArrayList<String>>(1600)
        val tonelessBuckets = HashMap<String, ArrayList<String>>(2000)

        for (word in vocab) {
            val stripped = stripAllDiacriticsLower(word)
            strippedBuckets.getOrPut(stripped) { ArrayList(4) }.add(word)
            val toneless = stripTonesLower(word)
            tonelessBuckets.getOrPut(toneless) { ArrayList(4) }.add(word)
        }

        val freqOrder = compareByDescending<String> { unigramFreq(it) }.thenBy { it }
        for (list in strippedBuckets.values) list.sortWith(freqOrder)
        for (list in tonelessBuckets.values) list.sortWith(freqOrder)

        return Snapshot(
            forward = forward,
            backward = backward,
            strippedIndex = strippedBuckets,
            tonelessIndex = tonelessBuckets,
            vocabulary = vocab,
            bigramCount = total,
        )
    }

    /** O(1) bigram score lookup (0 if not found). */
    @JvmStatic
    fun score(prevWord: String, currWord: String): Int {
        if (prevWord.isEmpty() || currWord.isEmpty()) return 0
        val snap = snapshot
        if (snap.forward.isEmpty()) return 0
        val p = prevWord.lowercase(VI_LOCALE)
        val c = currWord.lowercase(VI_LOCALE)
        return snap.forward[p]?.get(c) ?: 0
    }

    @JvmStatic
    fun nextCandidates(prevWord: String): Map<String, Int> {
        if (prevWord.isEmpty()) return emptyMap()
        return snapshot.forward[prevWord.lowercase(VI_LOCALE)] ?: emptyMap()
    }

    @JvmStatic
    fun prevCandidates(currWord: String): Map<String, Int> {
        if (currWord.isEmpty()) return emptyMap()
        return snapshot.backward[currWord.lowercase(VI_LOCALE)] ?: emptyMap()
    }

    // =========================================================================
    // Lane 1: High-Confidence Bigram Auto-Fix (Space Boundary Only)
    // =========================================================================

    /**
     * Evaluates whether [currWord] (a valid syllable following [prevWord]) should be auto-fixed
     * on Space based on overwhelming Bigram dominance.
     *
     * Examples:
     * - `("hôm", "này")` -> `"nay"`
     * - `("suy", "nghỉ")` -> `"nghĩ"`
     * - `("đi", "lam")` -> `"làm"`
     * - `("chia", "sẽ")` -> `"sẻ"`
     *
     * Protected:
     * - `("uống", "sữa")`, `("nghỉ", "ngơi")`, `("hôm", "qua")`, `("từ", "từ")` -> `null`
     * - Pure unaccented pairs like `("di", "lam")` -> `null` (routed to Suggestion Strip)
     * - Onset confusions (`tr/ch`, `s/x`, `l/n`) -> `null` (routed to Suggestion Strip)
     * - English words, acronyms, chat abbreviations, mid-sentence proper nouns, Ignore List -> `null`
     */
    @JvmStatic
    @JvmOverloads
    fun findHighConfidenceForwardFix(
        prevWord: String?,
        currWord: String,
        isSentenceStart: Boolean = false,
        ignoredWords: Set<String> = VietTelexSettings.ignoredWords,
    ): BigramFix? {
        if (prevWord.isNullOrEmpty()) return null
        val snap = snapshot
        if (snap.forward.isEmpty()) return null
        if (!isEligibleToken(prevWord) || !isEligibleToken(currWord)) return null
        if (!isSentenceStart && currWord[0].isUpperCase()) return null

        val prevLower = prevWord.lowercase(VI_LOCALE)
        val currLower = currWord.lowercase(VI_LOCALE)
        if (currLower in ignoredWords || "$prevLower $currLower" in ignoredWords) return null
        if (currLower in VietTelexSlipFixer.PROTECTED_CHAT_ABBREVIATIONS) return null

        val prevHasVn = hasVietnameseDiacritic(prevLower)
        val currHasVn = hasVietnameseDiacritic(currLower)
        // Protect pure unaccented typing (e.g. "di lam", "hom nay") & pure English phrases.
        if (!prevHasVn && !currHasVn) return null
        if (!currHasVn && isProtectedEnglishWord(currLower)) return null

        val nextMap = snap.forward[prevLower] ?: return null
        val currScore = nextMap[currLower] ?: 0
        val currToneless = stripTonesLower(currLower)
        val currTone = extractTone(currLower)
        val currUnigram = unigramFreq(currLower)

        var bestCand: String? = null
        var bestScore = 0
        var bestIsToneOnly = false
        var bestIsHoiNgaTwin = false
        var secondBestScore = 0

        for ((cand, candScore) in nextMap) {
            if (cand == currLower) continue
            val isToneOnly = stripTonesLower(cand) == currToneless
            val isAdjKey = !isToneOnly && isAllowedAdjacentKeyEdit(currLower, cand, currUnigram)
            if (!isToneOnly && !isAdjKey) continue

            val candTone = if (isToneOnly) extractTone(cand) else null
            val isHoiNgaTwin = isToneOnly && ((currTone == 'r' && candTone == 'x') || (currTone == 'x' && candTone == 'r'))
            // Effective ranking gives a targeted boost to the exact hỏi <-> ngã twin when the typed
            // word is a classic hỏi/ngã typo (e.g. "lịch sữ" -> "lịch sử" despite "lịch sự").
            val effectiveScore = if (isHoiNgaTwin && currUnigram < 140) candScore + 45 else candScore

            if (effectiveScore > bestScore) {
                secondBestScore = bestScore
                bestScore = effectiveScore
                bestCand = cand
                bestIsToneOnly = isToneOnly
                bestIsHoiNgaTwin = isHoiNgaTwin
            } else if (effectiveScore > secondBestScore) {
                secondBestScore = effectiveScore
            }
        }

        val winner = bestCand ?: return null
        val rawWinnerScore = nextMap[winner] ?: 0
        if (bestIsToneOnly) {
            if (rawWinnerScore < TONE_AUTOFIX_MIN_SCORE) return null
            if (currScore > 0 && !(rawWinnerScore >= currScore * TONE_AUTOFIX_DOMINANCE_RATIO
                    && rawWinnerScore - currScore >= TONE_AUTOFIX_DOMINANCE_DIFF)
            ) {
                return null
            }
            val requiredMargin = if (bestIsHoiNgaTwin && currUnigram < 140) 20 else TONE_AUTOFIX_MIN_MARGIN
            if (bestScore - secondBestScore < requiredMargin) return null
        } else {
            if (rawWinnerScore < ADJACENT_AUTOFIX_MIN_SCORE) return null
            if (currScore > 0) return null
            if (bestScore - secondBestScore < ADJACENT_AUTOFIX_MIN_MARGIN) return null
        }

        return BigramFix(
            fixedWord = applyOriginalCase(winner, currWord),
            candidateScore = rawWinnerScore,
            currentScore = currScore,
            isToneOnly = bestIsToneOnly,
        )
    }

    /**
     * Retroactively checks whether [prevWord] had a single tone / hỏi-ngã error now disambiguated
     * with overwhelming confidence by [currWord].
     *
     * Examples:
     * - `("từ", "động")` -> `"tự"` (`tự động`)
     * - `("sữa", "chữa")` -> `"sửa"` (`sửa chữa`)
     * - `("hổ", "trợ")` -> `"hỗ"` (`hỗ trợ`)
     * - `("sẳn", "sàng")` -> `"sẵn"` (`sẵn sàng`)
     * - `("dể", "dàng")` -> `"dễ"` (`dễ dàng`)
     * - `("rỏ", "ràng")` -> `"rõ"` (`rõ ràng`)
     * - `("kỷ", "năng")` -> `"kỹ"` (`kỹ năng`)
     * - `("nghĩ", "ngơi")` -> `"nghỉ"` (`nghỉ ngơi`)
     *
     * Strictly tone-only on [prevWord] and requires `score(prev, curr) == 0` so valid pairs
     * (`từ từ`, `uống sữa`, `nghỉ ngơi`, `hôm qua`) are never touched.
     */
    @JvmStatic
    @JvmOverloads
    fun findHighConfidenceRetroFix(
        prevWord: String?,
        currWord: String,
        prevIsSentenceStart: Boolean = true,
        ignoredWords: Set<String> = VietTelexSettings.ignoredWords,
    ): BigramFix? {
        if (prevWord.isNullOrEmpty()) return null
        val snap = snapshot
        if (snap.backward.isEmpty()) return null
        if (!isEligibleToken(prevWord) || !isEligibleToken(currWord)) return null
        if (!prevIsSentenceStart && prevWord[0].isUpperCase()) return null

        val prevLower = prevWord.lowercase(VI_LOCALE)
        val currLower = currWord.lowercase(VI_LOCALE)
        if (prevLower in ignoredWords || currLower in ignoredWords || "$prevLower $currLower" in ignoredWords) {
            return null
        }
        if (prevLower in VietTelexSlipFixer.PROTECTED_CHAT_ABBREVIATIONS) return null

        val prevHasVn = hasVietnameseDiacritic(prevLower)
        val currHasVn = hasVietnameseDiacritic(currLower)
        if (!prevHasVn && !currHasVn) return null
        if (!prevHasVn && isProtectedEnglishWord(prevLower)) return null

        val prevMap = snap.backward[currLower] ?: return null
        val currScore = prevMap[prevLower] ?: 0
        if (currScore > 0) return null

        val prevToneless = stripTonesLower(prevLower)
        var bestCand: String? = null
        var bestScore = 0
        var secondBestScore = 0

        for ((cand, candScore) in prevMap) {
            if (cand == prevLower) continue
            if (stripTonesLower(cand) != prevToneless) continue
            if (candScore > bestScore) {
                secondBestScore = bestScore
                bestScore = candScore
                bestCand = cand
            } else if (candScore > secondBestScore) {
                secondBestScore = candScore
            }
        }

        val winner = bestCand ?: return null
        if (bestScore < RETRO_AUTOFIX_MIN_SCORE) return null
        if (bestScore - secondBestScore < RETRO_AUTOFIX_MIN_MARGIN) return null

        return BigramFix(
            fixedWord = applyOriginalCase(winner, prevWord),
            candidateScore = bestScore,
            currentScore = 0,
            isToneOnly = true,
        )
    }

    // =========================================================================
    // Lane 2: Soft 3-Slot Contextual Suggestions (Diacritics, Hỏi/Ngã, tr/ch, s/x, l/n)
    // =========================================================================

    /**
     * Computes up to [maxResults] (default 3) smart soft Vietnamese suggestions ranked by
     * Bigram context (`prevWord`) + syllable frequency:
     * - Index 0 -> Center slot (highest priority)
     * - Index 1 -> Left slot (backup #1)
     * - Index 2 -> Right slot (backup #2)
     *
     * Returns an empty list for English words, numbers, URLs/emails, acronyms, chat shorthand,
     * or words that do not benefit from diacritic / hỏi-ngã / onset-confusion soft suggestions.
     */
    @JvmStatic
    @JvmOverloads
    fun suggestThreeSlots(
        typedWord: String,
        prevWord: String? = null,
        extraLexiconCandidates: Collection<String> = emptyList(),
        maxResults: Int = 3,
    ): List<String> {
        if (maxResults <= 0 || typedWord.length !in 2..12) return emptyList()
        if (!typedWord.all { it.isLetter() }) return emptyList()
        if (isAllCapsWord(typedWord) || hasMixedInternalCaps(typedWord)) return emptyList()

        val typedLower = typedWord.lowercase(VI_LOCALE)
        val hasVn = hasVietnameseDiacritic(typedLower)
        if (!hasVn) {
            if (typedLower in VietTelexSlipFixer.PROTECTED_CHAT_ABBREVIATIONS) return emptyList()
            if (isProtectedEnglishWord(typedLower)) return emptyList()
        }

        val snap = snapshot
        val prevLower = prevWord?.takeIf { it.isNotEmpty() && it.all { ch -> ch.isLetter() } }
            ?.lowercase(VI_LOCALE)
        val strippedTyped = stripAllDiacriticsLower(typedLower)
        val tonelessTyped = stripTonesLower(typedLower)
        val typedTone = extractTone(typedLower)
        val isHoiNgaTyped = typedTone == 'r' || typedTone == 'x'

        val candidateSet = LinkedHashSet<String>(12)
        val onsetSwapCandidates = HashSet<String>(6)

        // 1. Diacritic-stripped family (handles unaccented typing like khong, duoc, nguoi, ngay, chuyen, nay, nghi)
        snap.strippedIndex[strippedTyped]?.let { candidateSet.addAll(it) }
        for (extra in extraLexiconCandidates) {
            val lower = extra.lowercase(VI_LOCALE)
            if (lower.length in 2..12 && stripAllDiacriticsLower(lower) == strippedTyped
                && VietTelexSlipFixer.isValidVietnameseSyllable(lower)
            ) {
                candidateSet.add(lower)
            }
        }

        // 2. Same-toneless siblings (handles hỏi/ngã & tone alternatives for already-accented words)
        snap.tonelessIndex[tonelessTyped]?.let { candidateSet.addAll(it) }

        // 3. Initial consonant confusion siblings: tr <-> ch, s <-> x, l <-> n
        for (swapped in generateOnsetSwapVariants(typedLower, strippedTyped, snap)) {
            if (swapped != typedLower) {
                candidateSet.add(swapped)
                onsetSwapCandidates.add(swapped)
            }
        }

        if (candidateSet.isEmpty()) return emptyList()

        // Decide whether this word qualifies for soft Vietnamese 3-slot suggestions.
        val hasAccentedVariant = candidateSet.any { it != typedLower && hasVietnameseDiacritic(it) }
        val hasStrongBigramVariant = prevLower != null && candidateSet.any {
            it != typedLower && score(prevLower, it) >= 150
        }
        val hasOnsetVariant = onsetSwapCandidates.isNotEmpty()

        val shouldTrigger = (!hasVn && hasAccentedVariant)
            || isHoiNgaTyped
            || hasStrongBigramVariant
            || hasOnsetVariant

        if (!shouldTrigger) return emptyList()

        val scored = ArrayList<ScoredCandidate>(candidateSet.size)
        for (cand in candidateSet) {
            val bigram = if (prevLower != null) score(prevLower, cand) else 0
            val unigram = unigramFreq(cand)

            // Skip raw unaccented non-words (e.g. "khong", "duoc", "nguoi") when they aren't real common words.
            if (!hasVn && cand == typedLower && bigram == 0 && unigram < 140) {
                continue
            }

            var total = bigram * 10 + unigram * 2

            if (cand == typedLower) {
                // Keep exact typed valid word competitive when user already typed diacritics cleanly.
                if (hasVn) total += 120
            } else {
                // Boost hỏi <-> ngã twin so user always sees the opposite hỏi/ngã choice immediately.
                if (isHoiNgaTyped && stripTonesLower(cand) == tonelessTyped) {
                    val candTone = extractTone(cand)
                    if ((typedTone == 'r' && candTone == 'x') || (typedTone == 'x' && candTone == 'r')) {
                        total += 160
                    }
                }
                // Keep onset-swapped variants in side slots unless Bigram context confirms them.
                if (cand in onsetSwapCandidates && bigram == 0) {
                    total -= 45
                }
            }

            scored.add(ScoredCandidate(cand, total, bigram, unigram))
        }

        if (scored.isEmpty()) return emptyList()

        // If every single remaining candidate is just the typed word itself, nothing helpful to show.
        if (scored.size == 1 && scored[0].word == typedLower && (prevLower == null || scored[0].bigram == 0)) {
            return emptyList()
        }

        scored.sortWith(
            compareByDescending<ScoredCandidate> { it.totalScore }
                .thenByDescending { it.bigram }
                .thenByDescending { it.unigram }
                .thenBy { it.word }
        )

        val out = ArrayList<String>(minOf(maxResults, scored.size))
        for (item in scored) {
            out.add(applySuggestionCase(item.word, typedWord))
            if (out.size >= maxResults) break
        }
        return out
    }

    private data class ScoredCandidate(
        val word: String,
        val totalScore: Int,
        val bigram: Int,
        val unigram: Int,
    )

    private fun generateOnsetSwapVariants(
        typedLower: String,
        strippedTyped: String,
        snap: Snapshot,
    ): List<String> {
        val swaps = listOf(
            "tr" to "ch",
            "ch" to "tr",
            "s" to "x",
            "x" to "s",
            "l" to "n",
            "n" to "l",
        )
        val out = ArrayList<String>(4)
        for ((from, to) in swaps) {
            // Avoid matching "n" inside "ng"/"ngh"/"nh" when swapping l <-> n.
            if (from == "n" && (typedLower.startsWith("ng") || typedLower.startsWith("nh"))) continue
            if (!typedLower.startsWith(from) || typedLower.length <= from.length) continue

            val exactSwapped = to + typedLower.substring(from.length)
            if (exactSwapped in snap.vocabulary && VietTelexSlipFixer.isValidVietnameseSyllable(exactSwapped)) {
                out.add(exactSwapped)
            }

            // Also include diacritic variants of the swapped onset when typed word is unaccented
            // (e.g. "câu truyen" -> "chuyện", "trua nay" -> "chưa").
            if (!hasVietnameseDiacritic(typedLower)) {
                val strippedSwapped = to + strippedTyped.substring(from.length)
                snap.strippedIndex[strippedSwapped]?.take(2)?.forEach { cand ->
                    if (cand !in out) out.add(cand)
                }
            }
        }
        return out
    }

    // =========================================================================
    // Helpers
    // =========================================================================

    private fun isAllowedAdjacentKeyEdit(currLower: String, candLower: String, currUnigram: Int): Boolean {
        if (currUnigram >= ADJACENT_AUTOFIX_MAX_CURR_UNIGRAM) return false
        if (currLower.length < 2 || currLower.length != candLower.length) return false

        var diffPos = -1
        for (i in currLower.indices) {
            if (currLower[i] != candLower[i]) {
                if (diffPos >= 0) return false
                diffPos = i
            }
        }
        if (diffPos < 0) return false

        val a = baseAsciiChar(currLower[diffPos]) ?: return false
        val b = baseAsciiChar(candLower[diffPos]) ?: return false
        if (a == b) return false

        // Never auto-fix initial consonant confusions (s/x, l/n, d/s, c/v, etc.) in Lane 1.
        if (diffPos == 0 && (
                (a == 's' && b == 'x') || (a == 'x' && b == 's')
                || (a == 'l' && b == 'n') || (a == 'n' && b == 'l')
                || (a == 'd' && b == 's') || (a == 's' && b == 'd')
                || (a == 'c' && b == 'v') || (a == 'v' && b == 'c')
            )
        ) {
            return false
        }

        // Preserve tone when substituting a QWERTY neighbor key.
        if (extractTone(currLower) != extractTone(candLower)) return false
        return AdjacentKeyFixer.neighbors[a]?.contains(b) == true
    }

    private fun isEligibleToken(word: String): Boolean {
        if (word.isEmpty() || word.length > 12) return false
        if (!word.all { it.isLetter() }) return false
        if (isAllCapsWord(word) || hasMixedInternalCaps(word)) return false
        return true
    }

    private fun isProtectedEnglishWord(lower: String): Boolean {
        if (lower in VietTelexSlipFixer.PROTECTED_ENGLISH_WORDS) return true
        if (lower[0] in "fjwz") return true
        if ("ck" in lower) return true
        val clusters = arrayOf(
            "str", "spr", "scr", "shr", "spl", "squ",
            "sh", "st", "sp", "pr", "pl", "br", "bl", "cr", "cl", "fr", "fl", "dr", "gr", "wh",
            "gl", "sc", "sk", "sl", "sm", "sn", "sw", "tw", "wr",
        )
        for (c in clusters) if (lower.startsWith(c)) return true
        if (lower.length >= 5 && (lower.endsWith("tion") || lower.endsWith("ing") || lower.endsWith("ment"))) {
            return true
        }
        return false
    }

    internal fun unigramFreq(wordLower: String): Int {
        val common = VietCommonSyllables.frequency(wordLower)
        if (common > 0) return common
        EXTRA_UNIGRAM_FREQS[wordLower]?.let { return it }
        return if (wordLower in snapshot.vocabulary) 120 else 0
    }

    internal fun stripAllDiacriticsLower(lower: String): String {
        val sb = StringBuilder(lower.length)
        for (ch in lower) {
            val d = VN_CHAR_MAP[ch]
            sb.append(d?.base ?: ch)
        }
        return sb.toString()
    }

    internal fun stripTonesLower(lower: String): String {
        val sb = StringBuilder(lower.length)
        for (ch in lower) {
            val d = VN_CHAR_MAP[ch]
            if (d == null || d.tone == null) {
                sb.append(ch)
            } else {
                sb.append(
                    when {
                        d.base == 'a' && d.mod == 'w' -> 'ă'
                        d.base == 'a' && d.mod == 'a' -> 'â'
                        d.base == 'e' && d.mod == 'e' -> 'ê'
                        d.base == 'o' && d.mod == 'o' -> 'ô'
                        d.base == 'o' && d.mod == 'w' -> 'ơ'
                        d.base == 'u' && d.mod == 'w' -> 'ư'
                        else -> d.base
                    }
                )
            }
        }
        return sb.toString()
    }

    private fun extractTone(lower: String): Char? {
        for (ch in lower) {
            val t = VN_CHAR_MAP[ch]?.tone
            if (t != null) return t
        }
        return null
    }

    private fun baseAsciiChar(ch: Char): Char? {
        if (ch in 'a'..'z') return ch
        return VN_CHAR_MAP[ch]?.base
    }

    private fun hasVietnameseDiacritic(lower: String): Boolean =
        lower.any { it.code >= 128 && VN_CHAR_MAP.containsKey(it) }

    private fun isAllCapsWord(word: String): Boolean {
        var letters = 0
        for (ch in word) {
            if (!ch.isLetter()) continue
            letters++
            if (ch.isLowerCase()) return false
        }
        return letters >= 2
    }

    private fun hasMixedInternalCaps(word: String): Boolean {
        if (word.length <= 1) return false
        var hasUpperAfterFirst = false
        var hasLower = false
        for (i in word.indices) {
            val ch = word[i]
            if (!ch.isLetter()) continue
            if (ch.isLowerCase()) hasLower = true
            if (i > 0 && ch.isUpperCase()) hasUpperAfterFirst = true
        }
        return hasUpperAfterFirst && hasLower
    }

    private fun applyOriginalCase(candidateLower: String, original: String): String {
        if (candidateLower.isEmpty() || original.isEmpty()) return candidateLower
        return if (original[0].isUpperCase()) {
            candidateLower.replaceFirstChar { it.titlecase(VI_LOCALE) }
        } else {
            candidateLower
        }
    }

    private fun applySuggestionCase(candidateLower: String, typedWord: String): String {
        if (candidateLower.isEmpty() || typedWord.isEmpty()) return candidateLower
        val allCaps = typedWord.codePointCount(0, typedWord.length) > 1
            && typedWord.any { it.isLetter() } && typedWord.none { it.isLowerCase() }
        return when {
            allCaps -> candidateLower.uppercase(VI_LOCALE)
            typedWord[0].isUpperCase() -> candidateLower.replaceFirstChar { it.titlecase(VI_LOCALE) }
            else -> candidateLower
        }
    }
}
