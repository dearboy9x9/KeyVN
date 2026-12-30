// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.viettelex

import android.content.SharedPreferences
import helium314.keyboard.event.Event
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/**
 * Pure-JVM unit tests for [VietBigramDictionary], Lane-1 Bigram auto-fix (forward & retroactive),
 * 1-Backspace Undo / Ignore List integration, and Lane-2 3-slot soft contextual suggestions.
 */
class VietBigramDictionaryTest {

    private fun resolveBigramRawFile(): File {
        val candidates = listOf(
            File("src/main/res/raw/viet_bigrams.txt"),
            File("app/src/main/res/raw/viet_bigrams.txt"),
        )
        return candidates.firstOrNull { it.isFile }
            ?: error("Cannot locate viet_bigrams.txt from working dir ${File(".").absolutePath}")
    }

    @Before
    fun setUp() {
        VietTelexSettings.current = VietTelexSettings.Values()
        VietTelexSettings.ignoredWords = emptySet()
        VietTelexSettings.personalTypoPairs = emptyMap()
        VietBigramDictionary.loadFromFile(resolveBigramRawFile())
    }

    @After
    fun tearDown() {
        VietTelexSettings.ignoredWords = emptySet()
        VietTelexSettings.personalTypoPairs = emptyMap()
    }

    // ---- Resource size, density & lookup speed (< 1ms/word) ----

    @Test
    fun resourceSizeWithinLimitAndLookupUnderOneMillisecond() {
        val rawFile = resolveBigramRawFile()
        val sizeBytes = rawFile.length()
        assertTrue(
            "viet_bigrams.txt ($sizeBytes bytes) must be <= 500 KB",
            sizeBytes in 10_000L..512_000L,
        )
        assertTrue("Dictionary must be loaded", VietBigramDictionary.isLoaded)
        assertTrue("Expected >= 4000 curated bigrams, got ${VietBigramDictionary.bigramCount}", VietBigramDictionary.bigramCount >= 4000)

        // Warmup
        repeat(200) {
            VietBigramDictionary.findHighConfidenceForwardFix("hôm", "này")
            VietBigramDictionary.suggestThreeSlots("khong", "tôi")
        }

        val iterations = 5000
        val startNs = System.nanoTime()
        for (i in 0 until iterations) {
            VietBigramDictionary.score("hôm", "nay")
            VietBigramDictionary.findHighConfidenceForwardFix("hôm", "này")
            VietBigramDictionary.findHighConfidenceRetroFix("sữa", "chữa")
            VietBigramDictionary.suggestThreeSlots("nghi", "suy")
        }
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0
        val avgMsPerWord = elapsedMs / iterations
        assertTrue(
            "Average lookup time (${"%.4f".format(avgMsPerWord)} ms/word) must be < 1.0 ms",
            avgMsPerWord < 1.0,
        )
    }

    // ---- Lane 1: High-Confidence Forward Bigram Auto-Fix ----

    @Test
    fun lane1_forwardBigramAutoFixFixesHighConfidenceContextErrors() {
        assertEquals("nay", VietTelexSlipFixer.fix("này", prevWord = "hôm", isSentenceStart = false))
        assertEquals("nghĩ", VietTelexSlipFixer.fix("nghỉ", prevWord = "suy", isSentenceStart = false))
        assertEquals("làm", VietTelexSlipFixer.fix("lam", prevWord = "đi", isSentenceStart = false))
        assertEquals("sẻ", VietTelexSlipFixer.fix("sẽ", prevWord = "chia", isSentenceStart = false))
        assertEquals("sửa", VietTelexSlipFixer.fix("sữa", prevWord = "chỉnh", isSentenceStart = false))
        assertEquals("sử", VietTelexSlipFixer.fix("sữ", prevWord = "lịch", isSentenceStart = false))
        assertEquals("hiểu", VietTelexSlipFixer.fix("hiễu", prevWord = "tìm", isSentenceStart = false))
    }

    // ---- Lane 1: High-Confidence Retroactive Bigram Auto-Fix ----

