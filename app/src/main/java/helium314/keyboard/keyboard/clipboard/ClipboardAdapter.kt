// SPDX-License-Identifier: GPL-3.0-only

package helium314.keyboard.keyboard.clipboard

import android.annotation.SuppressLint
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.recyclerview.widget.RecyclerView
import helium314.keyboard.latin.ClipboardHistoryEntry
import helium314.keyboard.latin.ClipboardHistoryManager
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.isDarkColor

class ClipboardAdapter(
       val clipboardLayoutParams: ClipboardLayoutParams,
       val keyEventListener: OnKeyEventListener
) : RecyclerView.Adapter<ClipboardAdapter.ViewHolder>() {

    var clipboardHistoryManager: ClipboardHistoryManager? = null

    var pinnedIconResId = 0
    var itemBackgroundId = 0
    var itemTypeFace: Typeface? = null
    var itemTextColor = 0
    var itemTextSize = 0f

    var isSelectionMode: Boolean = false
    var selectedIds: Set<Long> = emptySet()

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.clipboard_entry_key, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.setContent(getItem(position))
    }

    private fun getItem(position: Int) = clipboardHistoryManager?.getHistoryEntry(position)

    override fun getItemCount() = clipboardHistoryManager?.getHistorySize() ?: 0

    inner class ViewHolder(
            view: View
    ) : RecyclerView.ViewHolder(view), View.OnClickListener, View.OnTouchListener, View.OnLongClickListener {

        private val pinnedIconView: ImageView
        private val contentTextView: TextView
        private val contentImageView: ImageView
        private val checkboxView: ImageView
        private val quickDeleteView: ImageView
        private val selectedForeground: GradientDrawable

        init {
            val colors = Settings.getValues().mColors
            val density = view.resources.displayMetrics.density
            val isDark = isDarkColor(colors.get(ColorType.KEY_BACKGROUND))

            selectedForeground = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 8f * density
                setColor(if (isDark) Color.argb(60, 37, 99, 235) else Color.argb(34, 37, 99, 235))
                setStroke((2f * density).toInt().coerceAtLeast(2), BRAND_BLUE)
            }

            view.apply {
                setOnClickListener(this@ViewHolder)
                setOnTouchListener(this@ViewHolder)
                setOnLongClickListener(this@ViewHolder)
                setBackgroundResource(itemBackgroundId)
                isHapticFeedbackEnabled = false
            }
            colors.setBackground(view, ColorType.KEY_BACKGROUND)
            pinnedIconView = view.findViewById<ImageView>(R.id.clipboard_entry_pinned_icon).apply {
                visibility = View.GONE
                setImageResource(pinnedIconResId)
            }
            contentTextView = view.findViewById<TextView>(R.id.clipboard_entry_text_content).apply {
                typeface = itemTypeFace
                setTextColor(itemTextColor)
                setTextSize(TypedValue.COMPLEX_UNIT_PX, itemTextSize)
            }
            contentImageView = view.findViewById(R.id.clipboard_entry_image_content)
            checkboxView = view.findViewById(R.id.clipboard_entry_checkbox)
            quickDeleteView = view.findViewById<ImageView>(R.id.clipboard_entry_quick_delete).apply {
                setColorFilter(ColorUtils.setAlphaComponent(itemTextColor, 125))
                setOnClickListener {
                    val clipId = itemView.tag as? Long ?: return@setOnClickListener
                    keyEventListener.onKeyDown(clipId)
                    keyEventListener.onQuickDelete(clipId)
                }
            }
            clipboardLayoutParams.setItemProperties(view)
            colors.setColor(pinnedIconView, ColorType.CLIPBOARD_PIN)
        }

        fun setContent(historyEntry: ClipboardHistoryEntry?) {
            if (historyEntry == null) return
            itemView.tag = historyEntry.id
            if (historyEntry.filename != null) {
                historyEntry.setImageAndDescription(contentImageView, contentTextView)
            } else {
                contentTextView.text = historyEntry.text?.take(1000) // truncate displayed text for performance reasons
            }
            pinnedIconView.visibility = if (historyEntry.isPinned) View.VISIBLE else View.GONE
            contentImageView.visibility = if (historyEntry.filename != null) View.VISIBLE else View.GONE
            contentTextView.visibility = if (contentTextView.text.isNullOrEmpty()) View.GONE else View.VISIBLE

            val isSelected = isSelectionMode && historyEntry.id in selectedIds
            (itemView as? FrameLayout)?.foreground = if (isSelected) selectedForeground else null

            if (isSelectionMode) {
                quickDeleteView.visibility = View.GONE
                checkboxView.visibility = View.VISIBLE
                if (isSelected) {
                    checkboxView.setImageResource(R.drawable.ic_clipboard_check_selected)
                    checkboxView.clearColorFilter()
                } else {
                    checkboxView.setImageResource(R.drawable.ic_clipboard_check_unselected)
                    checkboxView.setColorFilter(ColorUtils.setAlphaComponent(itemTextColor, 130))
                }
            } else {
                checkboxView.visibility = View.GONE
                quickDeleteView.visibility = if (historyEntry.isPinned) View.GONE else View.VISIBLE
            }
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouch(view: View, event: MotionEvent): Boolean {
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                (view.tag as? Long)?.let { keyEventListener.onKeyDown(it) }
            }
            return false
        }

        override fun onClick(view: View) {
            (view.tag as? Long)?.let { keyEventListener.onKeyUp(it) }
        }

        override fun onLongClick(view: View): Boolean {
            val clipId = view.tag as? Long ?: return false
            if (isSelectionMode) {
                keyEventListener.onKeyUp(clipId)
                return true
            }
            clipboardHistoryManager?.toggleClipPinned(clipId)
            return true
        }
    }

    companion object {
        private const val BRAND_BLUE = 0xFF2563EB.toInt()
    }
}
