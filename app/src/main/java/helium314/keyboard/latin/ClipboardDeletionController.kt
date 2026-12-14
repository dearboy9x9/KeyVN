// SPDX-License-Identifier: GPL-3.0-only

package helium314.keyboard.latin

import java.security.MessageDigest

/**
 * Immutable snapshot of a clipboard history entry used for safe batch deletion,
 * 1-tap Undo restoration, and deleted primary-clip resurrection suppression.
 */
data class ClipSnapshot(
    val id: Long,
    val timeStamp: Long,
    val isPinned: Boolean,
    val text: String?,
    val filename: String?,
    val mimeTypes: List<String>?
) {
    companion object {
        fun fromEntry(entry: ClipboardHistoryEntry) = ClipSnapshot(
            id = entry.id,
            timeStamp = entry.timeStamp,
            isPinned = entry.isPinned,
            text = entry.text,
            filename = entry.filename,
            mimeTypes = entry.mimeTypes?.toList()
        )
    }
}

/**
 * Tracks recently user-deleted clipboard entries so that Android's system
 * ClipboardManager (via onPrimaryClipChanged or IME restart) cannot silently
 * resurrect a clip that the user explicitly deleted.
 */
class DeletedClipSuppressor {

    data class Signature(
        val textHash: String?,
        val textLength: Int,
        val clipTimestamp: Long,
        val deletedAtMs: Long
    )

    private val signatures = ArrayDeque<Signature>()

    @Synchronized
    fun recordDeleted(snapshots: Collection<ClipSnapshot>, nowMs: Long = System.currentTimeMillis()) {
        for (snapshot in snapshots) {
            val hash = snapshot.text?.let { sha256(it) }
            val sig = Signature(
                textHash = hash,
                textLength = snapshot.text?.length ?: 0,
                clipTimestamp = snapshot.timeStamp,
                deletedAtMs = nowMs
            )
            // Replace older identical hash/timestamp signature if present
            signatures.removeAll { it.textHash == sig.textHash && it.textLength == sig.textLength && it.clipTimestamp == sig.clipTimestamp }
            signatures.addLast(sig)
            while (signatures.size > MAX_SIGNATURES) {
                signatures.removeFirst()
            }
        }
    }

    @Synchronized
    fun removeForRestored(snapshots: Collection<ClipSnapshot>) {
        if (snapshots.isEmpty() || signatures.isEmpty()) return
        val restoredHashes = snapshots.mapNotNull { it.text?.let { t -> sha256(t) to t.length } }.toSet()
        val restoredTimestamps = snapshots.map { it.timeStamp }.toSet()
        signatures.removeAll { sig ->
            val hashMatches = sig.textHash != null && (sig.textHash to sig.textLength) in restoredHashes
            val tsMatches = sig.clipTimestamp in restoredTimestamps
            hashMatches || (sig.textHash == null && tsMatches)
        }
    }

    /**
     * Returns true if an incoming system text clip matches a recently deleted entry
     * and must NOT be re-added to clipboard history.
     *
     * If the user genuinely copies the same text again at a newer timestamp
     * (rawSystemTimestamp > deletedAtMs), suppression is cleared and false is returned.
     */
    @Synchronized
    fun shouldSuppressTextClip(
        text: String,
        rawSystemTimestamp: Long,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (signatures.isEmpty()) return false
        val hash = sha256(text)
        val len = text.length
        val matching = signatures.filter { it.textHash == hash && it.textLength == len }
        if (matching.isEmpty()) return false

        if (rawSystemTimestamp > 0L) {
            val latestDeletedAt = matching.maxOf { it.deletedAtMs }
            val exactTimestampMatch = matching.any { it.clipTimestamp == rawSystemTimestamp }
            if (exactTimestampMatch || rawSystemTimestamp <= latestDeletedAt) {
                return true
            }
            // User explicitly copied this same text again after deletion -> allow & clear old suppression
            signatures.removeAll { it.textHash == hash && it.textLength == len }
            return false
        }

        // Device/app did not provide a ClipDescription timestamp (rawSystemTimestamp == 0):
        // suppress during the safety window to prevent OEM/IME-restart resurrection.
        val latestDeletedAt = matching.maxOf { it.deletedAtMs }
        if (nowMs - latestDeletedAt <= NO_TIMESTAMP_SUPPRESS_WINDOW_MS) {
            return true
        }
        signatures.removeAll { it.textHash == hash && it.textLength == len }
        return false
    }

