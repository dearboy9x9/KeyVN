// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.viettelex

import android.content.SharedPreferences
import helium314.keyboard.event.Event
import helium314.keyboard.latin.utils.AiProofreadHelper
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Pure-JVM unit tests for the 4-tier offline [VietTelexSlipFixer], offline sentence
 * [VietTelexSlipFixer.proofreadSentenceOffline] hybrid fallback, and [VietTelexSettings]
 * self-learning personal whitelist.
 */
class VietTelexSlipFixerTest {

    @Before
    fun setUp() {
        VietTelexSettings.current = VietTelexSettings.Values()
        VietTelexSettings.ignoredWords = emptySet()
        VietTelexSettings.personalTypoPairs = emptyMap()
    }

    @After
    fun tearDown() {
        VietTelexSettings.ignoredWords = emptySet()
        VietTelexSettings.personalTypoPairs = emptyMap()
    }

    // ---- Tier 1 (Cost 1): Doubled leading/trailing consonants & stray 'w' ----

    @Test
    fun tier1_doubledConsonantsAndStrayW() {
        assertEquals("trường", VietTelexSlipFixer.fix("ttrường"))
        assertEquals("cũng", VietTelexSlipFixer.fix("ccũng"))
        assertEquals("được", VietTelexSlipFixer.fix("đượcc"))
        assertEquals("không", VietTelexSlipFixer.fix("khôngg"))
        assertEquals("viết", VietTelexSlipFixer.fix("vieetws"))
        assertEquals("biết", VietTelexSlipFixer.fix("bietws"))
        assertEquals("tiếng", VietTelexSlipFixer.fix("tieengws"))
        assertEquals("diện", VietTelexSlipFixer.fix("dieenwj"))
        assertEquals("không", VietTelexSlipFixer.fix("khongwo"))
        assertEquals("Viết", VietTelexSlipFixer.fix("Vieetws", isSentenceStart = true))
        assertEquals("Trường", VietTelexSlipFixer.fix("Ttrường", isSentenceStart = true))
    }

    // ---- Tier 2 (Cost 2): Adjacent key transposition (2-thumb rhythm slip) ----

    @Test
    fun tier2_adjacentKeyTranspositions() {
        assertEquals("không", VietTelexSlipFixer.fix("kôhng"))
        assertEquals("Không", VietTelexSlipFixer.fix("Kôhng", isSentenceStart = true))
        assertEquals("người", VietTelexSlipFixer.fix("ngưiof"))
        assertEquals("tiếng", VietTelexSlipFixer.fix("tinegs"))
        assertEquals("muốn", VietTelexSlipFixer.fix("mouns"))
        assertEquals("được", VietTelexSlipFixer.fix("đợuc"))
    }

    // ---- Tier 3 (Cost 3): Delete 1 QWERTY-adjacent stray char ----

    @Test
    fun tier3_deleteQwertyAdjacentStrayChar() {
        assertEquals("không", VietTelexSlipFixer.fix("khônhg"))
        assertEquals("người", VietTelexSlipFixer.fix("ngươigf"))
        assertEquals("có", VietTelexSlipFixer.fix("cpos"))
        assertEquals("dược", VietTelexSlipFixer.fix("duocwjs"))
        assertEquals("được", VietTelexSlipFixer.fix("dduocwjs"))
        assertEquals("viết", VietTelexSlipFixer.fix("vieetsa"))
        assertEquals("học", VietTelexSlipFixer.fix("hocjk"))
        assertEquals("người", VietTelexSlipFixer.fix("nguwowifg"))
    }

    // ---- Tier 4 (Cost 4): u+e+<tone>/o+e+<tone> & QWERTY neighbor substitution ----

    @Test
    fun tier4_ueOeSlipsAndQwertyNeighborSubstitution() {
        assertEquals("tự", VietTelexSlipFixer.fix("tuej"))
        assertEquals("tứ", VietTelexSlipFixer.fix("tues"))
        assertEquals("từ", VietTelexSlipFixer.fix("tuef"))
        assertEquals("tử", VietTelexSlipFixer.fix("tuer"))
        assertEquals("sự", VietTelexSlipFixer.fix("suej"))
        assertEquals("cự", VietTelexSlipFixer.fix("cuej"))
        assertEquals("nữ", VietTelexSlipFixer.fix("nuer"))
        assertEquals("nữ", VietTelexSlipFixer.fix("nuex"))
        assertEquals("dứ", VietTelexSlipFixer.fix("dues"))
        assertEquals("chứ", VietTelexSlipFixer.fix("chues"))
        assertEquals("thự", VietTelexSlipFixer.fix("thuej"))
        assertEquals("tới", VietTelexSlipFixer.fix("toeis"))
        assertEquals("được", VietTelexSlipFixer.fix("dduoejc"))
        assertEquals("người", VietTelexSlipFixer.fix("ngyoiwf"))
        assertEquals("không", VietTelexSlipFixer.fix("khpng"))
    }

    // ---- Strict syllable validator ----

    @Test
    fun strictValidatorEnforcesStopCodaTonesAndDiphthongs() {
        assertTrue(VietTelexSlipFixer.isValidVietnameseSyllable("không"))
        assertTrue(VietTelexSlipFixer.isValidVietnameseSyllable("được"))
        assertTrue(VietTelexSlipFixer.isValidVietnameseSyllable("viết"))
        assertTrue(VietTelexSlipFixer.isValidVietnameseSyllable("quẻ"))
        assertTrue(VietTelexSlipFixer.isValidVietnameseSyllable("khỏe"))
        // Stop coda (c, ch, p, t) cannot take ngang/huyền/hỏi/ngã tones
        assertFalse(VietTelexSlipFixer.isValidVietnameseSyllable("viêt"))
        assertFalse(VietTelexSlipFixer.isValidVietnameseSyllable("hòc"))
        assertFalse(VietTelexSlipFixer.isValidVietnameseSyllable("đưởc"))
        // Open diphthongs without coda are incomplete
        assertFalse(VietTelexSlipFixer.isValidVietnameseSyllable("viê"))
        assertFalse(VietTelexSlipFixer.isValidVietnameseSyllable("ngươ"))
    }