    @Test
    fun lane1_retroactiveBigramAutoFixFixesPreviousWordToneErrors() {
        assertEquals("tự", VietTelexSlipFixer.fixRetroactiveBigram("từ", "động"))
        assertEquals("Tự", VietTelexSlipFixer.fixRetroactiveBigram("Từ", "động", prevIsSentenceStart = true))
        assertEquals("sửa", VietTelexSlipFixer.fixRetroactiveBigram("sữa", "chữa"))
        assertEquals("Sửa", VietTelexSlipFixer.fixRetroactiveBigram("Sữa", "chữa", prevIsSentenceStart = true))
        assertEquals("hỗ", VietTelexSlipFixer.fixRetroactiveBigram("hổ", "trợ"))
        assertEquals("sẵn", VietTelexSlipFixer.fixRetroactiveBigram("sẳn", "sàng"))
        assertEquals("dễ", VietTelexSlipFixer.fixRetroactiveBigram("dể", "dàng"))
        assertEquals("rõ", VietTelexSlipFixer.fixRetroactiveBigram("rỏ", "ràng"))
        assertEquals("kỹ", VietTelexSlipFixer.fixRetroactiveBigram("kỷ", "năng"))
        assertEquals("kỹ", VietTelexSlipFixer.fixRetroactiveBigram("kỷ", "thuật"))
        assertEquals("sử", VietTelexSlipFixer.fixRetroactiveBigram("sữ", "dụng"))
        assertEquals("nghỉ", VietTelexSlipFixer.fixRetroactiveBigram("nghĩ", "ngơi"))
    }

    // ---- Lane 1 Safety Guards: Never Alter Valid Phrases, Pure Unaccented, Onset Confusions, or English ----

    @Test
    fun lane1_neverAltersValidVietnamesePairsOrProtectedTokens() {
        val validPairs = listOf(
            "uống" to "sữa",
            "nghỉ" to "ngơi",
            "hôm" to "qua",
            "từ" to "từ",
            "sữa" to "tươi",
            "sữa" to "chua",
            "từ" to "điển",
            "từ" to "chối",
            "từ" to "bỏ",
            "kỷ" to "niệm",
            "kỷ" to "luật",
            "xấu" to "hổ",
            "hổ" to "báo",
            "cơn" to "bão",
            "cãi" to "nhau",
            "củ" to "cải",
            "ngày" to "lễ",
            "mải" to "mê",
            "nổi" to "tiếng",
        )
        for ((w1, w2) in validPairs) {
            assertNull("Forward must NOT alter valid pair '$w1 $w2'", VietTelexSlipFixer.fix(w2, prevWord = w1, isSentenceStart = false))
            assertNull("Retro must NOT alter valid pair '$w1 $w2'", VietTelexSlipFixer.fixRetroactiveBigram(w1, w2))
        }

        // Pure unaccented typing must NOT be forcibly half-corrected (belongs to Suggestion Strip)
        assertNull(VietTelexSlipFixer.fix("lam", prevWord = "di", isSentenceStart = false))
        assertNull(VietTelexSlipFixer.fix("nay", prevWord = "hom", isSentenceStart = false))
        assertNull(VietTelexSlipFixer.fix("nghi", prevWord = "suy", isSentenceStart = false))
        assertNull(VietTelexSlipFixer.fixRetroactiveBigram("tu", "dong"))
        assertNull(VietTelexSlipFixer.fixRetroactiveBigram("sua", "chua"))

        // Ambiguous tone-missing pair ("lịch sư" could be "lịch sử" or "lịch sự") must NOT auto-fix
        assertNull(VietTelexSlipFixer.fix("sư", prevWord = "lịch", isSentenceStart = false))
        assertNull(VietTelexSlipFixer.fix("sử", prevWord = "lịch", isSentenceStart = false))
        assertNull(VietTelexSlipFixer.fix("sự", prevWord = "lịch", isSentenceStart = false))

        // Onset confusions (tr/ch, s/x, l/n) must NEVER auto-fix
        assertNull(VietTelexSlipFixer.fix("truyện", prevWord = "câu", isSentenceStart = false))
        assertNull(VietTelexSlipFixer.fix("xao", prevWord = "làm", isSentenceStart = false))
        assertNull(VietTelexSlipFixer.fix("lên", prevWord = "cho", isSentenceStart = false))

        // English phrases, acronyms, mid-sentence proper nouns, Ignore List
        assertNull(VietTelexSlipFixer.fix("world", prevWord = "hello", isSentenceStart = false))
        assertNull(VietTelexSlipFixer.fix("update", prevWord = "windows", isSentenceStart = false))
        assertNull(VietTelexSlipFixer.fix("Này", prevWord = "hôm", isSentenceStart = false))
        assertNull(VietTelexSlipFixer.fix("này", prevWord = "hôm", isSentenceStart = false, ignoredWords = setOf("này")))
        assertNull(VietTelexSlipFixer.fixRetroactiveBigram("sữa", "chữa", ignoredWords = setOf("sữa chữa")))
        assertNull(VietTelexSlipFixer.fixRetroactiveBigram("sữa", "chữa", ignoredWords = setOf("sữa")))
    }

    // ---- Combiner + 1-Backspace Undo + Offline Proofreader Integration ----

