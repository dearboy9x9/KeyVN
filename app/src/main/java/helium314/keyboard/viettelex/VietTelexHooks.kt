// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.viettelex

import android.content.Context
import com.viettelex.keyboard.AdjacentKeyFixer
import com.viettelex.keyboard.KeyboardData
import com.viettelex.keyboard.ReEdit
import com.viettelex.keyboard.VNSuggest
import helium314.keyboard.event.Event
import helium314.keyboard.keyboard.Key
import helium314.keyboard.keyboard.Keyboard
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.NgramContext
import helium314.keyboard.latin.RichInputConnection
import helium314.keyboard.latin.WordComposer
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.define.DecoderSpecificConstants
import helium314.keyboard.latin.dictionary.Dictionary
import helium314.keyboard.latin.inputlogic.SpaceState
import helium314.keyboard.latin.settings.SettingsValues
import helium314.keyboard.latin.suggestions.SuggestedWordInfo
import helium314.keyboard.latin.utils.prefs
import java.lang.ref.WeakReference
import java.util.Locale

/**
 * Every place where HeliBoard code calls into Vietnamese Telex goes through this object, so the
 * upstream files only carry one-line hook calls. Keep the logic here, not in the upstream files.
 */
object VietTelexHooks {
    const val COMBINING_SPEC = "viet_telex"
    private val VI_LOCALE = Locale("vi", "VN")

    private fun isWordEndingPunctuation(codePoint: Int): Boolean =
        codePoint == '.'.code
            || codePoint == ','.code
            || codePoint == '?'.code
            || codePoint == '!'.code
            || codePoint == ':'.code
            || codePoint == ';'.code

    private fun isSlipUndoSeparator(codePoint: Int): Boolean =
        codePoint == Constants.CODE_SPACE || isWordEndingPunctuation(codePoint)

    private fun isPersonalLearnBoundarySeparator(codePoint: Int): Boolean =
        isSlipUndoSeparator(codePoint) || codePoint == Constants.CODE_ENTER

    private fun isUndoImmune(vt: VietTelexCombiner, word: String?): Boolean {
        val immune = vt.undoImmuneWord ?: return false
        if (word.isNullOrEmpty()) return false
        return word.lowercase(VI_LOCALE) == immune
    }

    private fun isReadyToRecordPersonalLearn(state: VietTelexCombiner.PersonalLearnState): Boolean =
        state.stage == VietTelexCombiner.PersonalLearnStage.DELETED_AWAITING_REPLACEMENT
            || (state.stage == VietTelexCombiner.PersonalLearnStage.DELETING_RAW_WRONG && state.deletedIntoWrongWord)

    /** Marks the just-undone word as immune from re-auto-fix and reverse personal learning. */
    @JvmStatic
    fun markUndoImmunity(wordComposer: WordComposer, originalWord: String?) {
        val vt = wordComposer.vietTelexCombiner ?: return
        vt.pendingSlipUndo = null
        vt.lastSlipFix = null
        vt.lastRetroBigramFix = null
        vt.lastCommittedWord = null
        vt.lastCommittedRaw = null
        vt.personalLearnState = null
        vt.undoImmuneWord = originalWord?.trim()?.lowercase(VI_LOCALE)?.ifEmpty { null }
    }

    // ---- LatinIME ----

    /** Called from LatinIME.onCreate: lexicon asset access, preference snapshot, async Bigram & shortcut preload. */
    @JvmStatic
    fun onCreate(context: Context) {
        val assets = context.applicationContext.assets
        KeyboardData.install { name -> runCatching { assets.open(name) }.getOrNull() }
        VietTelexSettings.install(context)
        VietBigramDictionary.preloadAsync(context)
        PersonalShortcutExpander.install(context)
    }

    /** Called from LatinIME.onStartInputViewInternal to refresh personal shortcuts asynchronously if needed. */
    @JvmStatic
    fun onStartInputView(context: Context) {
        PersonalShortcutExpander.refreshIfNeeded(context)
    }

    /** Called from LatinIME.onDestroy to unregister observers cleanly. */
    @JvmStatic
    fun onDestroy() {
        PersonalShortcutExpander.uninstall()
    }

    /** Clears pending VietTelex state when a personal shortcut takes over the word commit. */
    @JvmStatic
    fun clearOnShortcutExpand(wordComposer: WordComposer) {
        wordComposer.vietTelexCombiner?.clearOnShortcutExpand()
        wordComposer.inputPointers?.reset()
    }

    // ---- InputLogic ----

    /** Vietnamese subtypes without explicit combining rules use the Telex combiner. */
    @JvmStatic
    fun combiningSpecFor(combiningSpec: String?, settingsValues: SettingsValues?): String? =
        if (combiningSpec.isNullOrEmpty() && settingsValues != null && settingsValues.mLocale.language == "vi")
            COMBINING_SPEC
        else combiningSpec

    /** [beforeCodeInput] result: nothing for InputLogic to do. */
    const val ACTION_NONE = 0
    /** [beforeCodeInput] result: unlearn the composing word and reset the entire input state. */
    const val ACTION_UNLEARN_AND_RESET = 1
    /** [beforeCodeInput] result: commit the composing word without separator. */
    const val ACTION_COMMIT_TYPED = 2
    /** [beforeCodeInput] result: reset the entire input state, keeping the composing word in the text. */
    const val ACTION_RESET = 3

    data class SlipUndoResult(val undone: Boolean, val newlyLearnedWord: String?)

    /**
     * Runs at the start of InputLogic.onCodeInput (inside the batch edit). Finishes a word picked
     * from the suggestion strip when typing continues after it, and re-seeds the word before the
     * cursor when a tone/horn key follows a finished word ("Sửa dấu từ đã gõ").
     * Returns one of the ACTION_ constants for things only InputLogic can do.
     */
    @JvmStatic
    fun beforeCodeInput(
        wordComposer: WordComposer, connection: RichInputConnection, spaceState: Int,
        settingsValues: SettingsValues, event: Event
    ): Int {
        if (!wordComposer.hasVietTelexCombiner()) return ACTION_NONE
        val isDeleteKey = event.keyCode == helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode.DELETE
            || event.keyCode == helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode.DELETE_WORD
        if (!isDeleteKey) {
            wordComposer.vietTelexCombiner?.pendingSlipUndo = null
        } else {
            captureComposingWordBeforeDelete(wordComposer, connection)
        }
        if (SpaceState.PHANTOM == spaceState && wordComposer.isComposingWord
            && !event.isFunctionalKeyEvent && event.codePoint >= 0
            && !settingsValues.isWordSeparator(event.codePoint)
        ) {
            return if (wordComposer.isCursorFrontOrMiddleOfComposingWord) ACTION_UNLEARN_AND_RESET
            else ACTION_COMMIT_TYPED
        }
        // A letter typed at the front or in the middle of the composing word, e.g. after the app
        // emptied the field while a word was being composed (search box "X"). InputLogic resets in
        // handleNonSeparatorEvent, but only after the combiner has already passed the key through
        // raw; reset first (same rules as handleNonSeparatorEvent) so the combiner starts clean.
        if (wordComposer.isComposingWord && wordComposer.isCursorFrontOrMiddleOfComposingWord
            && !event.isFunctionalKeyEvent && event.codePoint > 0
            && !settingsValues.isWordSeparator(event.codePoint)
        ) {
            return if (wordComposer.isCursorInFrontOfComposingWord) ACTION_RESET else ACTION_UNLEARN_AND_RESET
        }
        if (!wordComposer.isComposingWord && (VietTelexSettings.current?.reEditWords ?: true)
            && !event.isFunctionalKeyEvent && event.codePoint > 0 && event.codePoint < 128
            && !connection.hasSelection()
        ) {
            val ch = event.codePoint.toChar()
            if (!ReEdit.isTransformKey(ch, false)) return ACTION_NONE
            val before = connection.getTextBeforeCursor(64, 0) ?: return ACTION_NONE
            val after = connection.getTextAfterCursor(2, 0)
            if (!ReEdit.atWordEnd(after?.toString() ?: "")) return ACTION_NONE
            val trailing = ReEdit.trailingWord(before.toString()) ?: return ACTION_NONE
            val vt = wordComposer.vietTelexCombiner ?: return ACTION_NONE
            if (vt.canSeedAndTransform(trailing, ch)) {
                connection.deleteTextBeforeCursor(trailing.length)
                wordComposer.reset()
                wordComposer.inputPointers?.reset()
                if (vt.seedForTransform(trailing)) wordComposer.syncVietTelexState(true, true)
            }
        }
        return ACTION_NONE
    }

