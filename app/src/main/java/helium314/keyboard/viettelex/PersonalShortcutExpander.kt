// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.viettelex

import android.content.Context
import android.database.ContentObserver
import android.database.Cursor
import android.provider.UserDictionary
import helium314.keyboard.latin.WordComposer
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.settings.SettingsValues
import helium314.keyboard.latin.utils.Log
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Lock-free in-memory cache and auto-expansion engine for Android [UserDictionary] personal
 * shortcuts (e.g. `stk` -> `số tài khoản`).
 *
 * Design guarantees:
 * - Zero synchronous ContentProvider / DB queries on the UI thread while typing.
 * - Background-loaded immutable snapshot updated automatically via [ContentObserver] and explicit
 *   invalidation after edits in Personal Dictionary settings.
 * - Includes both locale-matching shortcuts (e.g. `vi`, `vi_VN`) and "All languages" shortcuts
 *   (`locale == null` or `""`), with more specific locales taking precedence.
 * - Supports expansions longer than the native binary dictionary's 48-char limit.
 */
object PersonalShortcutExpander {
    private const val TAG = "PersonalShortcutExpander"
    private val VI_LOCALE = Locale.forLanguageTag("vi-VN")
    private const val REFRESH_INTERVAL_MS = 30_000L
    private const val MAX_SHORTCUT_LEN = 64
    private const val MAX_EXPANSION_LEN = 1000

    private val QUERY_PROJECTION = arrayOf(
        UserDictionary.Words.WORD,
        UserDictionary.Words.SHORTCUT,
        UserDictionary.Words.LOCALE,
        UserDictionary.Words.FREQUENCY,
    )
    private const val QUERY_SELECTION =
        "${UserDictionary.Words.SHORTCUT} IS NOT NULL AND ${UserDictionary.Words.SHORTCUT} != ''"

    data class ShortcutEntry(
        val shortcut: String,
        val expansion: String,
        val locale: String? = null,
        val frequency: Int = 250,
    )

    data class ShortcutMatch(
        val originalTyped: String,
        val expandedText: String,
    )

    data class PendingShortcutUndo(
        val originalWord: String,
        val expandedWord: String,
        val separator: String,
        val expectedCursorEnd: Int = -1,
    )

    @Volatile
    private var entriesByKey: Map<String, List<ShortcutEntry>> = emptyMap()

    @Volatile
    private var dirty: Boolean = true

    @Volatile
    private var lastLoadedElapsedMs: Long = 0L

    @Volatile
    private var testingOverride: Boolean = false

    private val reloadPending = AtomicBoolean(false)

