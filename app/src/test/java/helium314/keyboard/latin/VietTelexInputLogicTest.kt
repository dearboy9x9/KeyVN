// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.os.Message
import android.text.InputType
import android.view.inputmethod.EditorInfo
import androidx.core.content.edit
import helium314.keyboard.ShadowInputMethodManager2
import helium314.keyboard.ShadowInputMethodService
import helium314.keyboard.ShadowInputMethodService.Companion.composingEnd
import helium314.keyboard.ShadowInputMethodService.Companion.composingStart
import helium314.keyboard.ShadowInputMethodService.Companion.selectionEnd
import helium314.keyboard.ShadowInputMethodService.Companion.selectionStart
import helium314.keyboard.ShadowLocaleManagerCompat
import helium314.keyboard.event.Event
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.common.LocaleUtils.constructLocale
import helium314.keyboard.latin.dictionary.Dictionary
import helium314.keyboard.latin.inputlogic.InputLogic
import helium314.keyboard.latin.suggestions.SuggestedWordInfo
import helium314.keyboard.latin.suggestions.SuggestedWords
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.viettelex.PersonalShortcutExpander
import helium314.keyboard.viettelex.PersonalShortcutExpander.ShortcutEntry
import helium314.keyboard.viettelex.VietTelexHooks
import helium314.keyboard.viettelex.VietTelexSettings
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * End-to-end Vietnamese Telex typing through LatinIME / InputLogic / WordComposer, using the
 * InputLogicTest shadows. This is the guard for upstream syncs: if a HeliBoard change bypasses a
 * VietTelexHooks call, these tests fail even though the engine tests still pass.
 */
@RunWith(RobolectricTestRunner::class)
@Config(shadows = [
    ShadowLocaleManagerCompat::class,
    ShadowInputMethodManager2::class,
    ShadowInputMethodService::class,
    ShadowKeyboardSwitcher::class,
    ShadowHandler::class,
    ShadowFacilitator2::class,
])
class VietTelexInputLogicTest {
    private val latinIME = Robolectric.setupService(LatinIME::class.java)
    private val text get() = ShadowInputMethodService.text

    @BeforeTest
    fun reset() {
        ShadowInputMethodService.reset()
        latinIME.prefs().edit { clear() }
        VietTelexSettings.install(latinIME)
        PersonalShortcutExpander.clearForTesting()
        setText("")
        // after starting input: onStartInputView would restart combining with the (shadowed) system subtype
        latinIME.switchToSubtype(SubtypeSettings.getResourceSubtypesForLocale("vi".constructLocale()).first())
    }

    @AfterTest
    fun tearDown() {
        PersonalShortcutExpander.clearForTesting()
    }

    @Test fun composesTelex() {
        type("tieengs vieejt ")
        assertEquals("tiếng việt ", text)
    }

    @Test fun autoRestoresEnglishAtBoundary() {
        type("text google ")
        assertEquals("text google ", text)
    }

    @Test fun autoRestoreCanBeDisabled() {
        latinIME.prefs().edit { putBoolean(VietTelexSettings.PREF_AUTO_RESTORE, false) }
        type("user ")
        assertEquals("ủe ", text)
    }

    @Test fun keepsEnglishSentenceInContext() {
        type("his car is very fast ")
        assertEquals("his car is very fast ", text)
    }

    @Test fun reEditAfterBackspace() {
        type("anh ")
        delete()
        type("s")
        assertEquals("ánh", text)
    }

    @Test fun reEditAutoRestoredWordAfterBackspace() {
        type("vieet ")
        assertEquals("vieet ", text)
        delete()
        type("j")
        assertEquals("việt", text)
    }

    @Test fun reEditAfterCursorMoveThenMoreLetters() {
        type("tiee nay")
        setCursorPosition(3)
        type("ngs")
        assertEquals("tiếng nay", text)
    }

    @Test fun reEditDisabledKeepsLettersLiteral() {
        latinIME.prefs().edit { putBoolean(VietTelexSettings.PREF_RE_EDIT_WORDS, false) }
        type("tiee nay")
        setCursorPosition(3)
        type("ngs")
        assertEquals("tiêngs nay", text)
    }





