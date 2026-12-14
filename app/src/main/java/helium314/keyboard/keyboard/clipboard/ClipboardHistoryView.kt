// SPDX-License-Identifier: GPL-3.0-only

package helium314.keyboard.keyboard.clipboard

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.util.TypedValue
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import helium314.keyboard.event.HapticEvent
import helium314.keyboard.keyboard.KeyboardActionListener
import helium314.keyboard.keyboard.KeyboardElement
import helium314.keyboard.keyboard.KeyboardLayoutSet
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.KeyboardTypeface
import helium314.keyboard.keyboard.MainKeyboardView
import helium314.keyboard.keyboard.PointerTracker
import helium314.keyboard.keyboard.internal.KeyDrawParams
import helium314.keyboard.keyboard.internal.KeyVisualAttributes
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.ClipboardDeletionController
import helium314.keyboard.latin.ClipboardHistoryManager
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.database.ClipboardDao
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.ResourceUtils
import helium314.keyboard.latin.utils.ToolbarKey
import helium314.keyboard.latin.utils.createToolbarKey
import helium314.keyboard.latin.utils.getEnabledClipboardToolbarKeys
import helium314.keyboard.latin.utils.isDarkColor
import helium314.keyboard.latin.utils.onClickToolbarKey
import helium314.keyboard.latin.utils.onLongClickToolbarKey
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.utils.setToolbarButtonsActivatedStateOnPrefChange