    @Test
    fun combinerRecordsForwardAndRetroBigramFixesAndHonorsTwoUndoIgnoreList() {
        val prefs = InMemoryPrefs()

        fun typeWithPrev(raw: String, prevWord: String): VietTelexCombiner {
            val combiner = VietTelexCombiner()
            for (ch in raw) {
                combiner.processEvent(arrayListOf(), Event.createSoftwareKeypressEvent(ch.code, 0, 0, 0, false))
            }
            combiner.commitBoundary(
                applySlipFix = true,
                isSentenceStart = false,
                prevWord = prevWord,
                prevIsSentenceStart = true,
                allowBigramAutoFix = true,
            )
            return combiner
        }

        // Forward: hôm + nayf (này) -> nay with SlipFixRecord for 1-Backspace Undo
        val c1 = typeWithPrev("nayf", "hôm")
        assertEquals("nay", c1.combiningStateFeedback.toString())
        assertEquals("này", c1.lastSlipFix?.originalWord)
        assertEquals("nay", c1.lastSlipFix?.fixedWord)

        // 2 undos of "này" -> added to Ignore List -> 3rd time stays "này"
        assertFalse(VietTelexSettings.recordSlipUndo(prefs, "này"))
        assertTrue(VietTelexSettings.recordSlipUndo(prefs, "này"))
        val c1AfterIgnore = typeWithPrev("nayf", "hôm")
        assertEquals("này", c1AfterIgnore.combiningStateFeedback.toString())
        assertNull(c1AfterIgnore.lastSlipFix)

        // Retroactive: sữa + chuwax (chữa) -> RetroBigramFixRecord(sữa -> sửa, chữa)
        val c2 = typeWithPrev("chuwax", "sữa")
        assertEquals("chữa", c2.combiningStateFeedback.toString())
        assertNotNull(c2.lastRetroBigramFix)
        assertEquals("sữa", c2.lastRetroBigramFix?.originalPrev)
        assertEquals("sửa", c2.lastRetroBigramFix?.fixedPrev)

        // 2 undos of "sữa chữa" -> added to Ignore List -> 3rd time no retro fix
        assertFalse(VietTelexSettings.recordSlipUndo(prefs, "sữa chữa"))
        assertTrue(VietTelexSettings.recordSlipUndo(prefs, "sữa chữa"))
        val c2AfterIgnore = typeWithPrev("chuwax", "sữa")
        assertNull(c2AfterIgnore.lastRetroBigramFix)
    }

    @Test
    fun proofreadSentenceOfflineAppliesBigramFixesAndPreservesValidPhrases() {
        VietTelexSettings.ignoredWords = emptySet()
        val input = "hôm này tôi suy nghỉ về việc sữa chữa từ động khi đi lam"
        val expected = "Hôm nay tôi suy nghĩ về việc sửa chữa tự động khi đi làm"
        assertEquals(expected, VietTelexSlipFixer.proofreadSentenceOffline(input))

        val valid = "Hôm qua tôi uống sữa rồi nghỉ ngơi từ từ"
        assertEquals(valid, VietTelexSlipFixer.proofreadSentenceOffline(valid))
    }

    // ---- Lane 2: Soft 3-Slot Contextual Suggestions ----

    @Test
    fun lane2_threeSlotSuggestionsForUnaccentedVietnameseWords() {
        val khong = VietBigramDictionary.suggestThreeSlots("khong")
        assertEquals(3, khong.size)
        assertEquals("không", khong[0])
        assertTrue("Expected khống in $khong", "khống" in khong)
        assertTrue("Expected khổng in $khong", "khổng" in khong)

        val duoc = VietBigramDictionary.suggestThreeSlots("duoc")
        assertTrue(duoc.size in 2..3)
        assertEquals("được", duoc[0])
        assertTrue("Expected dược in $duoc", "dược" in duoc)

        val nguoi = VietBigramDictionary.suggestThreeSlots("nguoi")
        assertTrue(nguoi.size in 2..3)
        assertEquals("người", nguoi[0])

        val ngay = VietBigramDictionary.suggestThreeSlots("ngay")
        assertEquals(3, ngay.size)
        assertEquals("ngày", ngay[0])
        assertTrue("Expected ngay in $ngay", "ngay" in ngay)

        val chuyen = VietBigramDictionary.suggestThreeSlots("chuyen")
        assertEquals(3, chuyen.size)
        assertEquals("chuyện", chuyen[0])

        // Preserves initial capitalization
        val khongCap = VietBigramDictionary.suggestThreeSlots("Khong")
        assertEquals("Không", khongCap[0])
        assertTrue(khongCap.all { it[0].isUpperCase() })
    }