    @Test fun typingAfterAppClearsFieldWhileComposing() {
        type("nguwo")
        assertEquals("ngưo", text)
        clearFieldExternally() // e.g. the X button of a search box
        type("dduwow")
        assertEquals("đươ", text)
    }

    // ------- Dev4: Mechanism A (trailing stray consonant + punctuation + 1-Backspace undo + suggestion purge) -------

    @Test fun mechanismA_fixesVayhNayhDayhAcrossSpacePunctuationAndBothOrders() {
        type("vaayjh ")
        assertEquals("vậy ", text)

        setText("")
        type("vaayjh.")
        assertEquals("vậy.", text)

        setText("")
        type("vaayjh,")
        assertEquals("vậy,", text)

        setText("")
        type("vaayhj ")
        assertEquals("vậy ", text)

        setText("")
        type("vaayhj.")
        assertEquals("vậy.", text)

        setText("")
        type("nayfh ")
        assertEquals("này ", text)

        setText("")
        type("nayhf ")
        assertEquals("này ", text)

        setText("")
        type("ddaaysh.")
        assertEquals("đấy.", text)

        setText("")
        type("ddaayhs.")
        assertEquals("đấy.", text)
    }

    @Test fun mechanismA_oneBackspaceUndoWorksAfterSpaceAndPeriod() {
        // Space boundary 1-Backspace undo
        type("vaayjh ")
        assertEquals("vậy ", text)
        delete()
        assertEquals("vậyh", text)
        // 2nd Backspace deletes 'h' normally
        delete()
        assertEquals("vậy", text)

        // Period boundary 1-Backspace undo
        setText("")
        type("vaayjh.")
        assertEquals("vậy.", text)
        delete()
        assertEquals("vậyh", text)
        // Pressing '.' right after undo keeps "vậyh." without re-auto-fixing immediately
        type(".")
        assertEquals("vậyh.", text)
    }

    @Test fun mechanismA_purgesInvalidVayhCandidateFromSuggestionsAfterDeletingH() {
        // 1. Stale retrieveOlderSuggestions must drop carried-over KIND_TYPED / invalid "vậyh"
        val prevTyped = SuggestedWordInfo(
            "vậyh", "", SuggestedWordInfo.MAX_SCORE, SuggestedWordInfo.KIND_TYPED,
            Dictionary.DICTIONARY_USER_TYPED, SuggestedWordInfo.NOT_AN_INDEX, SuggestedWordInfo.NOT_A_CONFIDENCE
        )
        val prevCenterCopy = SuggestedWordInfo(
            "vậyh", "", 0, SuggestedWordInfo.KIND_TYPED,
            Dictionary.DICTIONARY_USER_TYPED, SuggestedWordInfo.NOT_AN_INDEX, SuggestedWordInfo.NOT_A_CONFIDENCE
        )
        val prevFix = SuggestedWordInfo(
            "vậy", "", SuggestedWordInfo.MAX_SCORE - 1, SuggestedWordInfo.KIND_CORRECTION,
            Dictionary.DICTIONARY_USER_TYPED, SuggestedWordInfo.NOT_AN_INDEX, SuggestedWordInfo.NOT_A_CONFIDENCE
        )
        val previousWords = SuggestedWords(
            arrayListOf(prevTyped, prevCenterCopy, prevFix),
            null, prevTyped, false, false, false, InputStyle.TYPING, SuggestedWords.NOT_A_SEQUENCE_NUMBER
        )
        val newTyped = SuggestedWordInfo(
            "vậy", "", SuggestedWordInfo.MAX_SCORE, SuggestedWordInfo.KIND_TYPED,
            Dictionary.DICTIONARY_USER_TYPED, SuggestedWordInfo.NOT_AN_INDEX, SuggestedWordInfo.NOT_A_CONFIDENCE
        )
        val older = InputLogic.retrieveOlderSuggestions(newTyped, previousWords, Locale.forLanguageTag("vi"))
        val words = (0 until older.size).map { older.getWord(it) }
        assertEquals(listOf("vậy"), words)
        assertFalse(words.contains("vậyh"))

        // 2. VietTelexHooks.addSuggestions must also prune invalid "vậyh" coming from UserHistoryDictionary
        val wc = WordComposer()
        wc.restartCombining("viet_telex")
        for (ch in "vaayjh") {
            val ev = wc.processEvent(Event.createSoftwareKeypressEvent(ch.code, 0, 0, 0, false))
            if (!ev.isConsumed) wc.applyProcessedEvent(ev)
        }
        val delEv = wc.processEvent(
            Event.createSoftwareKeypressEvent(
                Event.NOT_A_CODE_POINT, KeyCode.DELETE, 0,
                Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false
            )
        )
        if (!delEv.isConsumed) wc.applyProcessedEvent(delEv)
        assertEquals("vậy", wc.typedWord)

        val pollutedHistory = arrayListOf(
            SuggestedWordInfo("vậyh", "", 200, SuggestedWordInfo.KIND_CORRECTION,
                Dictionary.DICTIONARY_USER_TYPED, SuggestedWordInfo.NOT_AN_INDEX, SuggestedWordInfo.NOT_A_CONFIDENCE),
            SuggestedWordInfo("vây", "", 150, SuggestedWordInfo.KIND_CORRECTION,
                Dictionary.DICTIONARY_USER_TYPED, SuggestedWordInfo.NOT_AN_INDEX, SuggestedWordInfo.NOT_A_CONFIDENCE),
        )
        VietTelexHooks.addSuggestions(wc, "vậy", pollutedHistory, Locale.forLanguageTag("vi"))
        assertFalse(pollutedHistory.any { it.word == "vậyh" })
    }

