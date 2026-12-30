// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.viettelex

import android.content.Context
import android.content.SharedPreferences
import helium314.keyboard.latin.utils.prefs
import java.util.Locale

/**
 * Vietnamese Telex preferences, kept outside HeliBoard's Settings/SettingsValues/Defaults so the
 * upstream files stay untouched. [current] is null until [install] runs (e.g. in JVM unit tests);
 * callers treat null exactly like the former "no SettingsValues" case.
 */
object VietTelexSettings {
    private val VI_LOCALE = Locale("vi", "VN")

    const val PREF_FREE_MARKING = "vn_free_marking"
    const val PREF_SIMPLE_TELEX = "vn_simple_telex"
    const val PREF_CONTEXTUAL_ENGLISH = "vn_contextual_english"
    const val PREF_AUTO_FIX_ADJACENT = "vn_auto_fix_adjacent"
    const val PREF_AUTO_RESTORE = "vn_auto_restore"
    const val PREF_LIVE_SPELL_CHECK = "vn_live_spell_check"
    const val PREF_RE_EDIT_WORDS = "vn_re_edit_words"
    const val PREF_VIET_TELEX_SLIP_FIX = "vn_telex_slip_fix"
    const val PREF_VIET_SLIP_UNDO_COUNTS = "vn_slip_undo_counts"
    const val PREF_VIET_SLIP_IGNORED_WORDS = "vn_slip_ignored_words"
    const val PREF_VIET_PERSONAL_TYPO_PAIRS = "vn_personal_typo_pairs"
    const val PREF_VIET_PERSONAL_TYPO_COUNTS = "vn_personal_typo_counts"

    /** Number of 1-backspace undos before a word is automatically added to the personal whitelist. */
    const val SLIP_LEARN_UNDO_THRESHOLD = 2

    /** Number of delete-and-retype observations before a personal typo pair is activated. */
    const val PERSONAL_TYPO_LEARN_THRESHOLD = 2

    /** Maximum number of learned personal typo pairs (and pending observation entries) kept via LRU. */
    const val PERSONAL_TYPO_MAX_ENTRIES = 300

    /** Display order in the settings UI. */
    val ALL_KEYS = listOf(
        PREF_FREE_MARKING, PREF_SIMPLE_TELEX, PREF_CONTEXTUAL_ENGLISH, PREF_AUTO_FIX_ADJACENT,
        PREF_VIET_TELEX_SLIP_FIX, PREF_VIET_SLIP_IGNORED_WORDS, PREF_AUTO_RESTORE,
        PREF_LIVE_SPELL_CHECK, PREF_RE_EDIT_WORDS,
    )

    private val BOOLEAN_KEYS = setOf(
        PREF_FREE_MARKING, PREF_SIMPLE_TELEX, PREF_CONTEXTUAL_ENGLISH, PREF_AUTO_FIX_ADJACENT,
        PREF_VIET_TELEX_SLIP_FIX, PREF_AUTO_RESTORE, PREF_LIVE_SPELL_CHECK, PREF_RE_EDIT_WORDS,
    )

    /** All options default to on. */
    const val DEFAULT = true

    class Values(
        val freeMarking: Boolean = DEFAULT,
        val simpleTelex: Boolean = DEFAULT,
        val contextualEnglish: Boolean = DEFAULT,
        val autoFixAdjacent: Boolean = DEFAULT,
        val telexSlipFix: Boolean = DEFAULT,
        val autoRestore: Boolean = DEFAULT,
        val liveSpellCheck: Boolean = DEFAULT,
        val reEditWords: Boolean = DEFAULT,
    ) {
        constructor(prefs: SharedPreferences) : this(
            freeMarking = prefs.getBoolean(PREF_FREE_MARKING, DEFAULT),
            simpleTelex = prefs.getBoolean(PREF_SIMPLE_TELEX, DEFAULT),
            contextualEnglish = prefs.getBoolean(PREF_CONTEXTUAL_ENGLISH, DEFAULT),
            autoFixAdjacent = prefs.getBoolean(PREF_AUTO_FIX_ADJACENT, DEFAULT),
            telexSlipFix = prefs.getBoolean(PREF_VIET_TELEX_SLIP_FIX, DEFAULT),
            autoRestore = prefs.getBoolean(PREF_AUTO_RESTORE, DEFAULT),
            liveSpellCheck = prefs.getBoolean(PREF_LIVE_SPELL_CHECK, DEFAULT),
            reEditWords = prefs.getBoolean(PREF_RE_EDIT_WORDS, DEFAULT),
        )
    }