    // ---- Protection lists: chat abbreviations, English, valid VN, proper nouns, numbers, acronyms ----

    @Test
    fun protectsChatAbbreviationsAndAcronymsAndNumbers() {
        val protectedTokens = listOf(
            "k", "ko", "kh", "dc", "đc", "đk", "dk", "ok", "oke", "oki", "uk", "uh", "uhm",
            "ntn", "tks", "cx", "cg", "bt", "nt", "đt", "dt", "sdt", "stk", "fb", "zl", "clb",
            "vl", "vcl", "vkl", "đm", "dm", "cmn", "ad", "ib", "rep", "acc", "app", "apk", "api",
            "key", "pro", "max", "air", "vip", "gym", "elo", "vnd", "usd", "usdt", "cny",
            "150k", "5.992", "APK", "VND", "USB", "HTML",
        )
        for (token in protectedTokens) {
            assertNull("Protected token '$token' must not be altered", VietTelexSlipFixer.fix(token))
        }
    }

    @Test
    fun protectsCommonEnglishWordsAndMorphology() {
        val englishWords = listOf(
            "true", "blue", "due", "clue", "glue", "fuel", "duel", "cue", "hue", "sue",
            "guest", "queue", "quiet", "quick", "quite", "text", "windows", "folder",
            "browser", "cursor", "wifi", "google", "update", "budget", "sentry",
            "case", "more", "care", "hard", "user", "iPhone", "YouTube",
            "action", "coding", "payment", "string", "block", "flash", "zoom",
        )
        for (word in englishWords) {
            assertNull("English word '$word' must not be altered", VietTelexSlipFixer.fix(word))
        }
    }

    @Test
    fun protectsValidVietnameseUeAndOeWords() {
        val validCases = listOf(
            "quer" to "quẻ",
            "quees" to "quế",
            "quee" to "quê",
            "huees" to "huế",
            "tueej" to "tuệ",
            "thuee" to "thuê",
            "khoer" to "khỏe",
            "nhoef" to "nhòe",
            "loef" to "loè",
        )
        for ((raw, validWord) in validCases) {
            assertNull(
                "Valid Vietnamese word '$validWord' ($raw) must not be altered",
                VietTelexSlipFixer.fix(raw, committedWord = validWord)
            )
        }
    }

    @Test
    fun protectsMidSentenceProperNounsDoubleTapUndoAndIncompleteVieet() {
        // Mid-sentence capitalized proper nouns are protected
        assertNull(VietTelexSlipFixer.fix("Vieetsa", isSentenceStart = false))
        assertNull(VietTelexSlipFixer.fix("Kôhng", isSentenceStart = false))
        assertNull(VietTelexSlipFixer.fix("Hocjk", isSentenceStart = false))
        // Sentence-start capitalized slips are fixed preserving TitleCase
        assertEquals("Viết", VietTelexSlipFixer.fix("Vieetsa", isSentenceStart = true))
        assertEquals("Không", VietTelexSlipFixer.fix("Kôhng", isSentenceStart = true))
        // Explicit Telex double-tap undo produces shorter pure-ASCII committed text
        assertNull(VietTelexSlipFixer.fix("tuww", committedWord = "tuw"))
        assertNull(VietTelexSlipFixer.fix("ass", committedWord = "as"))
        assertNull(VietTelexSlipFixer.fix("aaa", committedWord = "aa"))
        // Auto-restored incomplete "vieet" must stay intact for re-edit
        assertNull(VietTelexSlipFixer.fix("vieet", committedWord = "vieet"))
    }

    // ---- Offline sentence proofreader (hybrid fallback for ✨ button) ----

    @Test
    fun proofreadSentenceOfflineFixesSlipsSpacingAndCapitalizationWhilePreservingNumbersAndUrls() {
        val input = "hôm nay  tôi kôhng  mouns vieetws , tổng là 5.992  đồng .  ngày mai ngưiof ấy sẽ đượcc nghỉ 150k"
        val expected = "Hôm nay tôi không muốn viết, tổng là 5.992 đồng. Ngày mai người ấy sẽ được nghỉ 150k"
        assertEquals(expected, AiProofreadHelper.proofreadSentenceOffline(input))

        // Protects URLs, emails, chat abbreviations, acronyms, emojis, and multiline structure
        val complex = "ko  đc gửi stk  qua https://aistudio.google.com/apikey  nhé !  tuej kiểm tra file APK 😊"
        val complexExpected = "Ko đc gửi stk qua https://aistudio.google.com/apikey nhé! Tự kiểm tra file APK 😊"
        assertEquals(complexExpected, VietTelexSlipFixer.proofreadSentenceOffline(complex))
    }

    // ---- Self-learning personal whitelist (>= 2 undos) ----