    // ------- Dev4: Mechanism B (Patterns 2 & 3, belated onUpdateSelection, persistence, anti-junk, Undo Immunity) -------

    @Test fun mechanismB_pattern2_inComposingBackspaceWithEnterAndSpaceLearnsAndPersists() {
        // Multi-line chat input (like WeChat/Zalo/Messenger) where Enter commits '\n'
        ShadowInputMethodService.currentInputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        setText("")

        // Use "khoongpq" -> "khôngpq", NOT covered by static rules (2 stray chars)
        assertNull(helium314.keyboard.viettelex.VietTelexSlipFixer.fix("khoongpq", "khôngpq"))

        // Observation 1: Pattern 2 with Enter (editor action / Send -> commitBeforeEditorAction)
        type("khoongpq")
        assertEquals("khôngpq", text)
        delete()
        delete()
        assertEquals("không", text)
        pressEnter()
        assertEquals("không", text)
        assertFalse(VietTelexSettings.personalTypoPairs.containsKey("khoongpq"))

        // Observation 2: Pattern 2 with Space
        setText("")
        type("khoongpq")
        delete()
        delete()
        type(" ")
        assertEquals("không ", text)
        assertEquals("không", VietTelexSettings.personalTypoPairs["khoongpq"])

        // Reload from SharedPreferences (simulates keyboard restart) -> pair persists
        VietTelexSettings.personalTypoPairs = emptyMap()
        VietTelexSettings.install(latinIME)
        assertEquals("không", VietTelexSettings.personalTypoPairs["khoongpq"])

        // 3rd time: auto-fixes on Space and '.' and appears as top suggestion while composing
        setText("")
        type("khoongpq ")
        assertEquals("không ", text)

        setText("")
        type("khoongpq.")
        assertEquals("không.", text)

        val wc = WordComposer()
        wc.restartCombining("viet_telex")
        for (ch in "khoongpq") {
            val ev = wc.processEvent(Event.createSoftwareKeypressEvent(ch.code, 0, 0, 0, false))
            if (!ev.isConsumed) wc.applyProcessedEvent(ev)
        }
        val strip = ArrayList<SuggestedWordInfo>()
        VietTelexHooks.addSuggestions(wc, wc.typedWord, strip, Locale.forLanguageTag("vi"))
        assertTrue(strip.isNotEmpty() && strip.first().word == "không")
    }