    @Volatile
    @JvmStatic
    var current: Values? = null
        internal set // tests reset it

    @Volatile
    @JvmStatic
    var ignoredWords: Set<String> = emptySet()
        internal set

    @Volatile
    @JvmStatic
    var personalTypoPairs: Map<String, String> = emptyMap()
        internal set

    // SharedPreferences keeps listeners in a weak map, so hold a strong reference here.
    private var listener: SharedPreferences.OnSharedPreferenceChangeListener? = null

    @JvmStatic
    fun install(context: Context) {
        val prefs = context.prefs()
        current = Values(prefs)
        ignoredWords = readIgnoredWords(prefs)
        personalTypoPairs = readPersonalTypoPairs(prefs)
        if (listener == null) {
            val l = SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
                if (key == null || key in BOOLEAN_KEYS) current = Values(sp)
                if (key == null || key == PREF_VIET_SLIP_IGNORED_WORDS) ignoredWords = readIgnoredWords(sp)
                if (key == null || key == PREF_VIET_PERSONAL_TYPO_PAIRS) {
                    personalTypoPairs = readPersonalTypoPairs(sp)
                }
            }
            listener = l
            prefs.registerOnSharedPreferenceChangeListener(l)
        }
    }

    @JvmStatic
    fun isWordIgnored(word: String): Boolean {
        val norm = normalizeWord(word)
        return norm.isNotEmpty() && norm in ignoredWords
    }

    @JvmStatic
    fun readIgnoredWords(prefs: SharedPreferences): Set<String> {
        val raw = prefs.getStringSet(PREF_VIET_SLIP_IGNORED_WORDS, null) ?: return emptySet()
        return raw.asSequence()
            .map { normalizeWord(it) }
            .filter { it.isNotEmpty() }
            .toCollection(LinkedHashSet())
    }

    @JvmStatic
    fun getIgnoredWordsSorted(prefs: SharedPreferences): List<String> =
        readIgnoredWords(prefs).sorted()

    /**
     * Records a 1-backspace undo for [originalWord].
     * Once the undo count reaches [SLIP_LEARN_UNDO_THRESHOLD] (2), adds the normalized word to
     * [PREF_VIET_SLIP_IGNORED_WORDS] and returns `true` (newly learned).
     */
    @JvmStatic
    fun recordSlipUndo(prefs: SharedPreferences, originalWord: String): Boolean {
        val norm = normalizeWord(originalWord)
        if (norm.isEmpty()) return false

        val existingIgnored = readIgnoredWords(prefs)
        if (norm in existingIgnored) {
            ignoredWords = existingIgnored
            return false
        }

        val counts = parseUndoCounts(prefs.getString(PREF_VIET_SLIP_UNDO_COUNTS, null))
        val newCount = (counts[norm] ?: 0) + 1
        counts[norm] = newCount

        val newlyLearned = newCount >= SLIP_LEARN_UNDO_THRESHOLD
        val editor = prefs.edit()
        if (newlyLearned) {
            counts.remove(norm)
            val updatedIgnored = LinkedHashSet(existingIgnored)
            updatedIgnored.add(norm)
            editor.putStringSet(PREF_VIET_SLIP_IGNORED_WORDS, updatedIgnored)
            ignoredWords = updatedIgnored

            // If this word was also learned as a personal typo pair, remove it and any pending observations.
            val existingPairs = readPersonalTypoPairs(prefs)
            if (existingPairs.containsKey(norm)) {
                val updatedPairs = LinkedHashMap(existingPairs)
                updatedPairs.remove(norm)
                editor.putString(PREF_VIET_PERSONAL_TYPO_PAIRS, encodePersonalTypoPairs(updatedPairs))
                personalTypoPairs = updatedPairs
            }
            val pendingObs = parsePersonalTypoCounts(prefs.getString(PREF_VIET_PERSONAL_TYPO_COUNTS, null))
            val removedObs = pendingObs.keys.removeAll { it.startsWith("$norm>") }
            if (removedObs) {
                editor.putString(PREF_VIET_PERSONAL_TYPO_COUNTS, encodePersonalTypoCounts(pendingObs))
            }
        }
        editor.putString(PREF_VIET_SLIP_UNDO_COUNTS, encodeUndoCounts(counts))
        editor.apply()
        return newlyLearned
    }

    @JvmStatic
    fun readPersonalTypoPairs(prefs: SharedPreferences): LinkedHashMap<String, String> =
        parsePersonalTypoPairs(prefs.getString(PREF_VIET_PERSONAL_TYPO_PAIRS, null))

    /**
     * Records a natural delete-and-retype observation (`rawWrong` -> `correctedWord`).
     * Once the same pair is observed [PERSONAL_TYPO_LEARN_THRESHOLD] (2) times, activates it in
     * [PREF_VIET_PERSONAL_TYPO_PAIRS] (LRU-capped at [PERSONAL_TYPO_MAX_ENTRIES] = 300) and
     * returns `true` (newly activated).
     */
    @JvmStatic
    fun recordPersonalTypoObservation(
        prefs: SharedPreferences,
        rawWrong: String,
        correctedWord: String,
    ): Boolean {
        val normWrong = normalizeWord(rawWrong)
        val normCorr = normalizeWord(correctedWord)
        if (normWrong.isEmpty() || normCorr.isEmpty() || normWrong == normCorr) return false

        // Ignore List always takes precedence: never learn or re-learn an ignored word.
        val existingIgnored = readIgnoredWords(prefs)
        if (normWrong in existingIgnored) {
            ignoredWords = existingIgnored
            return false
        }

        val pairs = readPersonalTypoPairs(prefs)
        if (pairs[normWrong] == normCorr) {
            // Refresh LRU order (move to most-recently-used tail)
            pairs.remove(normWrong)
            pairs[normWrong] = normCorr
            prefs.edit()
                .putString(PREF_VIET_PERSONAL_TYPO_PAIRS, encodePersonalTypoPairs(pairs))
                .apply()
            personalTypoPairs = pairs
            return false
        }

        val obsKey = "$normWrong>$normCorr"
        val obsCounts = parsePersonalTypoCounts(prefs.getString(PREF_VIET_PERSONAL_TYPO_COUNTS, null))
        val newCount = (obsCounts.remove(obsKey) ?: 0) + 1
        val editor = prefs.edit()
        val newlyActivated = newCount >= PERSONAL_TYPO_LEARN_THRESHOLD
        if (newlyActivated) {
            obsCounts.keys.removeAll { it.startsWith("$normWrong>") }
            pairs.remove(normWrong)
            pairs[normWrong] = normCorr
            trimLruMap(pairs, PERSONAL_TYPO_MAX_ENTRIES)
            editor.putString(PREF_VIET_PERSONAL_TYPO_PAIRS, encodePersonalTypoPairs(pairs))
            personalTypoPairs = pairs
        } else {
            obsCounts[obsKey] = newCount
            trimLruMap(obsCounts, PERSONAL_TYPO_MAX_ENTRIES)
        }
        editor.putString(PREF_VIET_PERSONAL_TYPO_COUNTS, encodePersonalTypoCounts(obsCounts))
        editor.apply()
        return newlyActivated
    }

    @JvmStatic
    fun removePersonalTypoPair(prefs: SharedPreferences, rawWrong: String) {
        val norm = normalizeWord(rawWrong)
        if (norm.isEmpty()) return
        val pairs = readPersonalTypoPairs(prefs)
        pairs.remove(norm)
        val obsCounts = parsePersonalTypoCounts(prefs.getString(PREF_VIET_PERSONAL_TYPO_COUNTS, null))
        obsCounts.keys.removeAll { it.startsWith("$norm>") }
        prefs.edit()
            .putString(PREF_VIET_PERSONAL_TYPO_PAIRS, encodePersonalTypoPairs(pairs))
            .putString(PREF_VIET_PERSONAL_TYPO_COUNTS, encodePersonalTypoCounts(obsCounts))
            .apply()
        personalTypoPairs = pairs
    }

    @JvmStatic
    fun clearPersonalTypoPairs(prefs: SharedPreferences) {
        prefs.edit()
            .remove(PREF_VIET_PERSONAL_TYPO_PAIRS)
            .remove(PREF_VIET_PERSONAL_TYPO_COUNTS)
            .apply()
        personalTypoPairs = emptyMap()
    }

    @JvmStatic
    fun removeIgnoredWord(prefs: SharedPreferences, word: String) {
        val norm = normalizeWord(word)
        if (norm.isEmpty()) return
        val updatedIgnored = LinkedHashSet(readIgnoredWords(prefs))
        updatedIgnored.remove(norm)
        val counts = parseUndoCounts(prefs.getString(PREF_VIET_SLIP_UNDO_COUNTS, null))
        counts.remove(norm)
        prefs.edit()
            .putStringSet(PREF_VIET_SLIP_IGNORED_WORDS, updatedIgnored)
            .putString(PREF_VIET_SLIP_UNDO_COUNTS, encodeUndoCounts(counts))
            .apply()
        ignoredWords = updatedIgnored
    }

    @JvmStatic
    fun clearIgnoredWords(prefs: SharedPreferences) {
        prefs.edit()
            .remove(PREF_VIET_SLIP_IGNORED_WORDS)
            .remove(PREF_VIET_SLIP_UNDO_COUNTS)
            .apply()
        ignoredWords = emptySet()
    }

    internal fun parseUndoCounts(raw: String?): MutableMap<String, Int> {
        val out = LinkedHashMap<String, Int>()
        if (raw.isNullOrBlank()) return out
        for (line in raw.split('\n')) {
            val eq = line.lastIndexOf('=')
            if (eq <= 0 || eq >= line.length - 1) continue
            val word = normalizeWord(line.substring(0, eq))
            val count = line.substring(eq + 1).toIntOrNull() ?: continue
            if (word.isNotEmpty() && count > 0) out[word] = count
        }
        return out
    }

    internal fun encodeUndoCounts(counts: Map<String, Int>): String =
        counts.entries
            .filter { it.key.isNotEmpty() && it.value > 0 }
            .joinToString("\n") { "${it.key}=${it.value}" }

    internal fun parsePersonalTypoPairs(raw: String?): LinkedHashMap<String, String> {
        val out = LinkedHashMap<String, String>()
        if (raw.isNullOrBlank()) return out
        for (line in raw.split('\n')) {
            val eq = line.indexOf('=')
            if (eq <= 0 || eq >= line.length - 1) continue
            val wrong = normalizeWord(line.substring(0, eq))
            val corr = normalizeWord(line.substring(eq + 1))
            if (wrong.isNotEmpty() && corr.isNotEmpty() && wrong != corr) {
                out.remove(wrong)
                out[wrong] = corr
            }
        }
        trimLruMap(out, PERSONAL_TYPO_MAX_ENTRIES)
        return out
    }

    internal fun encodePersonalTypoPairs(pairs: Map<String, String>): String =
        pairs.entries
            .filter { it.key.isNotEmpty() && it.value.isNotEmpty() && it.key != it.value }
            .joinToString("\n") { "${it.key}=${it.value}" }

    internal fun parsePersonalTypoCounts(raw: String?): LinkedHashMap<String, Int> {
        val out = LinkedHashMap<String, Int>()
        if (raw.isNullOrBlank()) return out
        for (line in raw.split('\n')) {
            val eq = line.lastIndexOf('=')
            if (eq <= 0 || eq >= line.length - 1) continue
            val key = line.substring(0, eq).trim().lowercase(VI_LOCALE)
            val count = line.substring(eq + 1).toIntOrNull() ?: continue
            if (key.contains('>') && count > 0) {
                out.remove(key)
                out[key] = count
            }
        }
        trimLruMap(out, PERSONAL_TYPO_MAX_ENTRIES)
        return out
    }

    internal fun encodePersonalTypoCounts(counts: Map<String, Int>): String =
        counts.entries
            .filter { it.key.contains('>') && it.value > 0 }
            .joinToString("\n") { "${it.key}=${it.value}" }

    private fun <K, V> trimLruMap(map: LinkedHashMap<K, V>, maxEntries: Int) {
        if (map.size <= maxEntries) return
        val it = map.entries.iterator()
        while (map.size > maxEntries && it.hasNext()) {
            it.next()
            it.remove()
        }
    }

    private fun normalizeWord(word: String): String =
        word.trim().lowercase(VI_LOCALE)
}
