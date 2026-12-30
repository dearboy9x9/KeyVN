// SPDX-License-Identifier: GPL-3.0-only

package helium314.keyboard.latin

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.provider.OpenableColumns
import android.text.InputType
import android.text.TextUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import androidx.core.view.inputmethod.InputContentInfoCompat
import androidx.core.view.isGone
import androidx.core.view.isVisible
import helium314.keyboard.keyboard.KeyboardTypeface
import helium314.keyboard.compat.ClipboardManagerCompat
import helium314.keyboard.event.Event
import helium314.keyboard.event.HapticEvent
import helium314.keyboard.keyboard.internal.KeyboardIconsSet
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.common.isValidNumber
import helium314.keyboard.latin.database.ClipboardDao
import helium314.keyboard.latin.databinding.ClipboardSuggestionBinding
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.InputTypeUtils
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.ToolbarKey
import helium314.keyboard.latin.utils.prefs
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class ClipboardHistoryManager(
        private val latinIME: LatinIME
) : ClipboardManager.OnPrimaryClipChangedListener {

    private lateinit var clipboardManager: ClipboardManager
    private var clipboardSuggestionView: View? = null
    private var clipboardDao: ClipboardDao? = null
    private var tempPrimaryClip = false
    private var lastAutoMathClipId: Long? = null
    private var lastAutoMathClipText: String? = null
    private var ignoreNextPrimaryClipText: String? = null
    private var ignoreNextPrimaryClipUntilMs: Long = 0L
    private val deletionController = ClipboardDeletionController(deletedClipSuppressor)
    var onBatchDeletedListener: ((deletedCount: Int) -> Unit)? = null

    fun onCreate() {
        clipboardManager = latinIME.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboardManager.addPrimaryClipChangedListener(this)
        clipboardDao = ClipboardDao.getInstance(latinIME)
        if (latinIME.mSettings.current.mClipboardHistoryEnabled)
            fetchPrimaryClip()
    }

    fun onDestroy() {
        discardPendingUndo()
        clipboardManager.removePrimaryClipChangedListener(this)
    }

    override fun onPrimaryClipChanged() {
        // Make sure we read clipboard content only if history settings is set
        if (latinIME.mSettings.current.mClipboardHistoryEnabled) {
            fetchPrimaryClip()
            dontShowCurrentSuggestion = false
        }
    }

    // todo for later
    //  setting whether to store sensitive clip data?
    //  care about other clip items than first?
    private fun fetchPrimaryClip() {
        if (tempPrimaryClip) return // avoid updating history
        val clipData = try { clipboardManager.primaryClip } catch (e: Exception) { return } ?: return
        if (clipData.itemCount == 0) return
        val clipItem = clipData.getItemAt(0) ?: return
        val description = clipData.description ?: return
        val rawSystemTimestamp = ClipboardManagerCompat.getRawClipTimestamp(clipData)
        val timeStamp = if (rawSystemTimestamp > 0L) rawSystemTimestamp else System.currentTimeMillis()

        if (description.hasMimeType("text/*")) {
            val content = clipItem.coerceToText(latinIME)
            if (TextUtils.isEmpty(content)) return
            val text = content.toString()
            if (text == ignoreNextPrimaryClipText && SystemClock.elapsedRealtime() <= ignoreNextPrimaryClipUntilMs) {
                ignoreNextPrimaryClipText = null
                return
            }
            if (deletionController.suppressor.shouldSuppressTextClip(text, rawSystemTimestamp)) {
                return
            }
            clipboardDao?.addClip(timeStamp, false, text)
        } else if (maySaveFromUri(clipItem.uri, latinIME)) {
            if (deletionController.suppressor.shouldSuppressUriClip(rawSystemTimestamp)) {
                return
            }
            clipboardDao?.addClipUri(timeStamp, false, clipItem.uri, description, latinIME)
        }
    }

    private fun readCurrentPrimaryClipInfo(): Pair<String?, Long> {
        if (!::clipboardManager.isInitialized) return null to 0L
        return try {
            val clipData = clipboardManager.primaryClip ?: return null to 0L
            if (clipData.itemCount == 0) return null to 0L
            val rawTimestamp = ClipboardManagerCompat.getRawClipTimestamp(clipData)
            val clipItem = clipData.getItemAt(0)
            val primaryText = if (clipItem != null && clipData.description?.hasMimeType("text/*") == true) {
                clipItem.coerceToText(latinIME)?.toString()?.takeIf { it.isNotEmpty() }
            } else {
                null
            }
            primaryText to rawTimestamp
        } catch (e: Exception) {
            Log.w(TAG, "could not inspect primary clip", e)
            null to 0L
        }
    }

    private fun clearSystemPrimaryClipSafely() {
        if (!::clipboardManager.isInitialized) return
        tempPrimaryClip = true
        try {
            ClipboardManagerCompat.clearPrimaryClip(clipboardManager)
        } catch (e: Exception) {
            Log.w(TAG, "could not clear primary clip", e)
        } finally {
            tempPrimaryClip = false
        }
        removeClipboardSuggestion()
    }

    fun getPrimaryClipIfText(): String? {
        if (tempPrimaryClip) return null // avoid updating history
        val clipData = clipboardManager.primaryClip ?: return null
        if (clipData.itemCount == 0) return null
        val clipItem = clipData.getItemAt(0) ?: return null
        return if (clipData.description?.hasMimeType("text/*") == true)
            clipItem.coerceToText(latinIME).toString().takeIf { it.isNotEmpty() }
        else null
    }

    // fallback method because in some apps there is no supported mime type and commitContend does nothing,
    // but KeyEvent.KEYCODE_PASTE for pasting from primary clip works fine
    // (actually we do change the primary clip, but (try to) revert immediately)
    fun pasteWithoutChangingClips(content: InputContentInfoCompat) {
        Log.d(TAG, "trying fallback pasting with system clipboard")
        val primaryClip = clipboardManager.primaryClip
        val tempClip = ClipData(content.description, ClipData.Item(content.contentUri))
        tempPrimaryClip = true
        clipboardManager.setPrimaryClip(tempClip)
        latinIME.onEvent(Event.createSoftwareKeypressEvent(KeyCode.CLIPBOARD_PASTE, 0,
            Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false))
        tempPrimaryClip = false
        if (primaryClip == null)
            return
        // we need to wait a little before switching back to the original primary clip
        // a. it can happen that we switch back before the pasting has started, in that case we only past the primary clip
        // b. if we switch while the clip is pasted, it might crash the app (tested with joplin and logseq)
        // todo: replacing the current primary clip is far from ideal, try finding a different way
        GlobalScope.launch {
            delay(500)
            try {
                clipboardManager.setPrimaryClip(primaryClip)
            } catch (e: Exception) {
                Log.i(TAG, "could not go back to old primary clip", e)
                // happens wen the clip was a file
                // try to find it in out clipboard entries
                val clip = clipboardDao?.getAll()?.firstOrNull { it.timeStamp == ClipboardManagerCompat.getClipTimestamp(primaryClip) }
                if (clip?.filename != null)
                    clipboardManager.setPrimaryClip(ClipData(
                        ClipDescription(clip.text, clip.mimeTypes?.toTypedArray()),
                        ClipData.Item(clip.getContentUri(latinIME))
                    ))
                else if (clip != null)
                    clipboardManager.setPrimaryClip(ClipData(
                        ClipDescription("", arrayOf("text/*")),
                        ClipData.Item(clip.text)
                    ))
            }
        }
    }

    @JvmOverloads
    fun copyMathResult(rawNumber: String, replaceLastAutoCopy: Boolean = false) {
        if (rawNumber.isEmpty()) return
        val now = System.currentTimeMillis()
        var clipTimestamp = now
        val cm = if (::clipboardManager.isInitialized) {
            clipboardManager
        } else {
            try {
                latinIME.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            } catch (_: Throwable) {
                null
            }
        }
        if (cm != null) {
            ignoreNextPrimaryClipText = rawNumber
            ignoreNextPrimaryClipUntilMs = SystemClock.elapsedRealtime() + AUTO_COPY_ECHO_SUPPRESS_MS
            try {
                val clip = ClipData.newPlainText(MATH_CLIP_LABEL, rawNumber)
                cm.setPrimaryClip(clip)
                val currentClip = cm.primaryClip
                val rawSystemTimestamp = if (currentClip != null) {
                    ClipboardManagerCompat.getRawClipTimestamp(currentClip)
                } else {
                    0L
                }
                if (rawSystemTimestamp > 0L) {
                    clipTimestamp = rawSystemTimestamp
                }
            } catch (e: Throwable) {
                Log.w(TAG, "could not copy math result to system clipboard", e)
            }
        }
        val historyEnabled = try {
            latinIME.mSettings.current.mClipboardHistoryEnabled
        } catch (_: Throwable) {
            false
        }
        if (!historyEnabled) return
        val dao = clipboardDao ?: return
        val previousId = lastAutoMathClipId
        val previousText = lastAutoMathClipText
        val newId = if (replaceLastAutoCopy && previousId != null && previousText != null) {
            dao.replaceClipTextById(previousId, previousText, rawNumber, clipTimestamp)
        } else {
            dao.addOrUpdateClipReturningId(clipTimestamp, false, rawNumber)
        }
        lastAutoMathClipId = newId
        lastAutoMathClipText = rawNumber
        dontShowCurrentSuggestion = false
    }

    fun toggleClipPinned(id: Long) {
        clipboardDao?.togglePinned(id)
    }

    private fun handleDeletedEntries(
        deleted: List<ClipboardHistoryEntry>,
        primaryText: String?,
        rawPrimaryTimestamp: Long,
        forceClearPrimaryClip: Boolean = false
    ): Int {
        if (deleted.isEmpty()) {
            if (forceClearPrimaryClip) clearSystemPrimaryClipSafely()
            return 0
        }
        val snapshots = deleted.map { ClipSnapshot.fromEntry(it) }
        if (lastAutoMathClipId != null && deleted.any { it.id == lastAutoMathClipId }) {
            lastAutoMathClipId = null
            lastAutoMathClipText = null
        }
        val discarded = deletionController.stageDeletedBatch(snapshots)
        if (discarded.isNotEmpty()) {
            clipboardDao?.deleteDeferredFiles(discarded)
        }
        if (forceClearPrimaryClip || DeletedClipSuppressor.matchesPrimaryClip(snapshots, primaryText, rawPrimaryTimestamp)) {
            clearSystemPrimaryClipSafely()
        }
        onBatchDeletedListener?.invoke(snapshots.size)
        return snapshots.size
    }

    fun clearHistory() {
        val (primaryText, rawPrimaryTimestamp) = readCurrentPrimaryClipInfo()
        val deleted = clipboardDao?.clearNonPinned(deleteFiles = false).orEmpty()
        handleDeletedEntries(deleted, primaryText, rawPrimaryTimestamp, forceClearPrimaryClip = true)
    }

    fun canRemove(index: Int) = clipboardDao?.isPinned(index) == false

    fun removeEntry(index: Int): Int {
        if (!canRemove(index)) return 0
        val (primaryText, rawPrimaryTimestamp) = readCurrentPrimaryClipInfo()
        val deleted = clipboardDao?.deleteClipAtReturning(index, deleteFiles = false) ?: return 0
        return handleDeletedEntries(listOf(deleted), primaryText, rawPrimaryTimestamp)
    }

    fun removeEntryById(id: Long): Int = removeEntriesByIds(listOf(id))

    fun removeEntriesByIds(ids: Collection<Long>): Int {
        if (ids.isEmpty()) return 0
        val (primaryText, rawPrimaryTimestamp) = readCurrentPrimaryClipInfo()
        val deleted = clipboardDao?.deleteEntriesByIds(ids, deleteFiles = false, notifyListener = true).orEmpty()
        return handleDeletedEntries(deleted, primaryText, rawPrimaryTimestamp)
    }

    fun undoLastDelete(): Int {
        val toRestore = deletionController.consumeUndoBatch()
        if (toRestore.isEmpty()) return 0
        return clipboardDao?.restoreEntries(toRestore)?.size ?: 0
    }

    fun discardPendingUndo() {
        val discarded = deletionController.discardPendingUndo()
        if (discarded.isNotEmpty()) {
            clipboardDao?.deleteDeferredFiles(discarded)
        }
    }

    fun getAllHistorySnapshots(): List<ClipSnapshot> =
        clipboardDao?.getAll()?.map { ClipSnapshot.fromEntry(it) } ?: emptyList()

    fun sortHistoryEntries() {
        clipboardDao?.sort()
    }

    // We do not want to update history while user is visualizing it, so we check retention only
    // when history is about to be shown
    fun prepareClipboardHistory() = clipboardDao?.clearOldClips(true)

    fun getHistorySize() = clipboardDao?.count() ?: 0

    fun getHistoryEntry(position: Int) = clipboardDao?.getAt(position)

    fun getHistoryEntryContent(id: Long) = clipboardDao?.get(id)

    fun setHistoryChangeListener(listener: ClipboardDao.Listener?) {
        clipboardDao?.listener = listener
    }

    private fun isClipSensitive(inputType: Int): Boolean {
        ClipboardManagerCompat.getClipSensitivity(clipboardManager.primaryClip?.description)?.let { return it }
        return InputTypeUtils.isPasswordInputType(inputType)
    }

    fun getClipboardSuggestionView(editorInfo: EditorInfo?, parent: ViewGroup?): View? {
        // maybe no need to create a new view
        // but a cache has to consider a few possible changes, so better don't implement without need
        clipboardSuggestionView = null

        // get the content, or return null
        if (!latinIME.mSettings.current.mSuggestClipboardContent) return null
        if (dontShowCurrentSuggestion) return null
        if (parent == null) return null
        val clipData = try { clipboardManager.primaryClip } catch (e: Exception) { return null } ?: return null
        if (clipData.itemCount == 0) return null
        val clipItem = clipData.getItemAt(0) ?: return null
        val hasText = clipData.description?.hasMimeType("text/*") == true
        val hasImage = clipData.description?.hasMimeType("image/*") == true && clipItem.uri != null
        if (!hasText && !hasImage) return null
        val rawSystemTimestamp = ClipboardManagerCompat.getRawClipTimestamp(clipData)
        val timeStamp = if (rawSystemTimestamp > 0L) rawSystemTimestamp else System.currentTimeMillis()
        if (System.currentTimeMillis() - timeStamp > RECENT_TIME_MILLIS) return null
        val content = clipItem.coerceToText(latinIME)
        if (hasText && !TextUtils.isEmpty(content) &&
            deletionController.suppressor.shouldSuppressTextClip(content.toString(), rawSystemTimestamp)) {
            return null
        }
        if (hasImage && !hasText && deletionController.suppressor.shouldSuppressUriClip(rawSystemTimestamp)) {
            return null
        }

        // create the view
        val binding = ClipboardSuggestionBinding.inflate(LayoutInflater.from(latinIME), parent, false)
        val textView = binding.clipboardSuggestionText
        val clipIcon = KeyboardIconsSet.instance.getIconDrawable(ToolbarKey.PASTE.name.lowercase())
        clipIcon?.setBounds(0, 0, textView.lineHeight, textView.lineHeight) // scale the icon to the text
        textView.setCompoundDrawablesRelative(clipIcon, null, null, null)
        val inputType = editorInfo?.inputType ?: InputType.TYPE_NULL
        if (hasText) {
            if (TextUtils.isEmpty(content)) return null
            if (InputTypeUtils.isNumberInputType(inputType) && !content.isValidNumber()) return null
            val shortenedContent = content.take(200) // for display only
            KeyboardTypeface.applyToTextView(textView)
            textView.text = (if (isClipSensitive(inputType)) "*".repeat(shortenedContent.length) else shortenedContent)
        }
        val onClickListener = View.OnClickListener {
            dontShowCurrentSuggestion = true
            if (hasText) latinIME.onTextInput(content.toString())
            else latinIME.onEvent(Event.createSoftwareKeypressEvent(KeyCode.CLIPBOARD_PASTE, 0,
                Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false))
            AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(KeyCode.NOT_SPECIFIED, it, HapticEvent.KEY_PRESS)
            binding.root.isGone = true
        }
        textView.setOnClickListener(onClickListener)

        if (hasImage) {
            if (InputTypeUtils.isNumberInputType(inputType)) return null
            val imageView = binding.clipboardSuggestionImage
            imageView.isVisible = true
            try {
                imageView.setImageURI(clipItem.uri)
            } catch (e: Exception) {
                Log.w(TAG, "error setting clipboard image", e) // happens with SecurityException: Permission Denial
                return null
            }
            imageView.setOnClickListener(onClickListener)
        }

        val closeButton = binding.clipboardSuggestionClose
        closeButton.setImageDrawable(KeyboardIconsSet.instance.getIconDrawable(ToolbarKey.CLOSE_HISTORY.name.lowercase()))
        // don't, because this makes the button harder to hit (but the size is nice)
        // closeButton.layoutParams.width = textView.lineHeight // scale the icon to the text
        // closeButton.layoutParams.height = textView.lineHeight
        // just shrink the image a little, but don't change button size
        closeButton.scaleX = 0.8f
        closeButton.scaleY = 0.8f
        closeButton.setOnClickListener { removeClipboardSuggestion() }

        val colors = latinIME.mSettings.current.mColors
        textView.setTextColor(colors.get(ColorType.KEY_TEXT))
        clipIcon?.let { colors.setColor(it, ColorType.CLIPBOARD_SUGGESTION_ICON) }
        colors.setColor(closeButton, ColorType.REMOVE_SUGGESTION_ICON)
        colors.setBackground(binding.root, ColorType.CLIPBOARD_SUGGESTION_BACKGROUND)

        clipboardSuggestionView = binding.root
        return clipboardSuggestionView
    }

    private fun removeClipboardSuggestion() {
        dontShowCurrentSuggestion = true
        val csv = clipboardSuggestionView ?: return
        if (csv.parent != null && !csv.isGone) {
            // clipboard view is shown ->
            latinIME.setNeutralSuggestionStrip()
            latinIME.mHandler.postResumeSuggestions(false)
        }
        csv.isGone = true
    }

    companion object {
        private val TAG = "ClipboardHistoryManager"
        private const val MATH_CLIP_LABEL = "KeyVN"
        private const val AUTO_COPY_ECHO_SUPPRESS_MS = 1500L

        // Process-wide suppressor so deleted system clips cannot resurrect across IME restarts
        private val deletedClipSuppressor = DeletedClipSuppressor()

        // avoid showing the current suggestion because it has been dismissed or pasted
        private var dontShowCurrentSuggestion: Boolean = false

        const val RECENT_TIME_MILLIS = 3 * 60 * 1000L // 3 minutes (for clipboard suggestions)

        private fun maySaveFromUri(uri: Uri?, context: Context): Boolean {
            val maxSize = context.prefs().getInt(Settings.PREF_CLIPBOARD_FILES_SIZE_LIMIT, Defaults.PREF_CLIPBOARD_FILES_SIZE_LIMIT)
            val saveUriData = context.prefs().getBoolean(Settings.PREF_CLIPBOARD_USE_FILES, Defaults.PREF_CLIPBOARD_USE_FILES)
            if (uri == null || !saveUriData) return false
            try {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null).use {
                    if (it?.moveToFirst() != true) return false
                    val size = it.getLong(0)
                    return size <= maxSize * 1000000 // maxSize is megabytes
                }
            } catch (e: Exception) {
                Log.w(TAG, "error checking clip size", e) // happens with SecurityException: Permission Denial
                return false
            }
        }
    }
}