    @Test fun mechanismB_pattern3_deletePeriodAndWrongCharsWithEnterAndBelatedSelectionUpdate() {
        // Multi-line chat input (like WeChat/Zalo/Messenger)
        ShadowInputMethodService.currentInputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        setText("")

        // Use "khônk" (from "khoonk"): NOT covered by static rules (khôn is valid VN but not in VietCommonSyllables)
        assertNull(helium314.keyboard.viettelex.VietTelexSlipFixer.fix("khoonk", "khônk"))

        // Observation 1: "khônk." -> Backspace '.' -> belated onUpdateSelection -> Backspace 'k' -> Enter (newline '\n')
        type("khoonk.")
        assertEquals("khônk.", text)
        delete() // deletes '.'
        assertEquals("khônk", text)
        // Simulate belated WeChat/Zalo onUpdateSelection arriving right after deleting '.'
        emitBelatedSelectionUpdate(text.length)
        delete() // deletes 'k'
        assertEquals("khôn", text)
        emitBelatedSelectionUpdate(text.length)
        pressNewlineEnter()
        assertEquals("khôn\n", text)
        assertFalse(VietTelexSettings.personalTypoPairs.containsKey("khônk"))

        // Observation 2: repeat Pattern 3 with editor-action Enter (Send) -> activates learned pair
        setText("")
        type("khoonk.")
        assertEquals("khônk.", text)
        delete()
        delete()
        emitBelatedSelectionUpdate(text.length)
        pressEnter()
        assertEquals("khôn", text)
        assertEquals("khôn", VietTelexSettings.personalTypoPairs["khônk"])

        // 3rd time: auto-fixes directly on '.' and Space
        setText("")
        type("khoonk.")
        assertEquals("khôn.", text)

        setText("")
        type("khoonk ")
        assertEquals("khôn ", text)
    }

    @Test fun mechanismB_antiJunkAndUndoImmunityNeverLearnFalsePairs() {
        // 1. Valid Vietnamese word "thanh" -> Backspace 'h' -> "than" (3x): MUST NOT learn
        repeat(3) {
            setText("")
            type("thanh")
            delete()
            type(" ")
            assertEquals("than ", text)
        }
        assertFalse(VietTelexSettings.personalTypoPairs.containsKey("thanh"))

        // 2. Valid Vietnamese word "đường" -> Backspace 'g' -> "đườn" (3x): MUST NOT learn
        repeat(3) {
            setText("")
            type("dduwowngf")
            assertEquals("đường", text)
            delete()
            type(" ")
            assertEquals("đườn ", text)
        }
        assertFalse(VietTelexSettings.personalTypoPairs.containsKey("đường"))

        // 3. English words (both, path, with, high): MUST NOT be altered or learned
        for (en in listOf("both", "path", "with", "high")) {
            setText("")
            type("$en ")
            assertEquals("$en ", text)
            setText("")
            type("$en.")
            assertEquals("$en.", text)
            repeat(3) {
                setText("")
                type(en)
                delete()
                type(" ")
            }
            assertFalse(VietTelexSettings.personalTypoPairs.containsKey(en))
        }

        // 4. Undo Immunity: 1-Backspace undo after auto-fix must NEVER create a learned pair
        repeat(2) {
            setText("")
            type("vaayjh ")
            assertEquals("vậy ", text)
            delete() // 1-Backspace undo -> restores "vậyh"
            assertEquals("vậyh", text)
            delete() // delete 'h' -> "vậy"
            type(" ")
            assertEquals("vậy ", text)
        }
        assertFalse(VietTelexSettings.personalTypoPairs.containsKey("vậyh"))
        assertFalse(VietTelexSettings.personalTypoPairs.containsKey("vậy"))
    }