    @Test
    fun lane2_threeSlotSuggestionsPrioritizeBigramContextHoiNgaAndOnsetConfusions() {
        // Context-aware center slot (#1)
        val homNay = VietBigramDictionary.suggestThreeSlots("nay", prevWord = "hôm")
        assertTrue(homNay.size in 2..3)
        assertEquals("nay", homNay[0])
        assertTrue("Expected này as backup in $homNay", "này" in homNay)

        val suyNghi = VietBigramDictionary.suggestThreeSlots("nghi", prevWord = "suy")
        assertTrue(suyNghi.size in 2..3)
        assertEquals("nghĩ", suyNghi[0])
        assertTrue("Expected nghỉ as backup in $suyNghi", "nghỉ" in suyNghi)

        val uongSua = VietBigramDictionary.suggestThreeSlots("sua", prevWord = "uống")
        assertEquals("sữa", uongSua[0])

        val chinhSua = VietBigramDictionary.suggestThreeSlots("sua", prevWord = "chỉnh")
        assertEquals("sửa", chinhSua[0])

        // Hỏi/ngã soft alternatives
        val suyNghiHoi = VietBigramDictionary.suggestThreeSlots("nghỉ", prevWord = "suy")
        assertEquals("nghĩ", suyNghiHoi[0])
        assertTrue("nghỉ" in suyNghiHoi)

        val chinhSuaNga = VietBigramDictionary.suggestThreeSlots("sữa", prevWord = "chỉnh")
        assertEquals("sửa", chinhSuaNga[0])
        assertTrue("sữa" in chinhSuaNga)

        // Onset confusions: tr/ch, s/x, l/n (soft suggestions ONLY, never auto-fixed)
        val cauTruyen = VietBigramDictionary.suggestThreeSlots("truyện", prevWord = "câu")
        assertEquals("chuyện", cauTruyen[0])
        assertTrue("truyện" in cauTruyen)

        val lamXao = VietBigramDictionary.suggestThreeSlots("xao", prevWord = "làm")
        assertEquals("sao", lamXao[0])

        val choLen = VietBigramDictionary.suggestThreeSlots("lên", prevWord = "cho")
        assertEquals("nên", choLen[0])
        assertTrue("lên" in choLen)
    }

    @Test
    fun lane2_disablesSuggestionsForEnglishNumbersSpecialCharsAndAcronyms() {
        val blocked = listOf(
            "windows", "update", "hello", "github", "browser", "comment", "password",
            "150k", "2026", "user@gmail.com", "https://a.vn", "APK", "VND", "iPhone", "ok", "ko",
        )
        for (token in blocked) {
            assertTrue(
                "Expected empty suggestions for '$token', got ${VietBigramDictionary.suggestThreeSlots(token)}",
                VietBigramDictionary.suggestThreeSlots(token).isEmpty(),
            )
        }
    }

    private class InMemoryPrefs : SharedPreferences {
        private val data = LinkedHashMap<String, Any?>()
        override fun getAll(): MutableMap<String, *> = LinkedHashMap(data)
        override fun getString(key: String?, defValue: String?): String? = (data[key] as? String) ?: defValue
        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            (data[key] as? Set<String>)?.let { LinkedHashSet(it) } ?: defValues
        override fun getInt(key: String?, defValue: Int): Int = (data[key] as? Int) ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = (data[key] as? Long) ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = (data[key] as? Float) ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = (data[key] as? Boolean) ?: defValue
        override fun contains(key: String?): Boolean = data.containsKey(key)
        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val pending = LinkedHashMap<String, Any?>()
            private val removals = LinkedHashSet<String>()
            private var clearAll = false
            override fun putString(key: String?, value: String?) = apply { if (key != null) { removals.remove(key); pending[key] = value } }
            override fun putStringSet(key: String?, values: MutableSet<String>?) = apply { if (key != null) { removals.remove(key); pending[key] = values?.let { LinkedHashSet(it) } } }
            override fun putInt(key: String?, value: Int) = apply { if (key != null) { removals.remove(key); pending[key] = value } }
            override fun putLong(key: String?, value: Long) = apply { if (key != null) { removals.remove(key); pending[key] = value } }
            override fun putFloat(key: String?, value: Float) = apply { if (key != null) { removals.remove(key); pending[key] = value } }
            override fun putBoolean(key: String?, value: Boolean) = apply { if (key != null) { removals.remove(key); pending[key] = value } }
            override fun remove(key: String?) = apply { if (key != null) { pending.remove(key); removals.add(key) } }
            override fun clear() = apply { clearAll = true }
            override fun commit(): Boolean { apply(); return true }
            override fun apply() {
                if (clearAll) data.clear()
                for (k in removals) data.remove(k)
                data.putAll(pending)
            }
        }
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
    }
}
