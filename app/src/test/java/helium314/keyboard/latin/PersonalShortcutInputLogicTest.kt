// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.os.Message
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
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.viettelex.PersonalShortcutExpander
import helium314.keyboard.viettelex.PersonalShortcutExpander.ShortcutEntry
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * End-to-end tests for Personal Dictionary Shortcut auto-expansion and 1-Backspace undo
 * through LatinIME / InputLogic / WordComposer.
 */
@RunWith(RobolectricTestRunner::class)
@Config(
    shadows = [
        ShadowLocaleManagerCompat::class,
        ShadowInputMethodManager2::class,
        ShadowInputMethodService::class,
        ShadowKeyboardSwitcher::class,
        ShadowHandler::class,
        ShadowFacilitator2::class,
    ]
)
class PersonalShortcutInputLogicTest {
    private val latinIME = Robolectric.setupService(LatinIME::class.java)
    private val text get() = ShadowInputMethodService.text
    private val viSubtype by lazy { SubtypeSettings.getResourceSubtypesForLocale("vi".constructLocale()).first() }
    private val enSubtype by lazy { SubtypeSettings.getResourceSubtypesForLocale("en_US".constructLocale()).first() }
    private var activeLocaleTag = "vi"

    @BeforeTest
    fun reset() {
        ShadowInputMethodService.reset()
        latinIME.prefs().edit { clear() }
        PersonalShortcutExpander.setEntriesForTesting(
            listOf(
                ShortcutEntry(shortcut = "stk", expansion = "số tài khoản", locale = "vi"),
                ShortcutEntry(shortcut = "mb", expansion = "MB Bank 12345", locale = null),
                ShortcutEntry(shortcut = "đc", expansion = "địa chỉ nhà", locale = "vi"),
                ShortcutEntry(shortcut = "ko", expansion = "không có gì", locale = ""),
                ShortcutEntry(shortcut = "k", expansion = "không", locale = "vi"),
                ShortcutEntry(shortcut = "x", expansion = "nhân", locale = null),
            )
        )
        activeLocaleTag = "vi"
        setText("")
    }

    @AfterTest
    fun tearDown() {
        PersonalShortcutExpander.clearForTesting()
    }

    @Test
    fun autoExpandsLowercaseAndTitleCaseOnSpace() {
        type("stk ")
        assertEquals("số tài khoản ", text)

        setText("")
        type("Stk ")
        assertEquals("Số tài khoản ", text)
    }

    @Test
    fun preservesProperNounAndBankAccountCasing() {
        type("mb ")
        assertEquals("MB Bank 12345 ", text)

        setText("")
        type("Mb ")
        assertEquals("MB Bank 12345 ", text)
    }

    @Test
    fun autoExpandsOnWordEndingPunctuation() {
        val punctuations = listOf(',', '.', '?', '!', ':', ';')
        for (p in punctuations) {
            setText("")
            type("stk$p")
            assertEquals("số tài khoản$p", text, "Failed for punctuation '$p'")
        }
    }

    @Test
    fun shortcutTakesPriorityBeforeSlipFixerWithoutBreakingNormalSlipFix() {
        // "đc" typed as "ddc" in Telex would normally be auto-restored or skipped by slip-fixer;
        // personal shortcut must win cleanly.
        type("ddc ")
        assertEquals("địa chỉ nhà ", text)

        // All-languages empty-locale shortcut "ko" expands cleanly.
        setText("")
        type("ko ")
        assertEquals("không có gì ", text)

        // Regular Telex typing and slip recovery remain unaffected for non-shortcuts.
        setText("")
        type("tieengs vieejt ")
        assertEquals("tiếng việt ", text)
    }

    @Test
    fun doesNotInterfereWithMathExpressionsEndingInEquals() {
        // Even though "k" and "x" are registered shortcuts, '=' must evaluate math normally.
        type("50k+20k=")
        assertEquals("50k+20k=70.000", text)

        setText("")
        type("5x2=")
        assertEquals("5x2=10", text)
    }

    @Test
    fun toggleOffDisablesAutoExpandOnSpaceAndPunctuation() {
        latinIME.prefs().edit {
            putBoolean(Settings.PREF_AUTO_EXPAND_PERSONAL_SHORTCUTS, false)
        }
        setText("") // reload SettingsValues

        type("stk ")
        assertEquals("stk ", text)

        setText("")
        type("stk,")
        assertEquals("stk,", text)
    }

    @Test
    fun singleBackspaceUndoesExpansionAndDoesNotReExpandImmediately() {
        type("stk ")
        assertEquals("số tài khoản ", text)

        delete()
        assertEquals("stk", text)

        // Pressing Space immediately after undo must keep "stk " without re-expanding.
        type(" ")
        assertEquals("stk ", text)
    }

    @Test
    fun singleBackspaceUndoesTitleCasePunctuationAndSecondBackspaceDeletesChar() {
        type("Stk,")
        assertEquals("Số tài khoản,", text)

        delete()
        assertEquals("Stk", text)

        // 2nd Backspace deletes normally.
        delete()
        assertEquals("St", text)
    }

    @Test
    fun typingAfterExpansionCancelsOneBackspaceUndo() {
        type("stk ")
        assertEquals("số tài khoản ", text)

        type("a")
        assertEquals("số tài khoản a", text)

        delete()
        assertEquals("số tài khoản ", text)
    }

    @Test
    fun worksOnEnglishSubtypeForAllLanguagesShortcuts() {
        activeLocaleTag = "en_US"
        setText("")

        type("mb ")
        assertEquals("MB Bank 12345 ", text)

        delete()
        assertEquals("mb", text)
    }

    private fun type(s: String) = s.forEach {
        latinIME.onEvent(Event.createEventForCodePointFromUnknownSource(it.code))
        handleMessages()
    }

    private fun delete() {
        latinIME.onEvent(
            Event.createSoftwareKeypressEvent(
                Event.NOT_A_CODE_POINT,
                KeyCode.DELETE,
                0,
                Constants.NOT_A_COORDINATE,
                Constants.NOT_A_COORDINATE,
                false,
            )
        )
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
        latinIME.mHandler.onStartInput(ei, false)
        latinIME.mHandler.onStartInputView(ei, false)
        handleMessages()
        latinIME.switchToSubtype(if (activeLocaleTag == "en_US") enSubtype else viSubtype)
        handleMessages()
    }

    @Suppress("UNCHECKED_CAST")
    private fun messageList(name: String): MutableList<Message> =
        Class.forName("helium314.keyboard.latin.InputLogicTestKt").getDeclaredField(name)
            .apply { isAccessible = true }.get(null) as MutableList<Message>

    private fun handleMessages() {
        val messages = messageList("messages")
        val delayed = messageList("delayedMessages")
        fun drain() {
            while (messages.isNotEmpty()) latinIME.mHandler.handleMessage(messages.removeAt(0))
        }
        drain()
        while (delayed.isNotEmpty()) {
            val msg = delayed.removeAt(0)
            if (msg.what != 2) latinIME.mHandler.handleMessage(msg)
            drain()
        }
    }
}