    @Test
    fun selfLearningWhitelistLearnsAfterTwoUndosAndCanBeManaged() {
        val prefs = InMemorySharedPreferences()

        // Before learning: "kôhng" is fixed to "không"
        assertEquals("không", VietTelexSlipFixer.fix("kôhng"))

        // 1st undo: count = 1 -> NOT yet learned
        assertFalse(VietTelexSettings.recordSlipUndo(prefs, "kôhng"))
        assertFalse(VietTelexSettings.isWordIgnored("kôhng"))
        assertEquals("không", VietTelexSlipFixer.fix("kôhng"))

        // 2nd undo: count = 2 -> LEARNED into personal whitelist
        assertTrue(VietTelexSettings.recordSlipUndo(prefs, "Kôhng"))
        assertTrue(VietTelexSettings.isWordIgnored("kôhng"))
        assertEquals(listOf("kôhng"), VietTelexSettings.getIgnoredWordsSorted(prefs))

        // Both single-word fixer and offline sentence proofreader now skip "kôhng"
        assertNull(VietTelexSlipFixer.fix("kôhng"))
        assertEquals(
            "Tôi kôhng viết",
            VietTelexSlipFixer.proofreadSentenceOffline("tôi kôhng vieetws")
        )

        // Removing the word re-enables fixing
        VietTelexSettings.removeIgnoredWord(prefs, "kôhng")
        assertFalse(VietTelexSettings.isWordIgnored("kôhng"))
        assertEquals("không", VietTelexSlipFixer.fix("kôhng"))

        // Clear all resets everything
        VietTelexSettings.recordSlipUndo(prefs, "tuej")
        assertTrue(VietTelexSettings.recordSlipUndo(prefs, "tuej"))
        assertTrue(VietTelexSettings.isWordIgnored("tuej"))
        VietTelexSettings.clearIgnoredWords(prefs)
        assertTrue(VietTelexSettings.getIgnoredWordsSorted(prefs).isEmpty())
        assertEquals("tự", VietTelexSlipFixer.fix("tuej"))
    }

    // ---- Combiner integration & slip-fix record ----

    @Test
    fun combinerIntegrationHonorsSlipFixToggleAndRecordsLastSlipFix() {
        fun typeAndCommit(raw: String, enabled: Boolean): Pair<String, VietTelexCombiner.SlipFixRecord?> {
            VietTelexSettings.current = VietTelexSettings.Values(telexSlipFix = enabled)
            val combiner = VietTelexCombiner()
            for (ch in raw) {
                combiner.processEvent(arrayListOf(), Event.createSoftwareKeypressEvent(ch.code, 0, 0, 0, false))
            }
            val result = combiner.commitBoundary(applySlipFix = true, isSentenceStart = true)
            return result to combiner.lastSlipFix
        }

        val (fixed1, rec1) = typeAndCommit("vieetws", enabled = true)
        assertEquals("viết", fixed1)
        assertNotNull(rec1)
        assertEquals("viết", rec1?.fixedWord)

        assertEquals("tự", typeAndCommit("tuej", enabled = true).first)
        assertEquals("sự", typeAndCommit("suej", enabled = true).first)
        assertEquals("biết", typeAndCommit("bietws", enabled = true).first)
        assertEquals("tiếng", typeAndCommit("tieengws", enabled = true).first)
        assertEquals("không", typeAndCommit("khpng", enabled = true).first)
        assertEquals("người", typeAndCommit("ngyoiwf", enabled = true).first)

        // When setting is OFF, raw auto-restored words remain unchanged and no slip record is stored
        val (offResult, offRec) = typeAndCommit("vieetws", enabled = false)
        assertEquals("vieetws", offResult)
        assertNull(offRec)

        // Tier 5 Combiner integration: hoomvnay -> "hôm nay" with clean SlipFixRecord for 1-Backspace Undo
        val (splitResult, splitRec) = typeAndCommit("hoomvnay", enabled = true)
        assertEquals("hôm nay", splitResult)
        assertNotNull(splitRec)
        assertEquals("hoomvnay", splitRec?.originalWord)
        assertEquals("hôm nay", splitRec?.fixedWord)
    }

    // ---- Tier 5 (Cost 5): Space-splitting (bottom-row v/b/n/m slip & missing Space) ----

    @Test
    fun tier5_splitsBottomRowKeySlipsForSpace() {
        assertEquals("hôm nay", VietTelexSlipFixer.fix("hoomvnay"))
        assertEquals("không biết", VietTelexSlipFixer.fix("khoongnbieets"))
        assertEquals("ăn cơm", VietTelexSlipFixer.fix("ănvcơm"))
        assertEquals("ăn cơm", VietTelexSlipFixer.fix("awnvcowm"))
        assertEquals("tôi đang", VietTelexSlipFixer.fix("tôibđang"))
        assertEquals("tôi đang", VietTelexSlipFixer.fix("tooibddang"))
        assertEquals("không biết", VietTelexSlipFixer.fix("khoongmbieets"))
        assertEquals("hôm nay", VietTelexSlipFixer.fix("hômvnay"))
    }

    @Test
    fun tier5_splitsMissingSpaceBetweenTwoVietnameseSyllables() {
        assertEquals("đi làm", VietTelexSlipFixer.fix("đilàm"))
        assertEquals("đi làm", VietTelexSlipFixer.fix("ddilamf"))
        assertEquals("không biết", VietTelexSlipFixer.fix("khoongbieets"))
        assertEquals("làm việc", VietTelexSlipFixer.fix("làmviệc"))
        assertEquals("làm việc", VietTelexSlipFixer.fix("lamfvieecj"))
        assertEquals("hôm nay", VietTelexSlipFixer.fix("hoomnay"))
        assertEquals("tôi đang", VietTelexSlipFixer.fix("tôiđang"))
    }

    @Test
    fun tier5_preservesInitialCapitalizationAndProtectsCamelAllCapsAndMidSentenceProperNouns() {
        assertEquals("Hôm nay", VietTelexSlipFixer.fix("Hoomvnay", isSentenceStart = true))
        assertEquals("Không biết", VietTelexSlipFixer.fix("Khoongnbieets", isSentenceStart = true))
        assertEquals("Đi làm", VietTelexSlipFixer.fix("Đilàm", isSentenceStart = true))
        assertEquals("Ăn cơm", VietTelexSlipFixer.fix("Ănvcơm", isSentenceStart = true))

        // Mid-sentence capitalized proper nouns, ALLCAPS, and CamelCase must NEVER be split
        assertNull(VietTelexSlipFixer.fix("Hoomvnay", isSentenceStart = false))
        assertNull(VietTelexSlipFixer.fix("HOOMVNAY", isSentenceStart = true))
        assertNull(VietTelexSlipFixer.fix("HoomVnay", isSentenceStart = true))
        assertNull(VietTelexSlipFixer.fix("ĐiLàm", isSentenceStart = true))
    }