@SuppressLint("CustomViewStyleable")
class ClipboardHistoryView @JvmOverloads constructor(
        context: Context,
        attrs: AttributeSet?,
        defStyle: Int = R.attr.clipboardHistoryViewStyle
) : LinearLayout(context, attrs, defStyle), View.OnClickListener,
    ClipboardDao.Listener, OnKeyEventListener,
    View.OnLongClickListener, SharedPreferences.OnSharedPreferenceChangeListener {

    private val clipboardLayoutParams = ClipboardLayoutParams(context)
    private val pinIconId: Int
    private val keyBackgroundId: Int

    private lateinit var clipboardContentContainer: LinearLayout
    private lateinit var selectionBar: LinearLayout
    private lateinit var selectUnpinnedButton: TextView
    private lateinit var deleteSelectedButton: TextView
    private lateinit var cancelSelectionButton: TextView
    private lateinit var undoBar: LinearLayout
    private lateinit var undoMessageView: TextView
    private lateinit var undoActionButton: TextView
    private var selectModeButton: ImageButton? = null

    private lateinit var clipboardRecyclerView: ClipboardHistoryRecyclerView
    private lateinit var placeholderView: TextView
    private val toolbarKeys = mutableListOf<ImageButton>()
    private lateinit var clipboardAdapter: ClipboardAdapter

    private val selectionController = ClipboardDeletionController()
    private val undoDismissRunnable = Runnable { hideUndoBar(discardPending = true) }

    lateinit var keyboardActionListener: KeyboardActionListener
    private lateinit var clipboardHistoryManager: ClipboardHistoryManager

    init {
        val clipboardViewAttr = context.obtainStyledAttributes(attrs,
                R.styleable.ClipboardHistoryView, defStyle, R.style.ClipboardHistoryView)
        pinIconId = clipboardViewAttr.getResourceId(R.styleable.ClipboardHistoryView_iconPinnedClip, 0)
        clipboardViewAttr.recycle()
        @SuppressLint("UseKtx") // suggestion does not work
        val keyboardViewAttr = context.obtainStyledAttributes(attrs, R.styleable.KeyboardView, defStyle, R.style.KeyboardView)
        keyBackgroundId = keyboardViewAttr.getResourceId(R.styleable.KeyboardView_keyBackground, 0)
        keyboardViewAttr.recycle()
        fitsSystemWindows = true
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val res = context.resources
        // The main keyboard expands to the entire this {@link KeyboardView}.
        val width = ResourceUtils.getKeyboardWidth(context, Settings.getValues()) + paddingLeft + paddingRight
        val height = ResourceUtils.getSecondaryKeyboardHeight(res, Settings.getValues()) + paddingTop + paddingBottom
        setMeasuredDimension(width, height)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun initialize() { // needs to be delayed for access to ClipboardStrip, which is not a child of this view
        if (this::clipboardAdapter.isInitialized) return
        val colors = Settings.getValues().mColors
        clipboardAdapter = ClipboardAdapter(clipboardLayoutParams, this).apply {
            itemBackgroundId = keyBackgroundId
            pinnedIconResId = pinIconId
        }
        clipboardContentContainer = findViewById(R.id.clipboard_content_container)
        selectionBar = findViewById(R.id.clipboard_selection_bar)
        selectUnpinnedButton = findViewById(R.id.clipboard_select_unpinned_btn)
        deleteSelectedButton = findViewById(R.id.clipboard_delete_selected_btn)
        cancelSelectionButton = findViewById(R.id.clipboard_cancel_selection_btn)
        undoBar = findViewById(R.id.clipboard_undo_bar)
        undoMessageView = findViewById(R.id.clipboard_undo_message)
        undoActionButton = findViewById(R.id.clipboard_undo_action_btn)

        selectUnpinnedButton.setOnClickListener {
            playButtonFeedback()
            if (!::clipboardHistoryManager.isInitialized) return@setOnClickListener
            selectionController.toggleSelectUnpinned(clipboardHistoryManager.getAllHistorySnapshots())
            syncAdapterSelectionState()
            clipboardAdapter.notifyDataSetChanged()
            updateSelectionBar()
        }
        deleteSelectedButton.setOnClickListener {
            playButtonFeedback()
            if (!::clipboardHistoryManager.isInitialized) return@setOnClickListener
            val idsToDelete = selectionController.selectedIds.toList()
            if (idsToDelete.isEmpty()) return@setOnClickListener
            exitSelectionMode(notifyAdapter = false)
            clipboardHistoryManager.removeEntriesByIds(idsToDelete)
        }
        cancelSelectionButton.setOnClickListener {
            playButtonFeedback()
            exitSelectionMode(notifyAdapter = true)
        }
        undoActionButton.setOnClickListener {
            playButtonFeedback()
            hideUndoBar(discardPending = false)
            if (::clipboardHistoryManager.isInitialized) {
                clipboardHistoryManager.undoLastDelete()
            }
        }

        placeholderView = findViewById(R.id.clipboard_empty_view)
        clipboardRecyclerView = findViewById<ClipboardHistoryRecyclerView>(R.id.clipboard_list).apply {
            val colCount = resources.getInteger(R.integer.config_clipboard_keyboard_col_count)
            layoutManager = StaggeredGridLayoutManager(colCount, StaggeredGridLayoutManager.VERTICAL)
            @Suppress("deprecation") // "no cache" should be fine according to warning in https://developer.android.com/reference/android/view/ViewGroup#setPersistentDrawingCache(int)
            persistentDrawingCache = PERSISTENT_NO_CACHE
            placeholderView = this@ClipboardHistoryView.placeholderView
        }
        clipboardLayoutParams.setListProperties(clipboardContentContainer)

        val clipboardStrip = KeyboardSwitcher.getInstance().clipboardStrip!!
        val enabledKeys = getEnabledClipboardToolbarKeys(context.prefs())
        val multiSelectBtn = createSelectModeButton()
        selectModeButton = multiSelectBtn
        var insertedSelectBtn = false

        enabledKeys.forEach {
            if (it == ToolbarKey.CLOSE_HISTORY && !insertedSelectBtn) {
                clipboardStrip.addView(multiSelectBtn)
                toolbarKeys.add(multiSelectBtn)
                insertedSelectBtn = true
            }
            val key = createToolbarKey(context, it)
            clipboardStrip.addView(key)
            key.setOnClickListener(this@ClipboardHistoryView)
            key.setOnLongClickListener(this@ClipboardHistoryView)
            colors.setColor(key, ColorType.TOOL_BAR_KEY)
            colors.setBackground(key, ColorType.STRIP_BACKGROUND)
            toolbarKeys.add(key)
        }
        if (!insertedSelectBtn) {
            clipboardStrip.addView(multiSelectBtn)
            toolbarKeys.add(multiSelectBtn)
        }
        applyActionBarTheme()
    }

    private fun createSelectModeButton(): ImageButton {
        return ImageButton(context, null, R.attr.suggestionWordStyle).apply {
            scaleType = ImageView.ScaleType.CENTER
            tag = TAG_SELECT_MODE_BUTTON
            contentDescription = context.getString(R.string.clipboard_select_mode)
            setImageResource(R.drawable.ic_clipboard_select_mode)
            setOnClickListener {
                playButtonFeedback()
                toggleSelectionMode()
            }
        }
    }

    private fun playButtonFeedback() {
        if (::keyboardActionListener.isInitialized) {
            keyboardActionListener.onPressKey(KeyCode.NOT_SPECIFIED, 0, 1, HapticEvent.KEY_PRESS)
            keyboardActionListener.onReleaseKey(KeyCode.NOT_SPECIFIED, false)
        }
    }

    private fun toggleSelectionMode() {
        if (!::clipboardHistoryManager.isInitialized) return
        if (!selectionController.isSelectionMode && clipboardHistoryManager.getHistorySize() == 0) {
            return
        }
        if (selectionController.isSelectionMode) {
            exitSelectionMode(notifyAdapter = true)
        } else {
            hideUndoBar(discardPending = true)
            selectionController.enterSelectionMode()
            syncAdapterSelectionState()
            selectionBar.visibility = View.VISIBLE
            updateSelectionBar()
            updateSelectModeButtonAppearance()
            clipboardAdapter.notifyDataSetChanged()
        }
    }

    private fun exitSelectionMode(notifyAdapter: Boolean) {
        val wasActive = selectionController.isSelectionMode
        selectionController.exitSelectionMode()
        if (this::clipboardAdapter.isInitialized) {
            syncAdapterSelectionState()
            if (notifyAdapter && wasActive) {
                clipboardAdapter.notifyDataSetChanged()
            }
        }
        if (this::selectionBar.isInitialized) {
            selectionBar.visibility = View.GONE
        }
        updateSelectModeButtonAppearance()
    }

    private fun syncAdapterSelectionState() {
        clipboardAdapter.isSelectionMode = selectionController.isSelectionMode
        clipboardAdapter.selectedIds = selectionController.selectedIds.toSet()
    }

    private fun updateSelectModeButtonAppearance() {
        val btn = selectModeButton ?: return
        val colors = Settings.getValues().mColors
        val isDark = isDarkColor(colors.get(ColorType.MAIN_BACKGROUND))
        if (selectionController.isSelectionMode) {
            val activeTint = if (isDark) BRAND_BLUE_DARK else BRAND_BLUE
            btn.setColorFilter(activeTint)
            val density = resources.displayMetrics.density
            btn.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 8f * density
                setColor(if (isDark) Color.argb(64, 37, 99, 235) else Color.argb(38, 37, 99, 235))
            }
        } else {
            btn.clearColorFilter()
            colors.setColor(btn, ColorType.TOOL_BAR_KEY)
            colors.setBackground(btn, ColorType.STRIP_BACKGROUND)
        }
    }

    private fun applyActionBarTheme() {
        if (!this::selectionBar.isInitialized) return
        val colors = Settings.getValues().mColors
        val isDark = isDarkColor(colors.get(ColorType.MAIN_BACKGROUND))
        val keyTextColor = colors.get(ColorType.KEY_TEXT)
        val density = resources.displayMetrics.density
        val pillRadius = 15f * density
        val neutralPillBg = if (isDark) Color.argb(46, 255, 255, 255) else Color.argb(24, 0, 0, 0)
        val accentText = if (isDark) BRAND_BLUE_DARK else BRAND_BLUE

        selectUnpinnedButton.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = pillRadius
            setColor(neutralPillBg)
        }
        selectUnpinnedButton.setTextColor(accentText)

        cancelSelectionButton.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = pillRadius
            setColor(neutralPillBg)
        }
        cancelSelectionButton.setTextColor(keyTextColor)

        undoBar.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 10f * density
            setColor(if (isDark) 0xFF2C2C2E.toInt() else 0xFF1E293B.toInt())
            if (isDark) {
                setStroke((1f * density).toInt().coerceAtLeast(1), 0xFF48484A.toInt())
            }
        }
        undoMessageView.setTextColor(Color.WHITE)
        undoActionButton.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 14f * density
            setColor(BRAND_BLUE)
        }
        undoActionButton.setTextColor(Color.WHITE)

        KeyboardTypeface.applyToTextView(selectUnpinnedButton)
        KeyboardTypeface.applyToTextView(deleteSelectedButton)
        KeyboardTypeface.applyToTextView(cancelSelectionButton)
        KeyboardTypeface.applyToTextView(undoMessageView)
        KeyboardTypeface.applyToTextView(undoActionButton)

        updateSelectModeButtonAppearance()
        updateSelectionBar()
    }

    private fun updateSelectionBar() {
        if (!this::selectionBar.isInitialized || !selectionController.isSelectionMode) return
        val entries = if (::clipboardHistoryManager.isInitialized) {
            clipboardHistoryManager.getAllHistorySnapshots()
        } else {
            emptyList()
        }
        selectionController.pruneSelection(entries.mapTo(HashSet(entries.size)) { it.id })
        val count = selectionController.selectedCount()
        val showDeselect = selectionController.shouldShowDeselect(entries)
        val hasUnpinned = entries.any { !it.isPinned }

        selectUnpinnedButton.text = context.getString(
            if (showDeselect) R.string.clipboard_deselect_all else R.string.clipboard_select_unpinned
        )
        val canToggleUnpinned = showDeselect || hasUnpinned
        selectUnpinnedButton.isEnabled = canToggleUnpinned
        selectUnpinnedButton.alpha = if (canToggleUnpinned) 1f else 0.45f

        deleteSelectedButton.text = context.getString(R.string.clipboard_delete_selected_count, count)
        val colors = Settings.getValues().mColors
        val isDark = isDarkColor(colors.get(ColorType.MAIN_BACKGROUND))
        val density = resources.displayMetrics.density
        if (count > 0) {
            deleteSelectedButton.isEnabled = true
            deleteSelectedButton.alpha = 1f
            deleteSelectedButton.setTextColor(Color.WHITE)
            deleteSelectedButton.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 15f * density
                setColor(if (isDark) DELETE_RED_DARK else DELETE_RED_LIGHT)
            }
        } else {
            deleteSelectedButton.isEnabled = false
            deleteSelectedButton.alpha = 0.45f
            deleteSelectedButton.setTextColor(colors.get(ColorType.KEY_TEXT))
            deleteSelectedButton.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 15f * density
                setColor(if (isDark) Color.argb(46, 255, 255, 255) else Color.argb(24, 0, 0, 0))
            }
        }
    }

    private fun showUndoBar(deletedCount: Int) {
        if (deletedCount <= 0 || !this::undoBar.isInitialized) return
        removeCallbacks(undoDismissRunnable)
        undoMessageView.text = context.getString(R.string.clipboard_deleted_count_message, deletedCount)
        undoBar.visibility = View.VISIBLE
        postDelayed(undoDismissRunnable, UNDO_DISPLAY_DURATION_MS)
    }

    private fun hideUndoBar(discardPending: Boolean) {
        removeCallbacks(undoDismissRunnable)
        if (this::undoBar.isInitialized) {
            undoBar.visibility = View.GONE
        }
        if (discardPending && ::clipboardHistoryManager.isInitialized) {
            clipboardHistoryManager.discardPendingUndo()
        }
    }

    private fun setupClipKey(params: KeyDrawParams) {
        clipboardAdapter.apply {
            itemBackgroundId = keyBackgroundId
            itemTypeFace = params.mTypeface
            itemTextColor = params.mTextColor
            itemTextSize = params.mLabelSize.toFloat()
        }
    }

    private fun setupToolbarKeys() {
        // set layout params
        val toolbarKeyLayoutParams = LayoutParams(resources.getDimensionPixelSize(R.dimen.config_suggestions_strip_edge_key_width), LayoutParams.MATCH_PARENT)
        toolbarKeys.forEach { it.layoutParams = toolbarKeyLayoutParams }
    }

    private fun setupBottomRowKeyboard(editorInfo: EditorInfo, listener: KeyboardActionListener) {
        val keyboardView = findViewById<MainKeyboardView>(R.id.bottom_row_keyboard)
        keyboardView.setKeyboardActionListener(listener)
        PointerTracker.switchTo(keyboardView)
        val kls = KeyboardLayoutSet.Builder.buildEmojiClipBottomRow(context, editorInfo)
        val keyboard = kls.getKeyboard(KeyboardElement.CLIPBOARD_BOTTOM_ROW)
        keyboardView.setKeyboard(keyboard)
    }

    fun setHardwareAcceleratedDrawingEnabled(enabled: Boolean) {
        if (!enabled) return
        setLayerType(LAYER_TYPE_HARDWARE, null)
    }

    fun startClipboardHistory(
            historyManager: ClipboardHistoryManager,
            keyVisualAttr: KeyVisualAttributes?,
            editorInfo: EditorInfo,
            keyboardActionListener: KeyboardActionListener
    ) {
        clipboardHistoryManager = historyManager
        initialize()
        setupToolbarKeys()
        exitSelectionMode(notifyAdapter = false)
        hideUndoBar(discardPending = false)
        applyActionBarTheme()

        historyManager.prepareClipboardHistory()
        historyManager.setHistoryChangeListener(this)
        historyManager.onBatchDeletedListener = { deletedCount ->
            post { showUndoBar(deletedCount) }
        }
        clipboardAdapter.clipboardHistoryManager = historyManager

        val params = KeyDrawParams()
        params.updateParams(clipboardLayoutParams.bottomRowKeyboardHeight, keyVisualAttr)
        val settings = Settings.getInstance()
        KeyboardTypeface.customTypeface()?.let { params.mTypeface = it }
        setupClipKey(params)
        setupBottomRowKeyboard(editorInfo, keyboardActionListener)

        placeholderView.apply {
            KeyboardTypeface.applyToTextView(this)
            setTextColor(params.mTextColor)
            setTextSize(TypedValue.COMPLEX_UNIT_PX, params.mLabelSize.toFloat() * 2)
        }
        val keyboardWidth = ResourceUtils.getKeyboardWidth(context, settings.current)
        clipboardContentContainer.layoutParams.width = keyboardWidth
        ClipboardLayoutParams(context).setListProperties(clipboardContentContainer)

        clipboardRecyclerView.apply {
            adapter = clipboardAdapter

            // set side padding
            val keyboardAttr = context.obtainStyledAttributes(
                null, R.styleable.Keyboard, R.attr.keyboardStyle, R.style.Keyboard)
            val leftPadding = (keyboardAttr.getFraction(R.styleable.Keyboard_keyboardLeftPadding,
                keyboardWidth, keyboardWidth, 0f)
                    * settings.current.mSidePaddingScale).toInt()
            val rightPadding = (keyboardAttr.getFraction(R.styleable.Keyboard_keyboardRightPadding,
                keyboardWidth, keyboardWidth, 0f)
                    * settings.current.mSidePaddingScale).toInt()
            keyboardAttr.recycle()
            setPadding(leftPadding, paddingTop, rightPadding, paddingBottom)
        }

        // absurd workaround so Android sets the correct color from stateList (depending on "activated")
        toolbarKeys.forEach {
            if (it.tag is ToolbarKey) {
                it.isEnabled = false
                it.isEnabled = true
            }
        }
    }

    fun stopClipboardHistory() {
        if (!this::clipboardAdapter.isInitialized) return
        hideUndoBar(discardPending = true)
        exitSelectionMode(notifyAdapter = false)
        clipboardRecyclerView.adapter = null
        clipboardHistoryManager.onBatchDeletedListener = null
        clipboardHistoryManager.setHistoryChangeListener(null)
        clipboardAdapter.clipboardHistoryManager = null
    }

    override fun onClick(view: View) {
        if (view.tag is ToolbarKey) {
            onClickToolbarKey(view) {
                keyboardActionListener.onCodeInput(it, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
            }
        }
    }

    override fun onLongClick(view: View): Boolean {
        if (view.tag is ToolbarKey) {
            onLongClickToolbarKey(view) { code, isRepeat ->
                keyboardActionListener.onCodeInput(code, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, isRepeat)
            }
            return true
        }
        return false
    }

    override fun onKeyDown(clipId: Long) {
        keyboardActionListener.onPressKey(KeyCode.NOT_SPECIFIED, 0, 1, HapticEvent.KEY_PRESS)
    }

    override fun onKeyUp(clipId: Long) {
        if (selectionController.isSelectionMode) {
            selectionController.toggleSelection(clipId)
            syncAdapterSelectionState()
            val pos = findPositionByClipId(clipId)
            if (pos >= 0) {
                clipboardAdapter.notifyItemChanged(pos)
            } else {
                clipboardAdapter.notifyDataSetChanged()
            }
            updateSelectionBar()
            keyboardActionListener.onReleaseKey(KeyCode.NOT_SPECIFIED, false)
            return
        }
        val clipContent = clipboardHistoryManager.getHistoryEntryContent(clipId)
        if (clipContent?.filename != null) keyboardActionListener.onContent(clipContent.getContentInfo(context))
        else keyboardActionListener.onTextInput(clipContent?.text)
        keyboardActionListener.onReleaseKey(KeyCode.NOT_SPECIFIED, false)
        if (Settings.getValues().mAlphaAfterClipHistoryEntry)
            keyboardActionListener.onCodeInput(KeyCode.ALPHA, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
    }

    override fun onQuickDelete(clipId: Long) {
        if (!::clipboardHistoryManager.isInitialized) return
        clipboardHistoryManager.removeEntryById(clipId)
        keyboardActionListener.onReleaseKey(KeyCode.NOT_SPECIFIED, false)
    }

    private fun findPositionByClipId(clipId: Long): Int {
        val count = clipboardHistoryManager.getHistorySize()
        for (i in 0 until count) {
            if (clipboardHistoryManager.getHistoryEntry(i)?.id == clipId) {
                return i
            }
        }
        return -1
    }

    override fun onClipInserted(position: Int) {
        clipboardAdapter.notifyItemInserted(position)
        clipboardRecyclerView.smoothScrollToPosition(position)
        if (selectionController.isSelectionMode) {
            updateSelectionBar()
        }
    }

    override fun onClipsRemoved(position: Int, count: Int) {
        clipboardAdapter.notifyItemRangeRemoved(position, count)
        if (selectionController.isSelectionMode) {
            syncAdapterSelectionState()
            updateSelectionBar()
            if (clipboardHistoryManager.getHistorySize() == 0) {
                exitSelectionMode(notifyAdapter = false)
            }
        }
    }

    override fun onClipMoved(oldPosition: Int, newPosition: Int) {
        clipboardAdapter.notifyItemMoved(oldPosition, newPosition)
        clipboardAdapter.notifyItemChanged(newPosition)
        if (newPosition < oldPosition) clipboardRecyclerView.smoothScrollToPosition(newPosition)
    }

    override fun onClipsChanged() {
        if (selectionController.isSelectionMode) {
            if (clipboardHistoryManager.getHistorySize() == 0) {
                exitSelectionMode(notifyAdapter = false)
            } else {
                updateSelectionBar()
            }
        }
        syncAdapterSelectionState()
        clipboardAdapter.notifyDataSetChanged()
    }

    override fun onSharedPreferenceChanged(prefs: SharedPreferences?, key: String?) {
        setToolbarButtonsActivatedStateOnPrefChange(KeyboardSwitcher.getInstance().clipboardStrip!!, key)

        // The setting can only be changed from a settings screen, but adding it to this listener seems necessary: https://github.com/HeliBorg/HeliBoard/pull/1903#issuecomment-3478424606
        if (::clipboardHistoryManager.isInitialized && key == Settings.PREF_CLIPBOARD_HISTORY_PINNED_FIRST) {
            // Ensure settings are reloaded first
            Settings.getInstance().onSharedPreferenceChanged(prefs, key)
            clipboardHistoryManager.sortHistoryEntries()
            clipboardAdapter.notifyDataSetChanged()
        }
    }

    companion object {
        private const val TAG_SELECT_MODE_BUTTON = "clipboard_select_mode_button"
        private const val UNDO_DISPLAY_DURATION_MS = 5000L
        private const val BRAND_BLUE = 0xFF2563EB.toInt()
        private const val BRAND_BLUE_DARK = 0xFF60A5FA.toInt()
        private const val DELETE_RED_LIGHT = 0xFFDC2626.toInt()
        private const val DELETE_RED_DARK = 0xFFEF4444.toInt()
    }
}