    /**
     * After a backspace when suggestions are not looked up: re-open the word that was just
     * committed so tones can be changed. Deletes it from the field and returns the text that
     * InputLogic must set as composing text, or null.
     */
    @JvmStatic
    fun reopenAfterDelete(wordComposer: WordComposer, connection: RichInputConnection): String? {
        if (!wordComposer.hasVietTelexCombiner() || !(VietTelexSettings.current?.reEditWords ?: true)
            || connection.hasSelection()
        ) return null
        val before = connection.getTextBeforeCursor(64, 0) ?: return null
        val vt = wordComposer.vietTelexCombiner ?: return null
        if (!vt.engine.canReopenLastCommit) return null
        val reopened = vt.engine.reopenLastCommit()
        if (reopened == null || !before.toString().endsWith(reopened)) {
            vt.engine.reset()
            return null
        }
        wordComposer.inputPointers?.reset()
        wordComposer.syncVietTelexState(true, true)
        connection.deleteTextBeforeCursor(reopened.length)
        return reopened
    }

    private class CachedKeyboardGeometry(
        val keyboardRef: WeakReference<Keyboard>,
        val keyWidth: Float,
        val keyHeight: Float,
        val keyCenters: Map<Char, VietTelexSlipFixer.TouchPoint>,
    )

    @Volatile
    private var cachedGeometry: CachedKeyboardGeometry? = null

    /**
     * Records the real touch `(x, y)` of a VietTelex-consumed keypress into
     * [WordComposer.getInputPointers], strictly aligned with [WordComposer.getVietTelexRawKeystrokes]
     * indices so spatial scoring knows where each raw keystroke landed.
     */
    @JvmStatic
    fun recordConsumedTouchPointer(wordComposer: WordComposer, event: Event) {
        if (wordComposer.isBatchMode || !wordComposer.hasVietTelexCombiner()) return
        val pointers = wordComposer.inputPointers ?: return
        val raw = wordComposer.vietTelexRawKeystrokes
        if (raw.isNullOrEmpty()) {
            pointers.reset()
            return
        }
        if (event.keyCode == KeyCode.DELETE) {
            // Keep pointers[0 until raw.length] intact; subsequent keys overwrite at raw.length - 1.
            return
        }
        if (event.isFunctionalKeyEvent || event.isGesture || event.isSuggestionStripPress) return
        val idx = raw.length - 1
        if (idx < 0 || idx >= DecoderSpecificConstants.DICTIONARY_MAX_WORD_LENGTH) return
        if (idx == 0) {
            pointers.reset()
        } else if (pointers.pointerSize < idx) {
            // Pad missing prefix coordinates (e.g. resumed/seeded word) with NOT_A_COORDINATE.
            for (gap in pointers.pointerSize until idx) {
                pointers.addPointerAt(gap, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, 0, 0)
            }
        }
        pointers.addPointerAt(idx, event.x, event.y, 0, 0)
    }

    private fun resolveKeyboardGeometry(keyboard: Keyboard?): CachedKeyboardGeometry? {
        if (keyboard == null) return null
        cachedGeometry?.takeIf { it.keyboardRef.get() === keyboard }?.let { return it }

        val keyW = if (keyboard.mMostCommonKeyWidth > 0) {
            keyboard.mMostCommonKeyWidth.toFloat()
        } else {
            keyboard.mOccupiedWidth / 10f
        }
        val keyH = if (keyboard.mMostCommonKeyHeight > 0) {
            keyboard.mMostCommonKeyHeight.toFloat()
        } else {
            keyboard.mOccupiedHeight / 4f
        }
        if (keyW <= 0f || keyH <= 0f) return null

        val centers = HashMap<Char, VietTelexSlipFixer.TouchPoint>(32)
        for (key in keyboard.sortedKeys) {
            val code = key.code
            val centerX = (key.x + key.width * 0.5f) / keyW
            val centerY = (key.y + key.height * 0.5f) / keyH
            when {
                code in 'a'.code..'z'.code || code in 'A'.code..'Z'.code -> {
                    centers[code.toChar().lowercaseChar()] = VietTelexSlipFixer.TouchPoint(centerX, centerY)
                }
                code == Constants.CODE_SPACE || key.backgroundType == Key.BACKGROUND_TYPE_SPACEBAR -> {
                    centers[' '] = VietTelexSlipFixer.TouchPoint(centerX, centerY)
                }
            }
        }
        if (centers.isEmpty()) return null
        val geometry = CachedKeyboardGeometry(WeakReference(keyboard), keyW, keyH, centers)
        cachedGeometry = geometry
        return geometry
    }

    internal fun buildTouchProfile(
        wordComposer: WordComposer,
        keyboard: Keyboard?,
        rawLength: Int,
    ): VietTelexSlipFixer.TouchProfile? {
        if (wordComposer.isBatchMode || rawLength <= 0) return null
        val pointers = wordComposer.inputPointers ?: return null
        val count = minOf(rawLength, pointers.pointerSize)
        if (count <= 0) return null
        val geometry = resolveKeyboardGeometry(keyboard) ?: return null
        return VietTelexSlipFixer.TouchProfile.fromPixelArrays(
            xCoords = pointers.xCoordinates,
            yCoords = pointers.yCoordinates,
            count = count,
            keyWidth = geometry.keyWidth,
            keyHeight = geometry.keyHeight,
            keyCenters = geometry.keyCenters,
        )
    }