    @Test
    fun tier5_neverSplitsEnglishBrandsTechOrSpecialTokens() {
        val mustStayIntact = listOf(
            "comment", "android", "window", "banner", "github", "kotlin",
            "vietnam", "shopee", "backup", "button", "update", "gemini", "wechat",
            "number", "summer", "dinner", "manner", "corner", "master", "member",
            "bacon", "canon", "lemon", "human", "common", "hanoi", "saigon", "danang",
            "samsung", "telegram", "whatsapp", "instagram", "firebase", "supabase",
            "hoomvnay1", "comment123", "user_name", "a@b.com", "https://github.com",
        )
        for (word in mustStayIntact) {
            assertNull("Protected word '$word' must NOT be split or modified", VietTelexSlipFixer.fix(word))
        }

        // Ignore List must also block Tier 5
        assertNull(VietTelexSlipFixer.fix("hoomvnay", ignoredWords = setOf("hoomvnay")))
    }

    // ---- Missing-key slip recovery (e.g. koong -> không, ngưoi -> người) ----

    @Test
    fun missingKey_fixesKoongAndNguoiPreservingCase() {
        // Core real-device regressions: Koong -> Không, koong -> không, ngưoi -> người
        assertEquals("không", VietTelexSlipFixer.fix("koong"))
        assertEquals("Không", VietTelexSlipFixer.fix("Koong", isSentenceStart = true))
        assertEquals("không", VietTelexSlipFixer.fix("koong", isSentenceStart = false))
        // Mid-sentence capitalized proper noun remains protected
        assertNull(VietTelexSlipFixer.fix("Koong", isSentenceStart = false))

        // Composed Unicode missing-key variants
        assertEquals("không", VietTelexSlipFixer.fix("kông"))
        assertEquals("Không", VietTelexSlipFixer.fix("Kông", isSentenceStart = true))
        assertEquals("không", VietTelexSlipFixer.fix("khôg"))
        assertEquals("không", VietTelexSlipFixer.fix("khoog"))
        assertEquals("người", VietTelexSlipFixer.fix("ngưoi"))
        assertEquals("Người", VietTelexSlipFixer.fix("Ngưoi", isSentenceStart = true))
        assertEquals("người", VietTelexSlipFixer.fix("ngưoif"))
        assertEquals("người", VietTelexSlipFixer.fix("ngươf"))
        assertEquals("được", VietTelexSlipFixer.fix("đưoc"))
        assertEquals("trước", VietTelexSlipFixer.fix("trưoc"))
        assertEquals("nước", VietTelexSlipFixer.fix("nưoc"))
        assertEquals("những", VietTelexSlipFixer.fix("nhữg"))
        assertEquals("cũng", VietTelexSlipFixer.fix("cũg"))
        assertEquals("những", VietTelexSlipFixer.fix("nhuwgx"))

        // Offline sentence proofreader handles Koong/koong/ngưoi cleanly
        assertEquals(
            "Không biết người ấy không đi",
            VietTelexSlipFixer.proofreadSentenceOffline("koong biết ngưoi ấy koong đi")
        )

        // Combiner end-to-end: typing "Koong" + Space boundary fixes to "Không" and records SlipFixRecord
        val combiner = VietTelexCombiner()
        for (ch in "Koong") {
            combiner.processEvent(arrayListOf(), Event.createSoftwareKeypressEvent(ch.code, 0, 0, 0, false))
        }
        val fixedCap = combiner.commitBoundary(applySlipFix = true, isSentenceStart = true)
        assertEquals("Không", fixedCap)
        assertNotNull(combiner.lastSlipFix)
        assertEquals("Kông", combiner.lastSlipFix?.originalWord)
        assertEquals("Không", combiner.lastSlipFix?.fixedWord)

        // Lowercase mid-sentence Combiner end-to-end: typing "koong" + Space boundary fixes to "không"
        combiner.reset()
        for (ch in "koong") {
            combiner.processEvent(arrayListOf(), Event.createSoftwareKeypressEvent(ch.code, 0, 0, 0, false))
        }
        val fixedLower = combiner.commitBoundary(applySlipFix = true, isSentenceStart = false)
        assertEquals("không", fixedLower)
        assertEquals("kông", combiner.lastSlipFix?.originalWord)
        assertEquals("không", combiner.lastSlipFix?.fixedWord)
    }

    @Test
    fun missingKey_neverAltersKoAbbreviationsValidVnOrEnglishWords() {
        val mustStayNull = listOf(
            // Vietnamese chat shorthand
            "ko", "kh", "dc", "đc", "stk", "ok", "uk", "uh", "k",
            // Valid Vietnamese word (archaic "ngươi" is valid and must never be rewritten)
            "ngươi",
            // English words with double vowels or k/w/j that must NEVER be falsely fixed
            "kong", "noon", "soon", "moon", "boot", "root", "book", "look",
            "cool", "room", "zoom", "loop", "pool", "tool", "door", "poor", "good",
            "food", "mood", "wood", "coffee", "google", "choose", "loose", "goose",
            "agree", "degree", "cookie", "screen", "sleep", "green", "speed", "sweet",
            "bowl", "dawn", "lawn", "down", "town", "allow", "below", "arrow",
            "windows", "update", "comment", "vietnam", "vieet",
        )
        for (token in mustStayNull) {
            assertNull("Token '$token' must NOT be altered by missing-key recovery", VietTelexSlipFixer.fix(token))
        }
    }

    // ---- Personal Typo-Pair Learning lifecycle, priority & LRU ----