    /**
     * Returns true if a non-text URI/file primary clip matches a recently deleted clip timestamp.
     */
    @Synchronized
    fun shouldSuppressUriClip(rawSystemTimestamp: Long): Boolean {
        if (rawSystemTimestamp <= 0L || signatures.isEmpty()) return false
        val matching = signatures.filter { it.textHash == null }
        if (matching.isEmpty()) return false
        val exactMatch = matching.any { it.clipTimestamp == rawSystemTimestamp }
        val latestDeletedAt = matching.maxOf { it.deletedAtMs }
        if (exactMatch || rawSystemTimestamp <= latestDeletedAt) {
            return true
        }
        return false
    }

    @Synchronized
    fun clear() {
        signatures.clear()
    }

    companion object {
        private const val MAX_SIGNATURES = 64
        const val NO_TIMESTAMP_SUPPRESS_WINDOW_MS = 10 * 60 * 1000L // 10 minutes

        fun matchesPrimaryClip(
            deletedEntries: Collection<ClipSnapshot>,
            primaryText: String?,
            rawPrimaryTimestamp: Long
        ): Boolean {
            if (deletedEntries.isEmpty()) return false
            return deletedEntries.any { entry ->
                (primaryText != null && entry.text != null && entry.text == primaryText) ||
                    (rawPrimaryTimestamp > 0L && entry.timeStamp == rawPrimaryTimestamp)
            }
        }

        fun sha256(text: String): String {
            val bytes = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
            val sb = StringBuilder(bytes.size * 2)
            for (b in bytes) {
                val v = b.toInt() and 0xFF
                sb.append(HEX_CHARS[v ushr 4])
                sb.append(HEX_CHARS[v and 0x0F])
            }
            return sb.toString()
        }

        private val HEX_CHARS = charArrayOf(
            '0', '1', '2', '3', '4', '5', '6', '7',
            '8', '9', 'a', 'b', 'c', 'd', 'e', 'f'
        )
    }
}

/**
 * Coordinates multi-select state, selective batch deletion, 1-tap Undo snapshots,
 * and deleted system-clip suppression for Clipboard History.
 */