    private val reloadExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "KeyVN-ShortcutCache").apply { isDaemon = true }
    }

    private val observerLock = Any()
    private var observedContext: Context? = null
    private var contentObserver: ContentObserver? = null

    /** Registers the [ContentObserver] and triggers an initial background load. */
    @JvmStatic
    fun install(context: Context) {
        if (testingOverride) return
        val appCtx = context.applicationContext ?: context
        synchronized(observerLock) {
            if (contentObserver == null) {
                val observer = object : ContentObserver(null) {
                    override fun onChange(selfChange: Boolean) {
                        markDirtyAndReloadAsync(appCtx)
                    }
                }
                val registered = runCatching {
                    appCtx.contentResolver.registerContentObserver(
                        UserDictionary.Words.CONTENT_URI,
                        true,
                        observer,
                    )
                }.isSuccess
                if (registered) {
                    observedContext = appCtx
                    contentObserver = observer
                }
            }
        }
        reloadAsync(appCtx)
    }

    /** Unregisters the [ContentObserver] when the IME service is destroyed. */
    @JvmStatic
    fun uninstall() {
        synchronized(observerLock) {
            val ctx = observedContext
            val obs = contentObserver
            observedContext = null
            contentObserver = null
            if (ctx != null && obs != null) {
                runCatching { ctx.contentResolver.unregisterContentObserver(obs) }
            }
        }
    }

    /** Marks cache dirty and schedules an asynchronous reload (called after dictionary edits). */
    @JvmStatic
    fun markDirtyAndReloadAsync(context: Context) {
        if (testingOverride) return
        dirty = true
        reloadAsync(context)
    }

    /**
     * Lightweight non-blocking refresh hook called when input restarts or returns from Settings.
     * Re-queries on a background thread only if invalidated or stale.
     */
    @JvmStatic
    fun refreshIfNeeded(context: Context) {
        if (testingOverride) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (dirty || lastLoadedElapsedMs == 0L || now - lastLoadedElapsedMs >= REFRESH_INTERVAL_MS) {
            reloadAsync(context)
        }
    }

    /** Schedules an asynchronous snapshot reload from [UserDictionary.Words.CONTENT_URI]. */
    @JvmStatic
    fun reloadAsync(context: Context) {
        if (testingOverride) return
        val appCtx = context.applicationContext ?: context
        if (!reloadPending.compareAndSet(false, true)) return
        runCatching {
            reloadExecutor.execute {
                reloadPending.set(false)
                if (testingOverride) return@execute
                val loaded = queryAllShortcuts(appCtx)
                if (loaded != null && !testingOverride) {
                    entriesByKey = buildIndex(loaded)
                    dirty = false
                    lastLoadedElapsedMs = android.os.SystemClock.elapsedRealtime()
                }
            }
        }.onFailure {
            reloadPending.set(false)
        }
    }

    private fun queryAllShortcuts(context: Context): List<ShortcutEntry>? {
        var cursor: Cursor? = null
        return try {
            cursor = context.contentResolver.query(
                UserDictionary.Words.CONTENT_URI,
                QUERY_PROJECTION,
                QUERY_SELECTION,
                null,
                null,
            ) ?: return emptyList()

            val result = ArrayList<ShortcutEntry>(cursor.count.coerceAtLeast(0))
            val wordIdx = cursor.getColumnIndex(UserDictionary.Words.WORD)
            val shortcutIdx = cursor.getColumnIndex(UserDictionary.Words.SHORTCUT)
            val localeIdx = cursor.getColumnIndex(UserDictionary.Words.LOCALE)
            val freqIdx = cursor.getColumnIndex(UserDictionary.Words.FREQUENCY)
            if (wordIdx < 0 || shortcutIdx < 0) return emptyList()

            while (cursor.moveToNext()) {
                val word = cursor.getString(wordIdx) ?: continue
                val shortcut = cursor.getString(shortcutIdx)?.trim() ?: continue
                if (word.isEmpty() || shortcut.isEmpty()) continue
                if (shortcut.length > MAX_SHORTCUT_LEN || word.length > MAX_EXPANSION_LEN) continue
                val locale = if (localeIdx >= 0) cursor.getString(localeIdx) else null
                val frequency = if (freqIdx >= 0) cursor.getInt(freqIdx) else 250
                result.add(ShortcutEntry(shortcut = shortcut, expansion = word, locale = locale, frequency = frequency))
            }
            result
        } catch (e: Throwable) {
            Log.w(TAG, "Unable to query personal dictionary shortcuts", e)
            null
        } finally {
            runCatching { cursor?.close() }
        }
    }

    internal fun buildIndex(entries: List<ShortcutEntry>): Map<String, List<ShortcutEntry>> {
        if (entries.isEmpty()) return emptyMap()
        val grouped = HashMap<String, MutableList<ShortcutEntry>>(entries.size)
        for (entry in entries) {
            val trimmedShortcut = entry.shortcut.trim()
            if (trimmedShortcut.isEmpty() || entry.expansion.isEmpty()) continue
            if (trimmedShortcut.length > MAX_SHORTCUT_LEN || entry.expansion.length > MAX_EXPANSION_LEN) continue
            if (trimmedShortcut.any { it.isWhitespace() }) continue
            val key = normalizeShortcutKey(trimmedShortcut)
            grouped.getOrPut(key) { ArrayList(2) }.add(
                entry.copy(
                    shortcut = trimmedShortcut,
                    locale = normalizeLocaleString(entry.locale),
                )
            )
        }
        return grouped
    }

    /** Replaces the in-memory cache with deterministic entries for JVM/Robolectric tests. */
    @JvmStatic
    fun setEntriesForTesting(entries: List<ShortcutEntry>) {
        testingOverride = true
        entriesByKey = buildIndex(entries)
        dirty = false
    }

    /** Clears test override and resets the in-memory cache. */
    @JvmStatic
    fun clearForTesting() {
        testingOverride = false
        entriesByKey = emptyMap()
        dirty = true
        lastLoadedElapsedMs = 0L
    }

    /**
     * Separators that trigger personal shortcut auto-expansion: Space and word-ending punctuation
     * (`.`, `,`, `?`, `!`, `:`, `;`). Explicitly excludes `=` (math evaluation), Enter, etc.
     */
    @JvmStatic
    fun isExpandTriggerSeparator(codePoint: Int): Boolean =
        codePoint == Constants.CODE_SPACE ||
            codePoint == '.'.code ||
            codePoint == ','.code ||
            codePoint == '?'.code ||
            codePoint == '!'.code ||
            codePoint == ':'.code ||
            codePoint == ';'.code

    /**
     * Looks up a personal shortcut for [typedWord] under [activeLocale] using the in-memory cache.
     * Returns null if no shortcut matches or if the expansion is identical to [typedWord].
     */
    @JvmStatic
    @JvmOverloads
    fun lookup(
        typedWord: String?,
        activeLocale: Locale = VI_LOCALE,
    ): ShortcutMatch? {
        if (typedWord.isNullOrEmpty()) return null
        val index = entriesByKey
        if (index.isEmpty()) return null
        val candidates = index[normalizeShortcutKey(typedWord)] ?: return null
        val best = selectBestEntry(candidates, activeLocale) ?: return null
        val effectiveLocale = if (activeLocale.language.isNotEmpty()) activeLocale else VI_LOCALE
        val expanded = applySmartCase(typedWord, best.expansion, effectiveLocale)
        if (expanded == typedWord) return null
        return ShortcutMatch(originalTyped = typedWord, expandedText = expanded)
    }

    /**
     * Resolves a personal shortcut auto-expansion for the currently composing [wordComposer]
     * at a separator boundary. Must run BEFORE `VietTelexSlipFixer` and `VietBigramDictionary`.
     */
    @JvmStatic
    fun resolveForWordComposer(
        wordComposer: WordComposer,
        activeLocale: Locale?,
        settingsValues: SettingsValues?,
        codePoint: Int,
        isInlineEmojiSearch: Boolean,
    ): ShortcutMatch? {
        if (!wordComposer.isComposingWord || wordComposer.isBatchMode) return null
        if (isInlineEmojiSearch) return null
        if (!isExpandTriggerSeparator(codePoint)) return null
        if (!isAutoExpandEnabled(settingsValues)) return null
        if (!isEligibleInputField(settingsValues)) return null

        return lookupWordComposerCandidates(wordComposer, activeLocale ?: settingsValues?.mLocale ?: VI_LOCALE)
    }

    /**
     * Resolves a personal shortcut preview for the suggestion strip while typing (works even when
     * auto-expand is disabled, so manual tap on the suggestion bar always remains available).
     */
    @JvmStatic
    fun resolveSuggestionPreview(
        wordComposer: WordComposer,
        activeLocale: Locale?,
        settingsValues: SettingsValues?,
    ): ShortcutMatch? {
        if (!wordComposer.isComposingWord || wordComposer.isBatchMode) return null
        if (!isEligibleInputField(settingsValues)) return null
        return lookupWordComposerCandidates(wordComposer, activeLocale ?: settingsValues?.mLocale ?: VI_LOCALE)
    }

    private fun lookupWordComposerCandidates(
        wordComposer: WordComposer,
        locale: Locale,
    ): ShortcutMatch? {
        if (entriesByKey.isEmpty()) return null
        val typed = wordComposer.typedWord
        if (!typed.isNullOrEmpty()) {
            lookup(typed, locale)?.let { return it }
        }
        val vt = wordComposer.vietTelexCombiner
        if (vt != null) {
            val autoRestored = vt.peekAutoRestoredText()
            if (!autoRestored.isNullOrEmpty() && autoRestored != typed) {
                lookup(autoRestored, locale)?.let { return it }
            }
        }
        return null
    }

    private fun isAutoExpandEnabled(settingsValues: SettingsValues?): Boolean =
        settingsValues?.mAutoExpandPersonalShortcuts ?: true

    private fun isEligibleInputField(settingsValues: SettingsValues?): Boolean {
        if (settingsValues == null) return true
        val attrs = settingsValues.mInputAttributes
        return !attrs.mIsPasswordField && !attrs.isTypeNull()
    }

    internal fun selectBestEntry(
        candidates: List<ShortcutEntry>,
        activeLocale: Locale,
    ): ShortcutEntry? {
        val activeFull = normalizeLocaleString(activeLocale.toString())
        val activeLang = activeLocale.language.lowercase(Locale.ROOT)
        var best: ShortcutEntry? = null
        var bestTier = 0

        for (entry in candidates) {
            val tier = localeMatchTier(entry.locale, activeFull, activeLang)
            if (tier <= 0) continue
            if (best == null || tier > bestTier || (tier == bestTier && entry.frequency > best.frequency)) {
                best = entry
                bestTier = tier
            }
        }
        return best
    }

    private fun localeMatchTier(entryLocale: String?, activeFull: String?, activeLang: String): Int {
        if (entryLocale.isNullOrEmpty()) return 1 // "All languages"
        if (activeFull != null && entryLocale == activeFull) return 3 // exact locale match
        val entryLang = entryLocale.substringBefore('_')
        if (activeLang.isNotEmpty() && entryLang == activeLang) return 2 // same language (e.g. vi <-> vi_VN)
        return 0
    }

    /**
     * Preserves casing smartly:
     * - Lowercase typed (`stk`, `đc`) -> keeps [expansion] verbatim (`số tài khoản`, `MB Bank 12345`).
     * - Title-case typed (`Stk`, `Đc`) -> capitalizes only the first character unless the first
     *   token already has intentional camelCase (e.g. `iPhone 16`); never lowercases the rest.
     * - ALL-CAPS typed (`STK`) -> uppercases [expansion] only when [expansion] has no intentional
     *   uppercase letters; otherwise preserves [expansion] verbatim.
     */
    @JvmStatic
    @JvmOverloads
    fun applySmartCase(
        typed: String,
        expansion: String,
        locale: Locale = VI_LOCALE,
    ): String {
        if (typed.isEmpty() || expansion.isEmpty()) return expansion
        val letters = typed.filter { it.isLetter() }
        if (letters.isEmpty()) return expansion

        val firstLetterUpper = letters[0].isUpperCase()
        if (!firstLetterUpper) return expansion

        val isAllCaps = letters.length >= 2 && letters.all { it.isUpperCase() }
        if (isAllCaps) {
            val hasIntentionalUpper = expansion.any { it.isUpperCase() }
            return if (hasIntentionalUpper) expansion else expansion.uppercase(locale)
        }

        val firstCodePoint = expansion.codePointAt(0)
        if (!Character.isLowerCase(firstCodePoint)) return expansion

        // Preserve leading camelCase brand names like "iPhone 16" where the first token has
        // an internal uppercase letter while starting lowercase.
        val firstCharLen = Character.charCount(firstCodePoint)
        var i = firstCharLen
        while (i < expansion.length) {
            val cp = expansion.codePointAt(i)
            if (Character.isWhitespace(cp)) break
            if (Character.isUpperCase(cp)) return expansion
            i += Character.charCount(cp)
        }

        val firstUpper = expansion.substring(0, firstCharLen).uppercase(locale)
        return firstUpper + expansion.substring(firstCharLen)
    }

    private fun normalizeShortcutKey(shortcut: String): String =
        shortcut.trim().lowercase(Locale.ROOT)

    private fun normalizeLocaleString(raw: String?): String? {
        val cleaned = raw?.trim()?.replace('-', '_')
        if (cleaned.isNullOrEmpty()) return null
        return cleaned.lowercase(Locale.ROOT)
    }
}
