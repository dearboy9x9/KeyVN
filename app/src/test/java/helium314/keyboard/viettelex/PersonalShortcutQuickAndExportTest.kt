// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.viettelex

import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.UserDictionary
import helium314.keyboard.viettelex.PersonalShortcutExpander.ExportedShortcut
import helium314.keyboard.viettelex.PersonalShortcutExpander.ShortcutEntry
import helium314.keyboard.viettelex.PersonalShortcutExpander.ShortcutValidationError
import helium314.keyboard.viettelex.PersonalShortcutExpander.UpsertResult
import helium314.keyboard.viettelex.PersonalShortcutExpander.ValidationResult
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.util.Locale
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class PersonalShortcutQuickAndExportTest {
    private lateinit var appContext: Context
    private lateinit var provider: InMemoryUserDictionaryProvider
    private val viVn = Locale.forLanguageTag("vi-VN")
    private val enUs = Locale.US

    @Before
    fun setUp() {
        appContext = RuntimeEnvironment.getApplication()
        PersonalShortcutExpander.clearForTesting()
        provider = Robolectric.buildContentProvider(InMemoryUserDictionaryProvider::class.java)
            .create(UserDictionary.AUTHORITY)
            .get()
        provider.clear()
    }

    @After
    fun tearDown() {
        PersonalShortcutExpander.clearForTesting()
        provider.clear()
    }

    @Test
    fun prefillResolvesShortSelectionMultiWordSelectionComposingAndEmpty() {
        val shortSel = PersonalShortcutExpander.resolveQuickShortcutPrefill("  stk  ", "ignored")
        assertEquals("stk", shortSel.shortcut)
        assertEquals("", shortSel.expansion)
        assertTrue(shortSel.focusExpansion)

        val phraseSel = PersonalShortcutExpander.resolveQuickShortcutPrefill("Số tài khoản MB Bank 12345", "ignored")
        assertEquals("", phraseSel.shortcut)
        assertEquals("Số tài khoản MB Bank 12345", phraseSel.expansion)
        assertFalse(phraseSel.focusExpansion)

        val composing = PersonalShortcutExpander.resolveQuickShortcutPrefill(null, "đc")
        assertEquals("đc", composing.shortcut)
        assertEquals("", composing.expansion)
        assertTrue(composing.focusExpansion)

        val empty = PersonalShortcutExpander.resolveQuickShortcutPrefill("   ", "")
        assertEquals("", empty.shortcut)
        assertEquals("", empty.expansion)
        assertFalse(empty.focusExpansion)
    }

    @Test
    fun validateShortcutInputRejectsEmptyWhitespaceOversizedAndIdentical() {
        val emptySc = PersonalShortcutExpander.validateShortcutInput("   ", "số tài khoản")
        assertEquals(ShortcutValidationError.EMPTY_SHORTCUT, assertIs<ValidationResult.Invalid>(emptySc).error)

        val spaceSc = PersonalShortcutExpander.validateShortcutInput("so tk", "số tài khoản")
        assertEquals(ShortcutValidationError.SHORTCUT_HAS_WHITESPACE, assertIs<ValidationResult.Invalid>(spaceSc).error)

        val longSc = PersonalShortcutExpander.validateShortcutInput("a".repeat(65), "số tài khoản")
        assertEquals(ShortcutValidationError.SHORTCUT_TOO_LONG, assertIs<ValidationResult.Invalid>(longSc).error)

        val emptyExp = PersonalShortcutExpander.validateShortcutInput("stk", "   ")
        assertEquals(ShortcutValidationError.EMPTY_EXPANSION, assertIs<ValidationResult.Invalid>(emptyExp).error)

        val longExp = PersonalShortcutExpander.validateShortcutInput("stk", "x".repeat(1001))
        assertEquals(ShortcutValidationError.EXPANSION_TOO_LONG, assertIs<ValidationResult.Invalid>(longExp).error)

        val same = PersonalShortcutExpander.validateShortcutInput("stk", "stk")
        assertEquals(ShortcutValidationError.SAME_AS_SHORTCUT, assertIs<ValidationResult.Invalid>(same).error)

        val ok = PersonalShortcutExpander.validateShortcutInput("  stk  ", "  số tài khoản MB Bank  ")
        val valid = assertIs<ValidationResult.Valid>(ok)
        assertEquals("stk", valid.shortcut)
        assertEquals("số tài khoản MB Bank", valid.expansion)
    }

    @Test
    fun upsertShortcutInsertsOverwritesUpdatesCacheImmediatelyAndTracksRecents() {
        val insertRes = PersonalShortcutExpander.upsertShortcut(appContext, "  stk ", "số tài khoản cũ")
        val inserted = assertIs<UpsertResult.Saved>(insertRes)
        assertFalse(inserted.wasUpdate)
        assertEquals("số tài khoản cũ", PersonalShortcutExpander.lookup("stk", viVn)?.expandedText)
        assertEquals("số tài khoản cũ", PersonalShortcutExpander.lookup("stk", enUs)?.expandedText)

        // Update existing shortcut with different casing should overwrite instead of duplicating
        val updateRes = PersonalShortcutExpander.upsertShortcut(appContext, "STK", "MB Bank 0123456789")
        val updated = assertIs<UpsertResult.Saved>(updateRes)
        assertTrue(updated.wasUpdate)
        assertEquals("MB Bank 0123456789", PersonalShortcutExpander.lookup("stk", viVn)?.expandedText)
        assertEquals(1, provider.rowCount(), "Overwriting must replace prior UserDictionary row without duplicates")

        // Add a second shortcut and verify recents order (most recent first)
        assertIs<UpsertResult.Saved>(
            PersonalShortcutExpander.upsertShortcut(appContext, "đc", "123 Lê Lợi, Quận 1")
        )
        val recents = PersonalShortcutExpander.getRecentShortcuts(appContext, limit = 5)
        assertEquals(2, recents.size)
        assertEquals("đc", recents[0].shortcut)
        assertEquals("STK", recents[1].shortcut)

        val existing = PersonalShortcutExpander.findExisting("ĐC")
        assertNotNull(existing)
        assertEquals("123 Lê Lợi, Quận 1", existing.expansion)
    }

    @Test
    fun serializeShortcutsToJsonPreservesUtf8VietnameseFiltersInvalidAndDeduplicates() {
        val raw = listOf(
            ShortcutEntry(shortcut = "  stk ", expansion = "số tài khoản cũ", locale = "vi", frequency = 100),
            ShortcutEntry(shortcut = "stk", expansion = "số tài khoản MB Bank", locale = "vi", frequency = 250),
            ShortcutEntry(shortcut = "đc", expansion = "Địa chỉ giao hàng: 45 Nguyễn Huệ", locale = null, frequency = 250),
            ShortcutEntry(shortcut = "   ", expansion = "invalid empty shortcut", locale = null, frequency = 250),
            ShortcutEntry(shortcut = "bad key", expansion = "whitespace shortcut", locale = null, frequency = 250),
            ShortcutEntry(shortcut = "emptyexp", expansion = "   ", locale = null, frequency = 250),
        )

        val jsonText = PersonalShortcutExpander.serializeShortcutsToJson(raw)
        // Must retain raw UTF-8 Vietnamese characters (not ASCII escaped)
        assertTrue(jsonText.contains("số tài khoản MB Bank"))
        assertTrue(jsonText.contains("Địa chỉ giao hàng: 45 Nguyễn Huệ"))
        assertTrue(jsonText.contains("\"shortcut\""))
        assertTrue(jsonText.contains("\"expansion\""))
        assertTrue(jsonText.contains("\"locale\""))
        assertTrue(jsonText.contains("\"frequency\""))

        val parsed = Json.decodeFromString<List<ExportedShortcut>>(jsonText)
        assertEquals(2, parsed.size)
        assertEquals("stk", parsed[0].shortcut)
        assertEquals("số tài khoản MB Bank", parsed[0].expansion)
        assertEquals("vi", parsed[0].locale)
        assertEquals(250, parsed[0].frequency)

        assertEquals("đc", parsed[1].shortcut)
        assertEquals("Địa chỉ giao hàng: 45 Nguyễn Huệ", parsed[1].expansion)
        assertEquals(null, parsed[1].locale)
        assertEquals(250, parsed[1].frequency)

        val defaultName = PersonalShortcutExpander.defaultExportFileName(1_767_110_400_000L)
        assertTrue(defaultName.matches(Regex("^keyvn_shortcuts_\\d{8}\\.json$")))
    }

    class InMemoryUserDictionaryProvider : ContentProvider() {
        private data class Row(
            val id: Long,
            val word: String,
            val shortcut: String?,
            val locale: String?,
            val frequency: Int,
        )

        private val rows = mutableListOf<Row>()
        private var nextId = 1L

        fun clear() {
            rows.clear()
            nextId = 1L
        }

        fun rowCount(): Int = rows.size

        override fun onCreate(): Boolean = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor {
            val cols = projection ?: arrayOf(
                UserDictionary.Words._ID,
                UserDictionary.Words.WORD,
                UserDictionary.Words.SHORTCUT,
                UserDictionary.Words.LOCALE,
                UserDictionary.Words.FREQUENCY,
            )
            val cursor = MatrixCursor(cols)
            for (row in rows) {
                val values: Array<Any?> = Array(cols.size) { index ->
                    when (cols[index]) {
                        UserDictionary.Words._ID -> row.id
                        UserDictionary.Words.WORD -> row.word
                        UserDictionary.Words.SHORTCUT -> row.shortcut
                        UserDictionary.Words.LOCALE -> row.locale
                        UserDictionary.Words.FREQUENCY -> row.frequency
                        else -> null
                    }
                }
                cursor.addRow(values)
            }
            return cursor
        }

        override fun insert(uri: Uri, values: ContentValues?): Uri {
            val id = nextId++
            rows.add(
                Row(
                    id = id,
                    word = values?.getAsString(UserDictionary.Words.WORD).orEmpty(),
                    shortcut = values?.getAsString(UserDictionary.Words.SHORTCUT),
                    locale = values?.getAsString(UserDictionary.Words.LOCALE),
                    frequency = values?.getAsInteger(UserDictionary.Words.FREQUENCY) ?: 250,
                )
            )
            return ContentUris.withAppendedId(UserDictionary.Words.CONTENT_URI, id)
        }

        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
            if (selection == "${UserDictionary.Words._ID}=?" && !selectionArgs.isNullOrEmpty()) {
                val targetId = selectionArgs[0].toLongOrNull() ?: return 0
                val before = rows.size
                rows.removeAll { it.id == targetId }
                return before - rows.size
            }
            return 0
        }

        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

        override fun getType(uri: Uri): String = "vnd.android.cursor.dir/vnd.google.userword"
    }
}