    /** Applies auto-restore, optional offline Telex slip recovery, and Lane-1 Bigram fix right before commit. */
    @JvmStatic
    @JvmOverloads
    fun finishBoundary(
        wordComposer: WordComposer,
        connection: RichInputConnection? = null,
        settingsValues: SettingsValues? = null,
        allowSlipFix: Boolean = false,
        allowBigramAutoFix: Boolean = false,
        keyboard: Keyboard? = null,
    ) {
        val vt = wordComposer.vietTelexCombiner ?: return
        if (!wordComposer.isComposingWord || wordComposer.isBatchMode) return
        val canSlipFix = allowSlipFix && isEligibleForSlipFix(settingsValues)
        val prevCtx = if (canSlipFix) extractPrevWordContext(wordComposer, connection) else PrevWordContext(null, true, true)
        val touchProfile = if (canSlipFix) {
            buildTouchProfile(wordComposer, keyboard, vt.rawKeystrokes?.length ?: 0)
        } else null
        vt.commitBoundary(
            applySlipFix = canSlipFix,
            isSentenceStart = prevCtx.currIsSentenceStart,
            prevWord = prevCtx.prevWord,
            prevIsSentenceStart = prevCtx.prevIsSentenceStart,
            allowBigramAutoFix = canSlipFix && allowBigramAutoFix,
            touchProfile = touchProfile,
        )
        wordComposer.syncVietTelexState(true, false)
        wordComposer.setAutoCorrection(null)
    }

    /** Returns true if [finishBoundary] just applied a slip fix, personal typo-pair fix, or Bigram fix. */
    @JvmStatic
    fun hasPendingSlipFix(wordComposer: WordComposer): Boolean {
        val vt = wordComposer.vietTelexCombiner ?: return false
        return vt.lastSlipFix != null || vt.lastRetroBigramFix != null
    }

    /**
     * Promotes the just-applied slip fix (including Forward/Retro Bigram fixes) into a one-shot
     * pending undo state when committed by Space or word-ending punctuation (`. , ? ! : ;`),
     * and drives Personal Typo-Pair Learning across all 3 manual-correction patterns.
     */
    @JvmStatic
    @JvmOverloads
    fun recordSlipFixAfterSeparator(
        wordComposer: WordComposer,
        codePoint: Int,
        connection: RichInputConnection? = null,
        context: Context? = null,
    ) {
        val vt = wordComposer.vietTelexCombiner ?: return
        val record = vt.lastSlipFix
        val retroRecord = vt.lastRetroBigramFix
        val committedWord = vt.lastCommittedWord
        val committedRaw = vt.lastCommittedRaw
        vt.lastSlipFix = null
        vt.lastRetroBigramFix = null
        vt.lastCommittedWord = null
        vt.lastCommittedRaw = null

        val isSpace = codePoint == Constants.CODE_SPACE
        val isUndoSep = isSlipUndoSeparator(codePoint)

        if (record != null) {
            vt.pendingSlipUndo = if (isUndoSep) {
                VietTelexCombiner.PendingSlipUndo(
                    originalWord = record.originalWord,
                    fixedWord = record.fixedWord,
                    separator = helium314.keyboard.latin.common.StringUtils.newSingleCodePointString(codePoint),
                    expectedCursorEnd = connection?.expectedSelectionEnd ?: -1,
                )
            } else {
                null
            }
            vt.personalLearnState = null
            vt.undoImmuneWord = null
            return
        }

        if (isSpace && retroRecord != null && connection != null && !connection.hasSelection()) {
            val expectedSpan = "${retroRecord.originalPrev} ${retroRecord.currWord} "
            val before = connection.getTextBeforeCursor(expectedSpan.length, 0)?.toString()
            if (before == expectedSpan) {
                val fixedPair = "${retroRecord.fixedPrev} ${retroRecord.currWord}"
                connection.deleteTextBeforeCursor(expectedSpan.length)
                connection.commitText("$fixedPair ", 1)
                vt.pendingSlipUndo = VietTelexCombiner.PendingSlipUndo(
                    originalWord = "${retroRecord.originalPrev} ${retroRecord.currWord}",
                    fixedWord = fixedPair,
                    separator = " ",
                    expectedCursorEnd = connection.expectedSelectionEnd,
                )
                vt.personalLearnState = null
                vt.undoImmuneWord = null
                return
            }
        }

        vt.pendingSlipUndo = null
        val prevState = vt.personalLearnState
        vt.personalLearnState = null

        // Patterns 1, 2, 3: finalize observation when user deleted all or part of rawWrong and
        // committed the replacement via Space, punctuation (. , ? ! : ;), or Enter.
        if (prevState != null && isReadyToRecordPersonalLearn(prevState) && context != null) {
            val replacement = resolveReplacementWordForLearn(committedWord, connection, prevState, codePoint)
            if (replacement != null
                && !isUndoImmune(vt, prevState.rawWrong)
                && !isUndoImmune(vt, replacement)
                && VietTelexSlipFixer.isValidPersonalTypoPair(prevState.rawWrong, replacement)
            ) {
                VietTelexSettings.recordPersonalTypoObservation(
                    context.prefs(),
                    prevState.rawWrong,
                    replacement,
                )
                vt.undoImmuneWord = null
                return
            }
        }

        if (committedWord != null) {
            val wasImmune = isUndoImmune(vt, committedWord) || isUndoImmune(vt, committedRaw)
            vt.undoImmuneWord = null
            if (wasImmune) return
        }

        // Start watching broken words committed with Space or word-ending punctuation (Patterns 1 & 3).
        if (isUndoSep
            && committedWord != null
            && connection != null
            && (VietTelexSettings.current?.telexSlipFix ?: VietTelexSettings.DEFAULT)
            && VietTelexSlipFixer.isCandidateRawWrongForLearning(committedWord, committedRaw)
        ) {
            val (wordStartPos, anchor) = captureWordStartAnchor(connection, committedWord, trailingSeparatorLen = 1)
            vt.personalLearnState = VietTelexCombiner.PersonalLearnState(
                stage = VietTelexCombiner.PersonalLearnStage.JUST_COMMITTED_SEPARATOR,
                rawWrong = committedWord,
                wordStartPos = wordStartPos,
                anchorBeforeWord = anchor,
                deletedIntoWrongWord = false,
                wrongSurfaceLen = committedWord.length,
                separatorLen = 1,
            )
        }
    }