    @Test
    fun personalTypoPair_lifecycleLearnApplyAndUnlearnAfterTwoUndos() {
        val prefs = InMemorySharedPreferences()

        // Before learning: neither "đưc" nor "dduwc" is auto-fixed
        assertNull(VietTelexSlipFixer.fix("đưc"))
        assertNull(VietTelexSlipFixer.fix("dduwc"))
        assertTrue(VietTelexSlipFixer.isValidPersonalTypoPair("koong", "không"))
        assertTrue(VietTelexSlipFixer.isValidPersonalTypoPair("đưc", "được"))
        assertTrue(VietTelexSlipFixer.isValidPersonalTypoPair("dduwc", "được"))

        // Observation 1: not activated yet
        assertFalse(VietTelexSettings.recordPersonalTypoObservation(prefs, "dduwc", "được"))
        assertNull(VietTelexSlipFixer.fix("dduwc"))

        // Observation 2: activates personal pair "dduwc" -> "được" immediately in memory
        assertTrue(VietTelexSettings.recordPersonalTypoObservation(prefs, "dduwc", "được"))
        assertEquals("được", VietTelexSettings.personalTypoPairs["dduwc"])

        // 3rd time: automatically fixes with original capitalization preserved
        assertEquals("được", VietTelexSlipFixer.fix("dduwc"))
        assertEquals("Được", VietTelexSlipFixer.fix("Dduwc", isSentenceStart = true))
        assertEquals(
            "Tôi được đi làm",
            VietTelexSlipFixer.proofreadSentenceOffline("tôi dduwc đilàm")
        )

        // Same lifecycle for "đưc" -> "được"
        assertFalse(VietTelexSettings.recordPersonalTypoObservation(prefs, "đưc", "được"))
        assertNull(VietTelexSlipFixer.fix("đưc"))
        assertTrue(VietTelexSettings.recordPersonalTypoObservation(prefs, "đưc", "được"))
        assertEquals("được", VietTelexSlipFixer.fix("đưc"))
        assertEquals("Được", VietTelexSlipFixer.fix("Đưc", isSentenceStart = true))

        // 1st Backspace undo of "dduwc": count = 1, pair remains active
        assertFalse(VietTelexSettings.recordSlipUndo(prefs, "dduwc"))
        assertEquals("được", VietTelexSlipFixer.fix("dduwc"))

        // 2nd Backspace undo of "dduwc": removes personal pair AND moves "dduwc" to Ignore List
        assertTrue(VietTelexSettings.recordSlipUndo(prefs, "dduwc"))
        assertFalse(VietTelexSettings.personalTypoPairs.containsKey("dduwc"))
        assertTrue(VietTelexSettings.isWordIgnored("dduwc"))
        assertNull(VietTelexSlipFixer.fix("dduwc"))

        // Further observations for an ignored word are skipped (Ignore List > Personal Pairs)
        assertFalse(VietTelexSettings.recordPersonalTypoObservation(prefs, "dduwc", "được"))
        assertFalse(VietTelexSettings.recordPersonalTypoObservation(prefs, "dduwc", "được"))
        assertNull(VietTelexSlipFixer.fix("dduwc"))

        // Ignore List also overrides built-in missing-key fix for "koong" after 2 undos
        assertEquals("không", VietTelexSlipFixer.fix("koong"))
        assertFalse(VietTelexSettings.recordSlipUndo(prefs, "koong"))
        assertTrue(VietTelexSettings.recordSlipUndo(prefs, "koong"))
        assertNull(VietTelexSlipFixer.fix("koong"))
    }

    @Test
    fun personalTypoPair_priorityGuardsAndLruLimit() {
        val prefs = InMemorySharedPreferences()

        // Priority: Ignore List > Personal Typo Pairs > Tiers 1-5
        assertEquals("không", VietTelexSlipFixer.fix("kôhng")) // Tier 2 default
        assertEquals(
            "cổng",
            VietTelexSlipFixer.fix(
                "kôhng",
                personalTypoPairs = mapOf("kôhng" to "cổng"),
            )
        )
        assertNull(
            VietTelexSlipFixer.fix(
                "kôhng",
                ignoredWords = setOf("kôhng"),
                personalTypoPairs = mapOf("kôhng" to "cổng"),
            )
        )

        // Rejects unrelated words (user changed mind), valid VN as rawWrong, protected English/chat abbr
        assertFalse(VietTelexSlipFixer.isValidPersonalTypoPair("koong", "được"))
        assertFalse(VietTelexSlipFixer.isValidPersonalTypoPair("koong", "bạn"))
        assertFalse(VietTelexSlipFixer.isValidPersonalTypoPair("asdqwe", "không"))
        assertFalse(VietTelexSlipFixer.isValidPersonalTypoPair("ab", "đi"))
        assertFalse(VietTelexSlipFixer.isValidPersonalTypoPair("anh", "em"))
        assertFalse(VietTelexSlipFixer.isValidPersonalTypoPair("ko", "không"))
        assertFalse(VietTelexSlipFixer.isValidPersonalTypoPair("comment", "cơm"))

        // LRU cap at 300 entries: inserting 305 distinct pairs keeps newest 300 and evicts oldest 5
        for (i in 1..305) {
            val raw = "zz" + i.toString().padStart(3, '0')
            assertFalse(VietTelexSettings.recordPersonalTypoObservation(prefs, raw, "không"))
            assertTrue(VietTelexSettings.recordPersonalTypoObservation(prefs, raw, "không"))
        }
        val stored = VietTelexSettings.readPersonalTypoPairs(prefs)
        assertEquals(VietTelexSettings.PERSONAL_TYPO_MAX_ENTRIES, stored.size)
        assertFalse(stored.containsKey("zz001"))
        assertFalse(stored.containsKey("zz005"))
        assertTrue(stored.containsKey("zz006"))
        assertTrue(stored.containsKey("zz305"))
    }

    // ---- Đợt 3 (v1.9.0): Spatial Touch Scoring from InputPointers ----