    @Test fun priority_personalShortcutAndMathEqualsRemainIntact() {
        PersonalShortcutExpander.setEntriesForTesting(
            listOf(ShortcutEntry(shortcut = "stk", expansion = "số tài khoản", locale = "vi"))
        )

        type("stk ")
        assertEquals("số tài khoản ", text)

        setText("")
        type("50k+20k=")
        assertEquals("50k+20k=70.000", text)
    }

    // ------- helpers (same approach as InputLogicTest) ---------

    private fun type(s: String) = s.forEach {
        latinIME.onEvent(Event.createEventForCodePointFromUnknownSource(it.code))
        handleMessages()
    }

    private fun delete() {
        latinIME.onEvent(Event.createSoftwareKeypressEvent(Event.NOT_A_CODE_POINT, KeyCode.DELETE, 0,
            Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false))
        handleMessages()
    }

    private fun pressEnter() {
        latinIME.onEvent(Event.createEventForCodePointFromUnknownSource(Constants.CODE_ENTER))
        handleMessages()
    }

    private fun pressNewlineEnter() {
        latinIME.onEvent(
            Event.createSoftwareKeypressEvent(
                Event.NOT_A_CODE_POINT, KeyCode.SHIFT_ENTER, 0,
                Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false
            )
        )
        handleMessages()
    }

    /** Simulates a belated OEM/WeChat onUpdateSelection reporting the current cursor without moving it. */
    private fun emitBelatedSelectionUpdate(pos: Int) {
        val oldStart = selectionStart
        val oldEnd = selectionEnd
        selectionStart = pos
        selectionEnd = pos
        composingStart = -1
        composingEnd = -1
        latinIME.onUpdateSelection(oldStart, oldEnd, pos, pos, -1, -1)
        handleMessages()
    }

    private fun setText(newText: String) {
        ShadowInputMethodService.text = newText
        selectionStart = newText.length
        selectionEnd = selectionStart
        composingStart = -1
        composingEnd = -1
        val ei = EditorInfo()
        ei.inputType = ShadowInputMethodService.currentInputType
        ei.imeOptions = EditorInfo.IME_ACTION_NONE
        latinIME.mHandler.onStartInput(ei, false)
        latinIME.mHandler.onStartInputView(ei, false)
        handleMessages()
        latinIME.switchToSubtype(SubtypeSettings.getResourceSubtypesForLocale("vi".constructLocale()).first())
        handleMessages()
    }

    private fun setCursorPosition(pos: Int) {
        val oldStart = selectionStart
        val oldEnd = selectionEnd
        selectionStart = pos
        selectionEnd = pos
        latinIME.onUpdateSelection(oldStart, oldEnd, pos, pos, composingStart, composingEnd)
        handleMessages()
    }

    /** The app empties the field (e.g. a search box's X button) while a word is being composed. */
    private fun clearFieldExternally() {
        val oldStart = selectionStart
        val oldEnd = selectionEnd
        ShadowInputMethodService.text = ""
        selectionStart = 0
        selectionEnd = 0
        composingStart = -1
        composingEnd = -1
        latinIME.onUpdateSelection(oldStart, oldEnd, 0, 0, -1, -1)
        handleMessages()
    }

    // ShadowHandler collects messages in private top-level lists of InputLogicTest.kt
    @Suppress("UNCHECKED_CAST")
    private fun messageList(name: String): MutableList<Message> =
        Class.forName("helium314.keyboard.latin.InputLogicTestKt").getDeclaredField(name)
            .apply { isAccessible = true }.get(null) as MutableList<Message>

    private fun handleMessages() {
        val messages = messageList("messages")
        val delayed = messageList("delayedMessages")
        fun drain() { while (messages.isNotEmpty()) latinIME.mHandler.handleMessage(messages.removeAt(0)) }
        drain()
        while (delayed.isNotEmpty()) {
            val msg = delayed.removeAt(0)
            if (msg.what != 2) latinIME.mHandler.handleMessage(msg) // skip MSG_UPDATE_SUGGESTION_STRIP like InputLogicTest
            drain()
        }
    }
}