class ClipboardDeletionController(
    val suppressor: DeletedClipSuppressor = DeletedClipSuppressor()
) {
    private val _selectedIds = LinkedHashSet<Long>()
    val selectedIds: Set<Long> get() = _selectedIds

    var isSelectionMode: Boolean = false
        private set

    private var pendingUndoEntries: List<ClipSnapshot> = emptyList()

    fun enterSelectionMode() {
        isSelectionMode = true
        _selectedIds.clear()
    }

    fun exitSelectionMode() {
        isSelectionMode = false
        _selectedIds.clear()
    }

    fun toggleSelectionMode(): Boolean {
        if (isSelectionMode) exitSelectionMode() else enterSelectionMode()
        return isSelectionMode
    }

    fun isSelected(id: Long): Boolean = id in _selectedIds

    fun selectedCount(): Int = _selectedIds.size

    fun toggleSelection(id: Long): Boolean {
        return if (_selectedIds.contains(id)) {
            _selectedIds.remove(id)
            false
        } else {
            _selectedIds.add(id)
            true
        }
    }

    fun pruneSelection(existingIds: Set<Long>) {
        _selectedIds.retainAll(existingIds)
    }

    /**
     * Returns true when the quick-select button should act as "Deselect" instead of "Select unpinned".
     */
    fun shouldShowDeselect(entries: List<ClipSnapshot>): Boolean {
        val unpinnedIds = entries.asSequence().filter { !it.isPinned }.map { it.id }.toList()
        return (unpinnedIds.isNotEmpty() && _selectedIds.containsAll(unpinnedIds)) ||
            (unpinnedIds.isEmpty() && _selectedIds.isNotEmpty())
    }

    /**
     * Toggles selecting all unpinned items in 1 tap (never auto-selecting pinned items),
     * or clears selection when all unpinned items are already selected.
     * Returns true if items were selected, false if selection was cleared.
     */
    fun toggleSelectUnpinned(entries: List<ClipSnapshot>): Boolean {
        if (shouldShowDeselect(entries)) {
            _selectedIds.clear()
            return false
        }
        val unpinnedIds = entries.asSequence().filter { !it.isPinned }.map { it.id }.toList()
        if (unpinnedIds.isEmpty()) return false
        _selectedIds.addAll(unpinnedIds)
        return true
    }

    /**
     * Records a deleted batch for 1-tap Undo and primary-clip suppression.
     * Returns any previously pending undo entries that are now permanently discarded
     * (so their deferred disk files can be cleaned up).
     */
    fun stageDeletedBatch(
        deletedEntries: List<ClipSnapshot>,
        nowMs: Long = System.currentTimeMillis()
    ): List<ClipSnapshot> {
        if (deletedEntries.isEmpty()) return emptyList()
        val previouslyPending = pendingUndoEntries
        pendingUndoEntries = deletedEntries.toList()
        suppressor.recordDeleted(deletedEntries, nowMs)
        return previouslyPending
    }

    fun hasPendingUndo(): Boolean = pendingUndoEntries.isNotEmpty()

    fun pendingUndoCount(): Int = pendingUndoEntries.size

    /**
     * Consumes the pending undo batch and clears suppression for the restored entries.
     */
    fun consumeUndoBatch(): List<ClipSnapshot> {
        val toRestore = pendingUndoEntries
        pendingUndoEntries = emptyList()
        if (toRestore.isNotEmpty()) {
            suppressor.removeForRestored(toRestore)
        }
        return toRestore
    }

    /**
     * Discards the pending undo batch (e.g., when Undo timeout expires) without lifting suppression.
     * Returns the discarded entries so deferred disk files can be cleaned up.
     */
    fun discardPendingUndo(): List<ClipSnapshot> {
        val discarded = pendingUndoEntries
        pendingUndoEntries = emptyList()
        return discarded
    }

    /**
     * Pure-Kotlin batch delete helper for testing and deterministic state updates.
     */
    fun deleteFromList(
        entries: MutableList<ClipSnapshot>,
        idsToDelete: Set<Long>,
        nowMs: Long = System.currentTimeMillis()
    ): List<ClipSnapshot> {
        if (idsToDelete.isEmpty()) return emptyList()
        val deleted = entries.filter { it.id in idsToDelete }
        if (deleted.isEmpty()) return emptyList()
        entries.removeAll { it.id in idsToDelete }
        stageDeletedBatch(deleted, nowMs)
        _selectedIds.removeAll(idsToDelete)
        return deleted
    }

    /**
     * Pure-Kotlin undo restore helper preserving timestamp, pinned state, and display sort order.
     */
    fun restoreIntoList(
        entries: MutableList<ClipSnapshot>,
        pinnedFirst: Boolean = true
    ): List<ClipSnapshot> {
        val restored = consumeUndoBatch()
        if (restored.isEmpty()) return emptyList()
        entries.addAll(restored)
        entries.sortWith { a, b ->
            val pinCmp = b.isPinned.compareTo(a.isPinned)
            if (pinCmp == 0) b.timeStamp.compareTo(a.timeStamp)
            else if (pinnedFirst) pinCmp else -pinCmp
        }
        return restored
    }
}