    /**
     * Finalizes delete-and-retype Personal Typo-Pair Learning when the replacement word was committed
     * without a trailing separator (e.g. keyboard Send / Done / Go / Search editor action).
     */
    @JvmStatic
    fun recordPersonalLearnOnCommitWithoutSeparator(
        wordComposer: WordComposer,
        connection: RichInputConnection?,
        context: Context?,
    ) {
        val vt = wordComposer.vietTelexCombiner ?: return
        val committedWord = vt.lastCommittedWord
        val committedRaw = vt.lastCommittedRaw
        vt.lastSlipFix = null
        vt.lastRetroBigramFix = null
        vt.lastCommittedWord = null
        vt.lastCommittedRaw = null
        vt.pendingSlipUndo = null

        val prevState = vt.personalLearnState
        vt.personalLearnState = null
        if (prevState != null && isReadyToRecordPersonalLearn(prevState) && context != null) {
            val replacement = resolveReplacementWordForLearn(committedWord, connection, prevState, trailingCodePoint = null)
            if (replacement != null
                && !isUndoImmune(vt, prevState.rawWrong)
                && !isUndoImmune(vt, replacement)
                && VietTelexSlipFixer.isValidPersonalTypoPair(prevState.rawWrong, replacement)
            ) {
                VietTelexSettings.recordPersonalTypoObservation(
                    context.prefs(),
                    prevState.rawWrong,
                    replacement,
                )
            }
        }
        if (committedWord != null || committedRaw != null) {
            vt.undoImmuneWord = null
        }
    }

    /**
     * Records a pending delete-and-retype observation right before input finishes or an app's own
     * on-screen Send button clears the field while the replacement word is still composing
     * (or right after a belated selection update ended composition).
     */
    @JvmStatic
    fun recordPendingPersonalLearnFromComposing(
        wordComposer: WordComposer,
        context: Context?,
    ) {
        val vt = wordComposer.vietTelexCombiner ?: return
        val prevState = vt.personalLearnState ?: return
        if (!isReadyToRecordPersonalLearn(prevState) || context == null) return
        val candidate = if (wordComposer.isComposingWord && !wordComposer.isBatchMode) {
            val typedWord = wordComposer.typedWord
            if (typedWord.isNullOrEmpty()) prevState.latestCandidateWord
            else if (!vt.engine.isEmpty) {
                vt.engine.peekCommitText(VietTelexSettings.current?.autoRestore ?: true)
            } else {
                typedWord
            }
        } else {
            prevState.latestCandidateWord
        }
        vt.personalLearnState = null
        if (candidate != null
            && !isUndoImmune(vt, prevState.rawWrong)
            && !isUndoImmune(vt, candidate)
            && VietTelexSlipFixer.isValidPersonalTypoPair(prevState.rawWrong, candidate)
        ) {
            VietTelexSettings.recordPersonalTypoObservation(
                context.prefs(),
                prevState.rawWrong,
                candidate,
            )
        }
    }

    /**
     * Records a Personal Typo-Pair observation when the user taps a suggestion strip word either
     * directly over a broken composing word or after deleting a broken word and typing a prefix.
     */
    @JvmStatic
    fun recordPersonalLearnOnSuggestionPick(
        wordComposer: WordComposer,
        pickedWord: String?,
        context: Context?,
    ) {
        if (pickedWord.isNullOrEmpty() || context == null) return
        val vt = wordComposer.vietTelexCombiner ?: return
        if (!(VietTelexSettings.current?.telexSlipFix ?: VietTelexSettings.DEFAULT)) return

        val prevState = vt.personalLearnState
        if (prevState != null
            && isReadyToRecordPersonalLearn(prevState)
            && !isUndoImmune(vt, prevState.rawWrong)
            && !isUndoImmune(vt, pickedWord)
            && VietTelexSlipFixer.isValidPersonalTypoPair(prevState.rawWrong, pickedWord)
        ) {
            vt.personalLearnState = null
            vt.undoImmuneWord = null
            VietTelexSettings.recordPersonalTypoObservation(context.prefs(), prevState.rawWrong, pickedWord)
            return
        }

        if (wordComposer.isComposingWord && !wordComposer.isBatchMode) {
            val typedWord = wordComposer.typedWord ?: return
            val rawWrong = if (!vt.engine.isEmpty) {
                vt.engine.peekCommitText(VietTelexSettings.current?.autoRestore ?: true)
            } else {
                typedWord
            }
            if (!isUndoImmune(vt, rawWrong)
                && !isUndoImmune(vt, pickedWord)
                && VietTelexSlipFixer.isValidPersonalTypoPair(rawWrong, pickedWord)
            ) {
                VietTelexSettings.recordPersonalTypoObservation(context.prefs(), rawWrong, pickedWord)
            }
        }
    }

    /**
     * Captures a broken composing word as a Personal Typo-Pair `rawWrong` candidate right before
     * the user backspaces into it directly (Pattern 2: in-composing backspace).
     */
    private fun captureComposingWordBeforeDelete(
        wordComposer: WordComposer,
        connection: RichInputConnection,
    ) {
        val vt = wordComposer.vietTelexCombiner ?: return
        if (vt.personalLearnState != null || vt.pendingSlipUndo != null) return
        if (!wordComposer.isComposingWord || wordComposer.isBatchMode || connection.hasSelection()) return
        if (!vt.cursorAtWordEnd) return
        if (!(VietTelexSettings.current?.telexSlipFix ?: VietTelexSettings.DEFAULT)) return

        val typedWord = wordComposer.typedWord ?: return
        if (typedWord.length < 3) return
        val raw = vt.rawKeystrokes ?: typedWord
        val candidateWrong = if (!vt.engine.isEmpty) {
            vt.engine.peekCommitText(VietTelexSettings.current?.autoRestore ?: true)
        } else {
            typedWord
        }
        if (candidateWrong.length < 3) return
        if (isUndoImmune(vt, candidateWrong) || isUndoImmune(vt, typedWord) || isUndoImmune(vt, raw)) return
        if (!VietTelexSlipFixer.isCandidateRawWrongForLearning(candidateWrong, raw)) return

        val (wordStartPos, anchor) = captureWordStartAnchor(connection, typedWord, trailingSeparatorLen = 0)
        vt.personalLearnState = VietTelexCombiner.PersonalLearnState(
            stage = VietTelexCombiner.PersonalLearnStage.DELETING_RAW_WRONG,
            rawWrong = candidateWrong,
            wordStartPos = wordStartPos,
            anchorBeforeWord = anchor,
            deletedIntoWrongWord = true,
            wrongSurfaceLen = typedWord.length,
            separatorLen = 0,
        )
    }

