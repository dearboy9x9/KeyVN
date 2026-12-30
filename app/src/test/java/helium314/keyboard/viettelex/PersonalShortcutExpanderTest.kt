// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.viettelex

import helium314.keyboard.latin.common.Constants
import helium314.keyboard.viettelex.PersonalShortcutExpander.ShortcutEntry
import java.util.Locale
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PersonalShortcutExpanderTest {
    private val viVn = Locale.forLanguageTag("vi-VN")
    private val vi = Locale.forLanguageTag("vi")
    private val enUs = Locale.forLanguageTag("en-US")

    @AfterTest
    fun tearDown() {
        PersonalShortcutExpander.clearForTesting()
    }

    @Test
    fun lowercaseAndTitleCaseExpansion() {
        PersonalShortcutExpander.setEntriesForTesting(
            listOf(
                ShortcutEntry(shortcut = "stk", expansion = "số tài khoản", locale = "vi"),
                ShortcutEntry(shortcut = "đc", expansion = "địa chỉ nhà", locale = null),
            )
        )

        val lower = PersonalShortcutExpander.lookup("stk", viVn)
        assertNotNull(lower)
        assertEquals("stk", lower.originalTyped)
        assertEquals("số tài khoản", lower.expandedText)

        val title = PersonalShortcutExpander.lookup("Stk", viVn)
        assertNotNull(title)
        assertEquals("Stk", title.originalTyped)
        assertEquals("Số tài khoản", title.expandedText)

        val vietTitle = PersonalShortcutExpander.lookup("Đc", viVn)
        assertNotNull(vietTitle)
        assertEquals("Đc", vietTitle.originalTyped)
        assertEquals("Địa chỉ nhà", vietTitle.expandedText)
    }

    @Test
    fun preservesIntentionalInternalUppercaseAndBankFormat() {
        PersonalShortcutExpander.setEntriesForTesting(
            listOf(
                ShortcutEntry(shortcut = "mb", expansion = "MB Bank 12345", locale = null),
                ShortcutEntry(shortcut = "stk", expansion = "số tài khoản MB Bank 12345", locale = "vi"),
                ShortcutEntry(shortcut = "ip", expansion = "iPhone 16 Pro", locale = null),
                ShortcutEntry(shortcut = "ch", expansion = "chào buổi sáng", locale = "vi"),
            )
        )

        assertEquals("MB Bank 12345", PersonalShortcutExpander.lookup("mb", viVn)?.expandedText)
        assertEquals("MB Bank 12345", PersonalShortcutExpander.lookup("Mb", viVn)?.expandedText)
        assertEquals("MB Bank 12345", PersonalShortcutExpander.lookup("MB", viVn)?.expandedText)

        // Title-case capitalizes first letter only; never lowercases "MB Bank".
        assertEquals("Số tài khoản MB Bank 12345", PersonalShortcutExpander.lookup("Stk", viVn)?.expandedText)
        assertEquals("số tài khoản MB Bank 12345", PersonalShortcutExpander.lookup("stk", viVn)?.expandedText)

        // Preserves camelCase brand names like "iPhone 16 Pro".
        assertEquals("iPhone 16 Pro", PersonalShortcutExpander.lookup("Ip", viVn)?.expandedText)

        // ALL-CAPS typed uppercases all-lowercase expansion cleanly.
        assertEquals("CHÀO BUỔI SÁNG", PersonalShortcutExpander.lookup("CH", viVn)?.expandedText)
    }

    @Test
    fun localePrecedenceAndAllLanguagesFallback() {
        PersonalShortcutExpander.setEntriesForTesting(
            listOf(
                ShortcutEntry(shortcut = "addr", expansion = "All-lang address", locale = null, frequency = 250),
                ShortcutEntry(shortcut = "addr", expansion = "Địa chỉ VI", locale = "vi", frequency = 200),
                ShortcutEntry(shortcut = "addr", expansion = "Địa chỉ VI_VN", locale = "vi_VN", frequency = 150),
                ShortcutEntry(shortcut = "empty", expansion = "Empty locale all-lang", locale = "", frequency = 250),
                ShortcutEntry(shortcut = "bonjour", expansion = "Bonjour tout le monde", locale = "fr_FR", frequency = 250),
            )
        )

        assertEquals("Địa chỉ VI_VN", PersonalShortcutExpander.lookup("addr", viVn)?.expandedText)
        assertEquals("Địa chỉ VI", PersonalShortcutExpander.lookup("addr", vi)?.expandedText)
        assertEquals("All-lang address", PersonalShortcutExpander.lookup("addr", enUs)?.expandedText)
        assertEquals("Empty locale all-lang", PersonalShortcutExpander.lookup("empty", viVn)?.expandedText)
        assertNull(PersonalShortcutExpander.lookup("bonjour", viVn))
    }

    @Test
    fun supportsLongExpansionsBeyondBinaryDictLimit() {
        val longExpansion = "Nguyễn Văn A - 0123456789012345 - Ngân hàng TMCP Quân Đội MB Bank Chi nhánh Hà Nội"
        assertTrue(longExpansion.length > 48)
        PersonalShortcutExpander.setEntriesForTesting(
            listOf(ShortcutEntry(shortcut = "stkfull", expansion = longExpansion, locale = null))
        )

        assertEquals(longExpansion, PersonalShortcutExpander.lookup("stkfull", viVn)?.expandedText)
    }

    @Test
    fun triggerSeparatorFilterIncludesSpaceAndPunctuationButExcludesEquals() {
        assertTrue(PersonalShortcutExpander.isExpandTriggerSeparator(Constants.CODE_SPACE))
        assertTrue(PersonalShortcutExpander.isExpandTriggerSeparator('.'.code))
        assertTrue(PersonalShortcutExpander.isExpandTriggerSeparator(','.code))
        assertTrue(PersonalShortcutExpander.isExpandTriggerSeparator('?'.code))
        assertTrue(PersonalShortcutExpander.isExpandTriggerSeparator('!'.code))
        assertTrue(PersonalShortcutExpander.isExpandTriggerSeparator(':'.code))
        assertTrue(PersonalShortcutExpander.isExpandTriggerSeparator(';'.code))

        assertFalse(PersonalShortcutExpander.isExpandTriggerSeparator('='.code))
        assertFalse(PersonalShortcutExpander.isExpandTriggerSeparator(Constants.CODE_ENTER))
        assertFalse(PersonalShortcutExpander.isExpandTriggerSeparator('+'.code))
        assertFalse(PersonalShortcutExpander.isExpandTriggerSeparator('-'.code))
        assertFalse(PersonalShortcutExpander.isExpandTriggerSeparator('/'.code))
    }
}