    private fun centeredTouchesFor(raw: String): MutableList<VietTelexSlipFixer.TouchPoint?> =
        raw.map { ch -> VietTelexSlipFixer.DEFAULT_QWERTY_CENTERS[ch.lowercaseChar()] }.toMutableList()

    @Test
    fun spatialTouch_disambiguatesTier4CompetingNeighborsByProximity() {
        // "baod": d(3.0, 1.5) neighbors s(2.0, 1.5)->"báo"(183) and r(3.5, 0.5)->"bảo"(194)
        assertEquals("bảo", VietTelexSlipFixer.fix("baod"))

        val baodNearS = centeredTouchesFor("baod").apply {
            this[3] = VietTelexSlipFixer.TouchPoint(2.55f, 1.5f) // left edge of 'd', close to 's'
        }
        assertEquals("báo", VietTelexSlipFixer.fix("baod", touchProfile = VietTelexSlipFixer.TouchProfile(baodNearS)))

        val baodNearR = centeredTouchesFor("baod").apply {
            this[3] = VietTelexSlipFixer.TouchPoint(3.35f, 1.05f) // top-right edge of 'd', close to 'r'
        }
        assertEquals("bảo", VietTelexSlipFixer.fix("baod", touchProfile = VietTelexSlipFixer.TouchProfile(baodNearR)))

        val baodCentered = centeredTouchesFor("baod") // dead-center -> frequency tie-break ("bảo")
        assertEquals("bảo", VietTelexSlipFixer.fix("baod", touchProfile = VietTelexSlipFixer.TouchProfile(baodCentered)))

        // "tuwd": d neighbors f->"từ"(208), r->"tử"(177), s->"tứ"
        assertEquals("từ", VietTelexSlipFixer.fix("tuwd"))

        val tuwdNearS = centeredTouchesFor("tuwd").apply {
            this[3] = VietTelexSlipFixer.TouchPoint(2.55f, 1.5f)
        }
        assertEquals("tứ", VietTelexSlipFixer.fix("tuwd", touchProfile = VietTelexSlipFixer.TouchProfile(tuwdNearS)))

        val tuwdNearR = centeredTouchesFor("tuwd").apply {
            this[3] = VietTelexSlipFixer.TouchPoint(3.20f, 1.02f)
        }
        assertEquals("tử", VietTelexSlipFixer.fix("tuwd", touchProfile = VietTelexSlipFixer.TouchProfile(tuwdNearR)))

        val tuwdNearF = centeredTouchesFor("tuwd").apply {
            this[3] = VietTelexSlipFixer.TouchPoint(3.45f, 1.5f)
        }
        assertEquals("từ", VietTelexSlipFixer.fix("tuwd", touchProfile = VietTelexSlipFixer.TouchProfile(tuwdNearF)))

        // "tooid" (composed surface "tôid"): d near 's' -> "tối", d near 'f' -> "tồi"
        val tooidNearS = centeredTouchesFor("tooid").apply {
            this[4] = VietTelexSlipFixer.TouchPoint(2.55f, 1.5f)
        }
        assertEquals(
            "tối",
            VietTelexSlipFixer.fix("tooid", committedWord = "tôid", touchProfile = VietTelexSlipFixer.TouchProfile(tooidNearS))
        )

        val tooidNearF = centeredTouchesFor("tooid").apply {
            this[4] = VietTelexSlipFixer.TouchPoint(3.45f, 1.5f)
        }
        assertEquals(
            "tồi",
            VietTelexSlipFixer.fix("tooid", committedWord = "tôid", touchProfile = VietTelexSlipFixer.TouchProfile(tooidNearF))
        )
    }

    @Test
    fun spatialTouch_rejectsFarOppositeSideLowFreqNeighborWhileKeepingCoreWords() {
        // "vieetd": only common substitution is d->s ("viết", freq 178 < 200)
        assertEquals("viết", VietTelexSlipFixer.fix("vieetd"))

        val nearS = centeredTouchesFor("vieetd").apply {
            this[5] = VietTelexSlipFixer.TouchPoint(2.55f, 1.5f) // ratio 0.55 -> accept
        }
        assertEquals("viết", VietTelexSlipFixer.fix("vieetd", touchProfile = VietTelexSlipFixer.TouchProfile(nearS)))

        val deadCenter = centeredTouchesFor("vieetd") // ratio 1.0 -> accept
        assertEquals("viết", VietTelexSlipFixer.fix("vieetd", touchProfile = VietTelexSlipFixer.TouchProfile(deadCenter)))

        val farOppositeAwayFromS = centeredTouchesFor("vieetd").apply {
            this[5] = VietTelexSlipFixer.TouchPoint(3.45f, 1.5f) // ratio 1.45 > 1.35 -> reject false fix
        }
        assertNull(VietTelexSlipFixer.fix("vieetd", touchProfile = VietTelexSlipFixer.TouchProfile(farOppositeAwayFromS)))

        // Core high-frequency word "khpng" -> "không" (freq 248 >= 200) remains protected against over-rejection
        val khpngRightEdge = centeredTouchesFor("khpng").apply {
            this[2] = VietTelexSlipFixer.TouchPoint(9.90f, 0.5f)
        }
        assertEquals("không", VietTelexSlipFixer.fix("khpng", touchProfile = VietTelexSlipFixer.TouchProfile(khpngRightEdge)))
    }