    /**
     * Tracks Backspace deletion and subsequent retyping in [InputLogic.onCodeInput] for
     * Personal Typo-Pair Learning without interfering with normal editing or cursor movement.
     */
    @JvmStatic
    fun afterCodeInput(wordComposer: WordComposer, connection: RichInputConnection, event: Event) {
        val vt = wordComposer.vietTelexCombiner ?: return
        val state = vt.personalLearnState ?: return
        val keyCode = event.keyCode
        if (keyCode == KeyCode.SHIFT
            || keyCode == KeyCode.CAPS_LOCK
            || keyCode == KeyCode.ALPHA
            || keyCode == KeyCode.SYMBOL
            || keyCode == KeyCode.SYMBOL_ALPHA
        ) {
            return
        }

        if (keyCode == KeyCode.DELETE || keyCode == KeyCode.DELETE_WORD) {
            if (connection.hasSelection()) {
                vt.personalLearnState = null
                return
            }
            val cursorEnd = connection.expectedSelectionEnd
            val liveCandidate = readCurrentCandidateWord(wordComposer, connection, state, cursorEnd)
            when (state.stage) {
                VietTelexCombiner.PersonalLearnStage.JUST_COMMITTED_SEPARATOR,
                VietTelexCombiner.PersonalLearnStage.DELETING_RAW_WRONG -> {
                    if (state.wordStartPos >= 0 && cursorEnd >= 0) {
                        when {
                            cursorEnd == state.wordStartPos && !wordComposer.isComposingWord -> {
                                vt.personalLearnState = if (matchesAnchorAtCursor(connection, state.anchorBeforeWord)) {
                                    state.copy(
                                        stage = VietTelexCombiner.PersonalLearnStage.DELETED_AWAITING_REPLACEMENT,
                                        deletedIntoWrongWord = true,
                                        latestCandidateWord = null,
                                    )
                                } else {
                                    null
                                }
                            }
                            cursorEnd > state.wordStartPos
                                && cursorEnd <= state.wordStartPos + state.wrongSurfaceLen -> {
                                val deletedInto = state.deletedIntoWrongWord
                                    || cursorEnd < state.wordStartPos + state.wrongSurfaceLen
                                vt.personalLearnState = state.copy(
                                    stage = VietTelexCombiner.PersonalLearnStage.DELETING_RAW_WRONG,
                                    deletedIntoWrongWord = deletedInto,
                                    latestCandidateWord = if (deletedInto) liveCandidate else null,
                                )
                            }
                            else -> vt.personalLearnState = null
                        }
                    } else {
                        val before = connection.getTextBeforeCursor(
                            state.anchorBeforeWord.length + state.wrongSurfaceLen + state.separatorLen + 2, 0
                        )?.toString()
                        vt.personalLearnState = when {
                            !wordComposer.isComposingWord && before != null && before.endsWith(state.anchorBeforeWord) ->
                                state.copy(
                                    stage = VietTelexCombiner.PersonalLearnStage.DELETED_AWAITING_REPLACEMENT,
                                    deletedIntoWrongWord = true,
                                    latestCandidateWord = null,
                                )
                            before != null && before.contains(state.anchorBeforeWord) -> {
                                val tailStart = before.lastIndexOf(state.anchorBeforeWord) + state.anchorBeforeWord.length
                                val tail = before.substring(tailStart)
                                val deletedInto = state.deletedIntoWrongWord || tail.length < state.wrongSurfaceLen
                                state.copy(
                                    stage = VietTelexCombiner.PersonalLearnStage.DELETING_RAW_WRONG,
                                    deletedIntoWrongWord = deletedInto,
                                    latestCandidateWord = if (deletedInto && tail.all { it.isLetter() }) tail else null,
                                )
                            }
                            else -> null
                        }
                    }
                }
                VietTelexCombiner.PersonalLearnStage.DELETED_AWAITING_REPLACEMENT -> {
                    if (state.wordStartPos >= 0 && cursorEnd >= 0 && cursorEnd < state.wordStartPos) {
                        vt.personalLearnState = null
                    } else {
                        vt.personalLearnState = state.copy(latestCandidateWord = liveCandidate)
                    }
                }
            }
            return
        }

        // Boundary separator transitions (Space, punctuation, Enter) are already handled in
        // recordSlipFixAfterSeparator / recordPersonalLearnOnCommitWithoutSeparator.
        if (isPersonalLearnBoundarySeparator(event.codePoint)) {
            return
        }

        when (state.stage) {
            VietTelexCombiner.PersonalLearnStage.JUST_COMMITTED_SEPARATOR -> {
                // User typed another key without deleting the broken word -> abort tracking.
                vt.personalLearnState = null
            }
            VietTelexCombiner.PersonalLearnStage.DELETING_RAW_WRONG -> {
                // Allow partial-backspace retyping (e.g. deleted "oong " keeping "K", then typed "hông")
                // once at least 1 character of the wrong word itself was deleted.
                val isLetterInput = !event.isFunctionalKeyEvent && event.codePoint > 0 && Character.isLetter(event.codePoint)
                if (isLetterInput && state.deletedIntoWrongWord && wordComposer.isComposingWord) {
                    vt.personalLearnState = state.copy(
                        stage = VietTelexCombiner.PersonalLearnStage.DELETED_AWAITING_REPLACEMENT,
                        latestCandidateWord = wordComposer.typedWord,
                    )
                } else {
                    vt.personalLearnState = null
                }
            }
            VietTelexCombiner.PersonalLearnStage.DELETED_AWAITING_REPLACEMENT -> {
                if (event.isFunctionalKeyEvent || event.codePoint <= 0 || !Character.isLetter(event.codePoint)) {
                    vt.personalLearnState = null
                } else {
                    val liveCandidate = readCurrentCandidateWord(
                        wordComposer, connection, state, connection.expectedSelectionEnd
                    )
                    vt.personalLearnState = state.copy(latestCandidateWord = liveCandidate)
                }
            }
        }
    }

    /** Clears any pending 1-backspace slip undo and personal-learning tracker state. */
    @JvmStatic
    fun clearPendingSlipUndo(wordComposer: WordComposer) {
        val vt = wordComposer.vietTelexCombiner ?: return
        vt.pendingSlipUndo = null
        vt.lastSlipFix = null
        vt.lastRetroBigramFix = null
        vt.lastCommittedWord = null
        vt.lastCommittedRaw = null
        vt.personalLearnState = null
        vt.undoImmuneWord = null
    }

    /**
     * iOS-style 1-Backspace instant undo for the most recent offline slip fix (Tiers 1–5
     * or personal learned typo pair), across Space and word-ending punctuation (`. , ? ! : ;`).
     *
     * Restores `originalWord`, enforces Undo Immunity (never seeds personal learning from an
     * undone word and never re-auto-fixes it immediately), and records the undo towards the
     * personal self-learning whitelist (threshold >= 2).
     */
    @JvmStatic
    fun tryUndoSlipFixOnBackspace(
        wordComposer: WordComposer,
        connection: RichInputConnection,
        context: Context,
    ): SlipUndoResult? {
        val vt = wordComposer.vietTelexCombiner ?: return null
        val pending = vt.pendingSlipUndo ?: return null
        vt.pendingSlipUndo = null
        vt.lastSlipFix = null
        if (connection.hasSelection()) return null
        val expected = pending.fixedWord + pending.separator
        val before = connection.getTextBeforeCursor(expected.length, 0)?.toString() ?: return null
        if (before != expected) return null

        connection.deleteTextBeforeCursor(expected.length)
        connection.commitText(pending.originalWord, 1)
        val newlyLearned = VietTelexSettings.recordSlipUndo(
            context.prefs(),
            pending.originalWord,
        )
        // Undo Immunity: NEVER seed personal learning from a 1-Backspace undo.
        vt.personalLearnState = null
        vt.undoImmuneWord = pending.originalWord.lowercase(VI_LOCALE)
        return SlipUndoResult(
            undone = true,
            newlyLearnedWord = if (newlyLearned) pending.originalWord else null,
        )
    }