    @Test
    fun spatialTouch_disambiguatesTier3StrayCharDeletionByProximity() {
        // "hoomn" (surface "hômn"): m(8.0, 2.5) and n(7.0, 2.5) are horizontal QWERTY neighbors;
        // delete 'n' -> "hôm"(187), delete 'm' -> "hôn"(172).
        assertEquals("hôm", VietTelexSlipFixer.fix("hoomn", committedWord = "hômn"))

        // If 'm' (idx 3) was a glancing touch near 'n' while 'n' (idx 4) was dead-center -> delete 'm' => "hôn"
        val glancingM = centeredTouchesFor("hoomn").apply {
            this[3] = VietTelexSlipFixer.TouchPoint(7.45f, 2.50f) // 'm' glanced near 'n' border
            this[4] = VietTelexSlipFixer.TouchPoint(7.00f, 2.50f) // 'n' dead center
        }
        assertEquals(
            "hôn",
            VietTelexSlipFixer.fix("hoomn", committedWord = "hômn", touchProfile = VietTelexSlipFixer.TouchProfile(glancingM))
        )

        // If 'n' (idx 4) was a glancing touch near 'm' while 'm' (idx 3) was dead-center -> delete 'n' => "hôm"
        val glancingN = centeredTouchesFor("hoomn").apply {
            this[3] = VietTelexSlipFixer.TouchPoint(8.00f, 2.50f) // 'm' dead center
            this[4] = VietTelexSlipFixer.TouchPoint(7.55f, 2.50f) // 'n' glanced near 'm' border
        }
        assertEquals(
            "hôm",
            VietTelexSlipFixer.fix("hoomn", committedWord = "hômn", touchProfile = VietTelexSlipFixer.TouchProfile(glancingN))
        )
    }

    @Test
    fun spatialTouch_densityNormalizedFromPixelArraysAndCombinerIntegration() {
        // Verify identical spatial scoring on two different keyboard densities/sizes (72x96 vs 144x192 px)
        fun profileForScreen(keyW: Float, keyH: Float, dNormX: Float, dNormY: Float): VietTelexSlipFixer.TouchProfile {
            val centers = VietTelexSlipFixer.DEFAULT_QWERTY_CENTERS
            val pts = listOf(
                centers['b']!!,
                centers['a']!!,
                centers['o']!!,
                VietTelexSlipFixer.TouchPoint(dNormX, dNormY),
            )
            val xs = IntArray(pts.size) { (pts[it].x * keyW).toInt() }
            val ys = IntArray(pts.size) { (pts[it].y * keyH).toInt() }
            val profile = VietTelexSlipFixer.TouchProfile.fromPixelArrays(xs, ys, pts.size, keyW, keyH)
            assertNotNull(profile)
            return profile!!
        }

        val compactNearS = profileForScreen(72f, 96f, 2.55f, 1.5f)
        val largeNearS = profileForScreen(144f, 192f, 2.55f, 1.5f)
        assertEquals("báo", VietTelexSlipFixer.fix("baod", touchProfile = compactNearS))
        assertEquals("báo", VietTelexSlipFixer.fix("baod", touchProfile = largeNearS))

        // End-to-end VietTelexCombiner.commitBoundary with TouchProfile
        val combiner = VietTelexCombiner()
        for (ch in "baod") {
            combiner.processEvent(arrayListOf(), Event.createSoftwareKeypressEvent(ch.code, 0, 0, 0, false))
        }
        val fixed = combiner.commitBoundary(applySlipFix = true, isSentenceStart = true, touchProfile = largeNearS)
        assertEquals("báo", fixed)
        assertEquals("baod", combiner.lastSlipFix?.originalWord)
        assertEquals("báo", combiner.lastSlipFix?.fixedWord)
    }

    @Test
    fun spatialTouch_missingOrInvalidCoordinatesFallbackSafelyWithoutCrash() {
        // Null, empty, all-null, and short TouchProfile fall back cleanly to legacy frequency logic
        assertEquals("bảo", VietTelexSlipFixer.fix("baod", touchProfile = null))
        assertEquals("bảo", VietTelexSlipFixer.fix("baod", touchProfile = VietTelexSlipFixer.TouchProfile(emptyList())))
        assertEquals(
            "bảo",
            VietTelexSlipFixer.fix("baod", touchProfile = VietTelexSlipFixer.TouchProfile(listOf(null, null, null, null)))
        )
        assertEquals(
            "bảo",
            VietTelexSlipFixer.fix("baod", touchProfile = VietTelexSlipFixer.TouchProfile(listOf(VietTelexSlipFixer.TouchPoint(1f, 1f))))
        )

        // Invalid dimensions or all-negative sentinel coordinates (hardware/unknown) return null safely
        assertNull(VietTelexSlipFixer.TouchProfile.fromPixelArrays(intArrayOf(100), intArrayOf(100), 1, 0f, 100f))
        assertNull(VietTelexSlipFixer.TouchProfile.fromPixelArrays(intArrayOf(100), intArrayOf(100), 1, 100f, -5f))
        assertNull(VietTelexSlipFixer.TouchProfile.fromPixelArrays(intArrayOf(), intArrayOf(), 0, 100f, 100f))
        assertNull(VietTelexSlipFixer.TouchProfile.fromPixelArrays(intArrayOf(-1, -4), intArrayOf(-1, -4), 2, 100f, 100f))

        // Partial valid coordinates (resumed prefix has -1, newly typed final 'd' has valid coords near 's')
        val partialProfile = VietTelexSlipFixer.TouchProfile.fromPixelArrays(
            xCoords = intArrayOf(-1, -1, -1, 255),
            yCoords = intArrayOf(-1, -1, -1, 150),
            count = 4,
            keyWidth = 100f,
            keyHeight = 100f,
        )
        assertNotNull(partialProfile)
        assertNull(partialProfile!!.touchAt(0))
        assertNotNull(partialProfile.touchAt(3))
        assertEquals("báo", VietTelexSlipFixer.fix("baod", touchProfile = partialProfile))
    }

    // ---- Dev4: General trailing stray consonant recovery & anti-junk protection ----