    private fun readCurrentCandidateWord(
        wordComposer: WordComposer,
        connection: RichInputConnection,
        state: VietTelexCombiner.PersonalLearnState,
        cursorEnd: Int,
    ): String? {
        if (wordComposer.isComposingWord && !wordComposer.isBatchMode) {
            val typed = wordComposer.typedWord
            if (!typed.isNullOrEmpty() && typed.all { it.isLetter() }) return typed
        }
        if (state.wordStartPos >= 0 && cursorEnd > state.wordStartPos) {
            val len = cursorEnd - state.wordStartPos
            if (len in 1..16) {
                val before = connection.getTextBeforeCursor(len, 0)?.toString()
                if (!before.isNullOrEmpty() && before.length == len && before.all { it.isLetter() }) {
                    return before
                }
            }
        }
        return null
    }

    private fun resolveReplacementWordForLearn(
        committedWord: String?,
        connection: RichInputConnection?,
        state: VietTelexCombiner.PersonalLearnState,
        trailingCodePoint: Int?,
    ): String? {
        if (committedWord != null) {
            return if (connection == null || matchesAnchorAfterCommit(connection, state, committedWord, trailingCodePoint)) {
                committedWord
            } else {
                null
            }
        }
        if (connection == null) return state.latestCandidateWord
        val trailing = if (trailingCodePoint != null && trailingCodePoint >= 0) {
            helium314.keyboard.latin.common.StringUtils.newSingleCodePointString(trailingCodePoint)
        } else {
            ""
        }
        val cursorEnd = connection.expectedSelectionEnd
        if (state.wordStartPos >= 0 && cursorEnd >= state.wordStartPos + trailing.length) {
            val wordLen = cursorEnd - state.wordStartPos - trailing.length
            if (wordLen in 2..14) {
                val needed = state.anchorBeforeWord.length + wordLen + trailing.length
                val before = connection.getTextBeforeCursor(needed, 0)?.toString()
                if (before != null && before.endsWith(trailing)) {
                    val withoutTrail = before.substring(0, before.length - trailing.length)
                    if (withoutTrail.length >= state.anchorBeforeWord.length + wordLen) {
                        val prefix = withoutTrail.substring(
                            withoutTrail.length - state.anchorBeforeWord.length - wordLen,
                            withoutTrail.length - wordLen,
                        )
                        val candidate = withoutTrail.substring(withoutTrail.length - wordLen)
                        if (prefix == state.anchorBeforeWord && candidate.all { it.isLetter() }) {
                            return candidate
                        }
                    }
                }
            }
        }
        val fallback = state.latestCandidateWord ?: return null
        return if (matchesAnchorAfterCommit(connection, state, fallback, trailingCodePoint)) fallback else null
    }

    private const val PERSONAL_LEARN_ANCHOR_LEN = 12

    private fun captureWordStartAnchor(
        connection: RichInputConnection,
        word: String,
        trailingSeparatorLen: Int,
    ): Pair<Int, String> {
        val spanLen = word.length + trailingSeparatorLen
        val cursorEnd = connection.expectedSelectionEnd
        val wordStartPos = if (cursorEnd >= spanLen) cursorEnd - spanLen else -1
        val before = connection.getTextBeforeCursor(spanLen + PERSONAL_LEARN_ANCHOR_LEN, 0)?.toString().orEmpty()
        val anchor = if (before.length >= spanLen) {
            before.substring(0, before.length - spanLen)
        } else {
            ""
        }
        return wordStartPos to anchor
    }

    private fun matchesAnchorAtCursor(connection: RichInputConnection, anchor: String): Boolean {
        if (anchor.isEmpty()) return true
        val before = connection.getTextBeforeCursor(anchor.length, 0)?.toString() ?: return false
        return before == anchor
    }

    private fun matchesAnchorAfterCommit(
        connection: RichInputConnection,
        state: VietTelexCombiner.PersonalLearnState,
        committedWord: String,
        trailingCodePoint: Int?,
    ): Boolean {
        val trailing = if (trailingCodePoint != null && trailingCodePoint >= 0) {
            helium314.keyboard.latin.common.StringUtils.newSingleCodePointString(trailingCodePoint)
        } else {
            ""
        }
        val committedSpan = committedWord + trailing
        if (state.wordStartPos >= 0) {
            val cursorEnd = connection.expectedSelectionEnd
            if (cursorEnd >= 0 && cursorEnd != state.wordStartPos + committedSpan.length) {
                return false
            }
        }
        val needed = state.anchorBeforeWord.length + committedSpan.length
        val before = connection.getTextBeforeCursor(needed, 0)?.toString() ?: return false
        return before.endsWith(state.anchorBeforeWord + committedSpan)
    }

    private fun isEligibleForSlipFix(settingsValues: SettingsValues?): Boolean {
        if (settingsValues == null) return true
        if (settingsValues.mLocale.language != "vi") return false
        val attrs = settingsValues.mInputAttributes
        if (attrs.mIsPasswordField || attrs.isTypeNull()) return false
        if (helium314.keyboard.latin.utils.InputTypeUtils.isUriOrEmailType(attrs.mInputType)) return false
        return true
    }

    private data class PrevWordContext(
        val prevWord: String?,
        val currIsSentenceStart: Boolean,
        val prevIsSentenceStart: Boolean,
    )

    private fun isSentenceBoundaryChar(ch: Char): Boolean =
        ch == '\n' || ch == '\r' || ch == '.' || ch == '!' || ch == '?' || ch == ':' || ch == '…'

    private fun extractPrevWordContext(
        wordComposer: WordComposer,
        connection: RichInputConnection?,
    ): PrevWordContext {
        if (connection == null) return PrevWordContext(null, true, true)
        val typedLen = wordComposer.typedWord?.length ?: 0
        val before = connection.getTextBeforeCursor(typedLen + 40, 0)?.toString()
            ?: return PrevWordContext(null, true, true)
        val prefix = if (typedLen > 0 && before.length >= typedLen) {
            before.substring(0, before.length - typedLen)
        } else {
            before
        }
        val trimmed = prefix.trimEnd(' ', '\t')
        if (trimmed.isEmpty()) return PrevWordContext(null, true, true)
        val currIsSentenceStart = isSentenceBoundaryChar(trimmed.last())
        if (currIsSentenceStart) return PrevWordContext(null, true, true)

        // Only link prevWord when immediately separated by a single space (' ').
        if (prefix.length - trimmed.length != 1 || prefix.last() != ' ') {
            return PrevWordContext(null, false, true)
        }

        var wordStart = trimmed.length
        while (wordStart > 0 && trimmed[wordStart - 1].isLetter()) {
            wordStart--
        }
        if (wordStart == trimmed.length) {
            return PrevWordContext(null, false, true)
        }
        // Reject if prevWord is glued to digits or path/email symbols (e.g. "v1.0", "a@b")
        if (wordStart > 0 && (trimmed[wordStart - 1].isDigit() || trimmed[wordStart - 1] in "_@/.")) {
            return PrevWordContext(null, false, true)
        }
        val prevWord = trimmed.substring(wordStart)
        val beforePrev = trimmed.substring(0, wordStart).trimEnd(' ', '\t')
        val prevIsSentenceStart = beforePrev.isEmpty() || isSentenceBoundaryChar(beforePrev.last())
        return PrevWordContext(prevWord, false, prevIsSentenceStart)
    }

    /** A separator was committed; may apply a retroactive English correction to previous words. */
    @JvmStatic
    fun noteBoundaryCharacter(wordComposer: WordComposer, codePoint: Int, connection: RichInputConnection) {
        if (codePoint < 0 || codePoint > 0xFFFF) return
        wordComposer.vietTelexCombiner?.noteBoundaryCharacter(codePoint.toChar(), connection)
    }

    /** Input restarted or the cursor moved: forget cross-word context. */
    @JvmStatic
    fun resetContext(wordComposer: WordComposer) {
        val vt = wordComposer.vietTelexCombiner ?: return
        vt.resetContext()
        wordComposer.inputPointers?.reset()
        wordComposer.syncVietTelexState(false, false)
    }

    /**
     * Resets Telex context on an `onUpdateSelection` cursor/composition update while keeping
     * delete-and-retype Personal Typo-Pair tracking alive if the OEM/app merely emitted an
     * out-of-sync selection callback at the exact edit site during backspacing. Also records a
     * pending observation if the app cleared the field (e.g. on-screen Send) right after retyping.
     */
    @JvmStatic
    fun resetContextOnSelectionUpdate(
        wordComposer: WordComposer,
        connection: RichInputConnection,
        newSelStart: Int,
        newSelEnd: Int,
        context: Context?,
    ) {
        val vt = wordComposer.vietTelexCombiner ?: return
        if (newSelStart == 0 && newSelEnd == 0 && !connection.hasTextAfterCursor()) {
            recordPendingPersonalLearnFromComposing(wordComposer, context)
        }
        val savedLearn = vt.personalLearnState
        val savedPendingUndo = vt.pendingSlipUndo
        val savedUndoImmune = vt.undoImmuneWord
        vt.resetContext()
        wordComposer.inputPointers?.reset()
        wordComposer.syncVietTelexState(false, false)

        if (savedPendingUndo != null
            && newSelStart == newSelEnd
            && savedPendingUndo.expectedCursorEnd >= 0
            && newSelEnd == savedPendingUndo.expectedCursorEnd
        ) {
            vt.pendingSlipUndo = savedPendingUndo
        }

        if (savedUndoImmune != null && newSelStart == newSelEnd && newSelStart > 0) {
            val before = connection.getTextBeforeCursor(savedUndoImmune.length, 0)?.toString()?.lowercase(VI_LOCALE)
            if (!before.isNullOrEmpty() && (before.endsWith(savedUndoImmune)
                    || savedUndoImmune.startsWith(before.takeLastWhile { it.isLetter() }.ifEmpty { "\u0000" }))) {
                vt.undoImmuneWord = savedUndoImmune
            }
        }

        if (savedLearn != null
            && newSelStart == newSelEnd
            && savedLearn.wordStartPos >= 0
        ) {
            val maxReach = savedLearn.wordStartPos + maxOf(savedLearn.wrongSurfaceLen + savedLearn.separatorLen, savedLearn.wrongSurfaceLen + 2)
            if (newSelStart in savedLearn.wordStartPos..maxReach) {
                if (newSelStart == savedLearn.wordStartPos) {
                    if (matchesAnchorAtCursor(connection, savedLearn.anchorBeforeWord)) {
                        vt.personalLearnState = savedLearn.copy(
                            stage = VietTelexCombiner.PersonalLearnStage.DELETED_AWAITING_REPLACEMENT,
                            deletedIntoWrongWord = true,
                            latestCandidateWord = null,
                        )
                    }
                } else if (savedLearn.stage == VietTelexCombiner.PersonalLearnStage.DELETED_AWAITING_REPLACEMENT) {
                    val liveCandidate = readCurrentCandidateWord(wordComposer, connection, savedLearn, newSelStart)
                        ?: savedLearn.latestCandidateWord
                    vt.personalLearnState = savedLearn.copy(latestCandidateWord = liveCandidate)
                } else if (savedLearn.stage == VietTelexCombiner.PersonalLearnStage.DELETING_RAW_WRONG
                    || savedLearn.stage == VietTelexCombiner.PersonalLearnStage.JUST_COMMITTED_SEPARATOR
                ) {
                    val deletedInto = savedLearn.deletedIntoWrongWord
                        || newSelStart < savedLearn.wordStartPos + savedLearn.wrongSurfaceLen
                    val liveCandidate = if (deletedInto) {
                        readCurrentCandidateWord(wordComposer, connection, savedLearn, newSelStart)
                            ?: savedLearn.latestCandidateWord
                    } else null
                    vt.personalLearnState = savedLearn.copy(
                        stage = VietTelexCombiner.PersonalLearnStage.DELETING_RAW_WRONG,
                        deletedIntoWrongWord = deletedInto,
                        latestCandidateWord = liveCandidate,
                    )
                }
            }
        }
    }

    /**
     * Prevents broken Vietnamese diacritic typos (e.g. `vậyh`) from being written into
     * `UserHistoryDictionary` and later resurfacing as stale completions for `vậy`.
     */
    @JvmStatic
    fun shouldSkipUserHistory(word: String?, settingsValues: SettingsValues?): Boolean {
        if (word.isNullOrEmpty() || settingsValues == null) return false
        if (settingsValues.mLocale.language != "vi") return false
        return VietTelexSlipFixer.isInvalidVietnameseTypoToken(word)
    }

    /**
     * Cleans carried-over obsolete suggestions (from [InputLogic.retrieveOlderSuggestions]):
     * removes any stale `KIND_TYPED` literal (e.g. previous `"vậyh"` after backspacing to `"vậy"`)
     * and invalid Vietnamese typo tokens so deleted stray characters never linger on the strip.
     */
    @JvmStatic
    fun filterObsoleteSuggestions(
        typedWordInfo: SuggestedWordInfo,
        suggestions: MutableList<SuggestedWordInfo>,
        locale: Locale?,
    ) {
        if (suggestions.size <= 1) return
        val isVi = locale == null || locale.language == "vi"
        val it = suggestions.listIterator(1)
        while (it.hasNext()) {
            val info = it.next()
            if (info.isKindOf(SuggestedWordInfo.KIND_TYPED)) {
                it.remove()
            } else if (isVi
                && !info.isKindOf(SuggestedWordInfo.KIND_SHORTCUT)
                && !info.isKindOf(SuggestedWordInfo.KIND_APP_DEFINED)
                && !info.isEmoji
                && VietTelexSlipFixer.isInvalidVietnameseTypoToken(info.word)
            ) {
                it.remove()
            }
        }
    }

    // ---- Suggest ----