    @Test
    fun dev4_trailingStrayConsonantFixesBothOrdersAndMarkedSyllables() {
        // Both keystroke orders for vậyh (v-a-a-y-j-h and v-a-a-y-h-j)
        assertEquals("vậy", VietTelexSlipFixer.fix("vaayjh", committedWord = "vậyh"))
        assertEquals("vậy", VietTelexSlipFixer.fix("vaayhj", committedWord = "vaayhj"))
        assertEquals("Vậy", VietTelexSlipFixer.fix("Vaayjh", committedWord = "Vậyh", isSentenceStart = true))
        assertEquals("Vậy", VietTelexSlipFixer.fix("Vaayhj", committedWord = "Vaayhj", isSentenceStart = true))

        // Tone-folded ASCII orders (n-a-y-f-h / n-a-y-h-f) & marked orders (nàyh, đấyh, mớih, rồih, đượch, tôih)
        assertEquals("này", VietTelexSlipFixer.fix("nayfh", committedWord = "nayfh"))
        assertEquals("này", VietTelexSlipFixer.fix("nayhf", committedWord = "nayhf"))
        assertEquals("này", VietTelexSlipFixer.fix("nàyh"))
        assertEquals("đấy", VietTelexSlipFixer.fix("ddaaysh", committedWord = "đấyh"))
        assertEquals("đấy", VietTelexSlipFixer.fix("ddaayhs", committedWord = "ddaayhs"))
        assertEquals("mới", VietTelexSlipFixer.fix("mowish", committedWord = "mớih"))
        assertEquals("rồi", VietTelexSlipFixer.fix("rooifh", committedWord = "rồih"))
        assertEquals("được", VietTelexSlipFixer.fix("dduowcjh", committedWord = "đượch"))
        assertEquals("tôi", VietTelexSlipFixer.fix("tooik", committedWord = "tôik"))

        // Still preserves missing-n before -g words (must NOT drop 'g' to khô/cũ)
        assertEquals("không", VietTelexSlipFixer.fix("khôg"))
        assertEquals("cũng", VietTelexSlipFixer.fix("cũg"))
        assertEquals("những", VietTelexSlipFixer.fix("nhữg"))

        // Still preserves English words ending in -h / -th / -gh
        for (en in listOf("both", "path", "with", "high", "bath", "math", "cash", "push", "wish", "fish")) {
            assertNull("English word '$en' must not be altered", VietTelexSlipFixer.fix(en))
            assertFalse("English word '$en' must not be candidate for learning", VietTelexSlipFixer.isCandidateRawWrongForLearning(en))
        }

        // Valid Vietnamese syllables like thanh / đường must never be altered or treated as rawWrong
        assertNull(VietTelexSlipFixer.fix("thanh"))
        assertNull(VietTelexSlipFixer.fix("đường"))
        assertFalse(VietTelexSlipFixer.isCandidateRawWrongForLearning("thanh"))
        assertFalse(VietTelexSlipFixer.isCandidateRawWrongForLearning("đường"))
        assertFalse(VietTelexSlipFixer.isValidPersonalTypoPair("thanh", "than"))
        assertFalse(VietTelexSlipFixer.isValidPersonalTypoPair("đường", "đườn"))

        // Multi-char stray typo not covered by static rules remains null until learned personally
        assertNull(VietTelexSlipFixer.fix("khôngpq"))
        assertTrue(VietTelexSlipFixer.isValidPersonalTypoPair("khôngpq", "không"))

        // Invalid Vietnamese typo token detector for suggestion strip sanitization
        assertTrue(VietTelexSlipFixer.isInvalidVietnameseTypoToken("vậyh"))
        assertFalse(VietTelexSlipFixer.isInvalidVietnameseTypoToken("vậy"))
        assertFalse(VietTelexSlipFixer.isInvalidVietnameseTypoToken("thanh"))
        assertFalse(VietTelexSlipFixer.isInvalidVietnameseTypoToken("both"))
        assertFalse(VietTelexSlipFixer.isInvalidVietnameseTypoToken("vậyh", ignoredWords = setOf("vậyh")))
    }

    /** Lightweight pure-JVM SharedPreferences stub for fast whitelist tests without Robolectric. */
    private class InMemorySharedPreferences : SharedPreferences {
        private val data = LinkedHashMap<String, Any?>()

        override fun getAll(): MutableMap<String, *> = LinkedHashMap(data)
        override fun getString(key: String?, defValue: String?): String? =
            (data[key] as? String) ?: defValue
        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            (data[key] as? Set<String>)?.let { LinkedHashSet(it) } ?: defValues
        override fun getInt(key: String?, defValue: Int): Int = (data[key] as? Int) ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = (data[key] as? Long) ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = (data[key] as? Float) ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = (data[key] as? Boolean) ?: defValue
        override fun contains(key: String?): Boolean = data.containsKey(key)
        override fun edit(): SharedPreferences.Editor = EditorImpl()
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}

        private inner class EditorImpl : SharedPreferences.Editor {
            private val pending = LinkedHashMap<String, Any?>()
            private val removals = LinkedHashSet<String>()
            private var clearAll = false

            override fun putString(key: String?, value: String?): SharedPreferences.Editor = apply {
                if (key != null) { removals.remove(key); pending[key] = value }
            }
            override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor = apply {
                if (key != null) { removals.remove(key); pending[key] = values?.let { LinkedHashSet(it) } }
            }
            override fun putInt(key: String?, value: Int): SharedPreferences.Editor = apply {
                if (key != null) { removals.remove(key); pending[key] = value }
            }
            override fun putLong(key: String?, value: Long): SharedPreferences.Editor = apply {
                if (key != null) { removals.remove(key); pending[key] = value }
            }
            override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = apply {
                if (key != null) { removals.remove(key); pending[key] = value }
            }
            override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = apply {
                if (key != null) { removals.remove(key); pending[key] = value }
            }
            override fun remove(key: String?): SharedPreferences.Editor = apply {
                if (key != null) { pending.remove(key); removals.add(key) }
            }
            override fun clear(): SharedPreferences.Editor = apply { clearAll = true }
            override fun commit(): Boolean { apply(); return true }
            override fun apply() {
                if (clearAll) data.clear()
                for (k in removals) data.remove(k)
                data.putAll(pending)
            }
        }
    }
}