    /**
     * Adds Vietnamese 3-slot soft diacritic/hỏi-ngã/onset suggestions (ranked by Bigram + frequency)
     * or falls back to prefix completions and slip suggestions.
     *
     * @return `true` when soft 3-slot Vietnamese suggestions were placed (caller MUST keep
     *         `willAutoCorrect = false` so Space never auto-replaces while typing).
     */
    @JvmStatic
    @JvmOverloads
    fun addSuggestions(
        wordComposer: WordComposer,
        typedWordString: String,
        suggestionsContainer: ArrayList<SuggestedWordInfo>,
        currentLocale: Locale,
        ngramContext: NgramContext? = null,
        settingsValues: SettingsValues? = null,
        keyboard: Keyboard? = null,
    ): Boolean {
        if (!wordComposer.isComposingWord) return false
        if (currentLocale.language != "vi" && wordComposer.vietTelexRawKeystrokes == null) return false
        if (settingsValues != null) {
            val attrs = settingsValues.mInputAttributes
            if (attrs.mIsPasswordField || attrs.isTypeNull()) return false
            if (helium314.keyboard.latin.utils.InputTypeUtils.isUriOrEmailType(attrs.mInputType)) return false
        }
        val raw = wordComposer.vietTelexRawKeystrokes ?: typedWordString
        if (raw.isEmpty() || typedWordString.isEmpty()) return false
        if (!typedWordString.all { it.isLetter() }) return false

        // Purge invalid Vietnamese diacritic typo tokens (e.g. stale "vậyh" from UserHistoryDictionary)
        // so deleting 'h' back to "vậy" immediately removes "vậyh" from the suggestion strip.
        if (currentLocale.language == "vi") {
            suggestionsContainer.removeAll { info ->
                !info.isKindOf(SuggestedWordInfo.KIND_SHORTCUT)
                    && !info.isKindOf(SuggestedWordInfo.KIND_APP_DEFINED)
                    && !info.isEmoji
                    && VietTelexSlipFixer.isInvalidVietnameseTypoToken(info.word)
            }
        }

        val prevWord = if (ngramContext != null && !ngramContext.isBeginningOfSentenceContext) {
            ngramContext.getNthPrevWord(1)?.toString()
        } else null

        val pool = runCatching {
            VNSuggest.matches(typedWordString, poolLimit = 24, excluding = typedWordString.lowercase(currentLocale))
        }.getOrDefault(emptyList())

        fun info(word: String, score: Int) = SuggestedWordInfo(
            word, "", score, SuggestedWordInfo.KIND_CORRECTION, Dictionary.DICTIONARY_USER_TYPED,
            SuggestedWordInfo.NOT_AN_INDEX, SuggestedWordInfo.NOT_A_CONFIDENCE
        )

        // Lane 2: Soft 3-slot contextual suggestions for unaccented words, hỏi/ngã, and tr/ch, s/x, l/n.
        val softThreeSlots = VietBigramDictionary.suggestThreeSlots(
            typedWord = typedWordString,
            prevWord = prevWord,
            extraLexiconCandidates = pool.map { it.word },
            maxResults = 3,
        )
        if (softThreeSlots.isNotEmpty()) {
            suggestionsContainer.clear()
            var score = SuggestedWordInfo.MAX_SCORE - 10
            for (cand in softThreeSlots) {
                suggestionsContainer.add(info(cand, score))
                score--
            }
            return true
        }

        val touchProfile = buildTouchProfile(wordComposer, keyboard, raw.length)
        val autoFixAdjacent = VietTelexSettings.current?.autoFixAdjacent != false
        val slipEnabled = raw.length >= 2 && (VietTelexSettings.current?.telexSlipFix ?: VietTelexSettings.DEFAULT)
        val typedLowerVi = typedWordString.lowercase(VI_LOCALE)
        val rawLowerVi = raw.lowercase(VI_LOCALE)
        val personalLearnedSuggestion = if (slipEnabled
            && typedLowerVi !in VietTelexSettings.ignoredWords
            && rawLowerVi !in VietTelexSettings.ignoredWords
        ) {
            VietTelexSettings.personalTypoPairs[typedLowerVi]
                ?: VietTelexSettings.personalTypoPairs[rawLowerVi]
        } else null
        val spatialSlipSuggestion = if (personalLearnedSuggestion == null && touchProfile != null && slipEnabled) {
            VietTelexSlipFixer.fix(
                rawKeystrokes = raw,
                committedWord = typedWordString,
                isSentenceStart = ngramContext == null || ngramContext.isBeginningOfSentenceContext,
                touchProfile = touchProfile,
            )
        } else null
        val fix = if (personalLearnedSuggestion == null && spatialSlipSuggestion == null
            && autoFixAdjacent && pool.isEmpty() && raw.length >= 2
        ) {
            runCatching { AdjacentKeyFixer.lexiconCorrection(raw, { VietTelexCombiner.composeTrial(it) }, false) }.getOrNull()
        } else null
        val slipSuggestion = personalLearnedSuggestion ?: spatialSlipSuggestion ?: if (fix == null && slipEnabled) {
            VietTelexSlipFixer.fix(
                rawKeystrokes = raw,
                committedWord = typedWordString,
                isSentenceStart = ngramContext == null || ngramContext.isBeginningOfSentenceContext,
                touchProfile = null,
            )
        } else null
        val slip = if (autoFixAdjacent && fix == null && slipSuggestion == null && raw.length >= 2) {
            runCatching { AdjacentKeyFixer.lexiconToneSlip(raw, { VietTelexCombiner.composeTrial(it) }, false) }.getOrNull()
        } else null

        // follow the case of what is being typed: "Viê" → "Việt", "VIÊ" → "VIỆT"
        val capitalizeFirst = typedWordString.firstOrNull()?.isUpperCase() == true
        val allCaps = typedWordString.codePointCount(0, typedWordString.length) > 1
            && typedWordString.any { it.isLetter() } && typedWordString.none { it.isLowerCase() }
        fun applyCase(word: String): String = when {
            word.isEmpty() -> word
            allCaps -> word.uppercase(currentLocale)
            capitalizeFirst -> word.replaceFirstChar { it.uppercase() }
            else -> word
        }

        val typedLower = typedWordString.lowercase()
        val placed = HashSet<String>()
        var insertPos = 0
        // Puts [word] at [insertPos]. A copy the main dictionary already suggested is moved here
        // instead of being kept further down: the dictionary often already has the most frequent
        // completions ("không" for "khôn"), and skipping them pushed them off the strip.
        fun place(word: String, score: Int): Boolean {
            val formatted = applyCase(word)
            val lower = formatted.lowercase()
            if (lower == typedLower || !placed.add(lower)) return false
            // only entries after insertPos can match: earlier ones are words placed here before
            suggestionsContainer.removeAll { it.word.lowercase() == lower }
            suggestionsContainer.add(insertPos++, info(formatted, score))
            return true
        }

        if (fix != null) place(fix, SuggestedWordInfo.MAX_SCORE - 1)
        else if (slipSuggestion != null) place(slipSuggestion, SuggestedWordInfo.MAX_SCORE - 1)

        var score = SuggestedWordInfo.MAX_SCORE - 10
        for (candidate in pool.take(5)) {
            if (place(candidate.word, score)) score--
        }

        if (slip != null) place(slip, score)
        return false
    }
}
