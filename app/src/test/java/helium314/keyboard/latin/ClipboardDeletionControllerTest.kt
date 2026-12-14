// SPDX-License-Identifier: GPL-3.0-only

package helium314.keyboard.latin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipboardDeletionControllerTest {

    private fun sampleEntries(): MutableList<ClipSnapshot> = mutableListOf(
        ClipSnapshot(id = 1L, timeStamp = 5_000L, isPinned = true, text = "STK 1903668899", filename = null, mimeTypes = null),
        ClipSnapshot(id = 2L, timeStamp = 4_000L, isPinned = true, text = "Địa chỉ nhà", filename = null, mimeTypes = null),
        ClipSnapshot(id = 3L, timeStamp = 10_000L, isPinned = false, text = "OTP 842910", filename = null, mimeTypes = null),
        ClipSnapshot(id = 4L, timeStamp = 9_000L, isPinned = false, text = "Link họp chiều nay", filename = null, mimeTypes = null),
        ClipSnapshot(id = 5L, timeStamp = 8_000L, isPinned = false, text = "Ảnh hóa đơn", filename = "receipt_sha.png", mimeTypes = listOf("image/png"))
    )

    @Test
    fun batchDeleteRemovesOnlySelectedAndPreservesUnselectedAndPinned() {
        val controller = ClipboardDeletionController()
        val entries = sampleEntries()

        controller.enterSelectionMode()
        controller.toggleSelection(3L)
        controller.toggleSelection(5L)
        assertEquals(2, controller.selectedCount())

        val deleted = controller.deleteFromList(entries, controller.selectedIds.toSet(), nowMs = 15_000L)
        assertEquals(2, deleted.size)
        assertEquals(setOf(3L, 5L), deleted.map { it.id }.toSet())

        // Remaining entries keep both pinned items and the unselected unpinned item intact
        assertEquals(listOf(1L, 2L, 4L), entries.map { it.id })
        assertTrue(entries.first { it.id == 1L }.isPinned)
        assertTrue(entries.first { it.id == 2L }.isPinned)
        assertEquals(0, controller.selectedCount())
    }

    @Test
    fun toggleSelectUnpinnedSelectsOnlyUnpinnedAndSupportsManualPinnedSelection() {
        val controller = ClipboardDeletionController()
        val entries = sampleEntries()

        controller.enterSelectionMode()
        assertFalse(controller.shouldShowDeselect(entries))

        // 1-tap Select Unpinned selects IDs 3, 4, 5 and protects pinned IDs 1, 2
        val selected = controller.toggleSelectUnpinned(entries)
        assertTrue(selected)
        assertEquals(setOf(3L, 4L, 5L), controller.selectedIds)
        assertFalse(controller.isSelected(1L))
        assertFalse(controller.isSelected(2L))
        assertTrue(controller.shouldShowDeselect(entries))

        // User can still manually select a pinned entry if they truly want to delete it
        assertTrue(controller.toggleSelection(1L))
        assertTrue(controller.isSelected(1L))
        assertEquals(4, controller.selectedCount())

        // Tapping Deselect clears everything
        val afterDeselect = controller.toggleSelectUnpinned(entries)
        assertFalse(afterDeselect)
        assertEquals(0, controller.selectedCount())
        assertFalse(controller.shouldShowDeselect(entries))
    }

    @Test
    fun undoRestoresDeletedEntriesWithExactOrderTimestampPinnedStateAndFileMetadata() {
        val controller = ClipboardDeletionController()
        val entries = sampleEntries()

        // Delete 1 pinned + 2 unpinned (including a file clip)
        val deleted = controller.deleteFromList(entries, setOf(2L, 3L, 5L), nowMs = 20_000L)
        assertEquals(3, deleted.size)
        assertEquals(listOf(1L, 4L), entries.map { it.id })
        assertTrue(controller.hasPendingUndo())
        assertEquals(3, controller.pendingUndoCount())

        // Trigger 1-tap Undo
        val restored = controller.restoreIntoList(entries, pinnedFirst = true)
        assertEquals(3, restored.size)
        assertFalse(controller.hasPendingUndo())

        // Verify exact sort order (pinned DESC by timestamp, then unpinned DESC by timestamp)
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L), entries.map { it.id })
        val restoredPinned = entries.first { it.id == 2L }
        assertTrue(restoredPinned.isPinned)
        assertEquals(4_000L, restoredPinned.timeStamp)

        val restoredFile = entries.first { it.id == 5L }
        assertEquals("receipt_sha.png", restoredFile.filename)
        assertEquals(listOf("image/png"), restoredFile.mimeTypes)

        // Second undo call is a safe no-op
        assertEquals(0, controller.restoreIntoList(entries).size)
    }

    @Test
    fun deletedPrimaryClipIsBlockedFromResurrectionUntilFreshlyCopiedLater() {
        val suppressor = DeletedClipSuppressor()
        val controller = ClipboardDeletionController(suppressor)
        val entries = sampleEntries()

        // Entry 3 ("OTP 842910", timeStamp = 10_000L) is currently the system primary clip
        val deleted = controller.deleteFromList(entries, setOf(3L), nowMs = 15_000L)
        assertTrue(DeletedClipSuppressor.matchesPrimaryClip(deleted, "OTP 842910", 10_000L))
        assertFalse(DeletedClipSuppressor.matchesPrimaryClip(deleted, "Other text", 99_999L))

        // Exact same system timestamp replay -> MUST suppress
        assertTrue(suppressor.shouldSuppressTextClip("OTP 842910", rawSystemTimestamp = 10_000L, nowMs = 16_000L))

        // Cached older system timestamp <= deletedAtMs -> MUST suppress
        assertTrue(suppressor.shouldSuppressTextClip("OTP 842910", rawSystemTimestamp = 12_000L, nowMs = 18_000L))

        // Timestamp-less replay (rawSystemTimestamp == 0) inside safety window -> MUST suppress
        assertTrue(suppressor.shouldSuppressTextClip("OTP 842910", rawSystemTimestamp = 0L, nowMs = 20_000L))

        // Unrelated new text clip -> MUST NOT suppress
        assertFalse(suppressor.shouldSuppressTextClip("Tin nhắn mới", rawSystemTimestamp = 16_500L, nowMs = 17_000L))

        // User intentionally copies "OTP 842910" again later with a newer system timestamp -> MUST allow
        assertFalse(suppressor.shouldSuppressTextClip("OTP 842910", rawSystemTimestamp = 25_000L, nowMs = 25_500L))
    }

    @Test
    fun undoLiftsSuppressionForRestoredEntries() {
        val suppressor = DeletedClipSuppressor()
        val controller = ClipboardDeletionController(suppressor)
        val entries = sampleEntries()

        controller.deleteFromList(entries, setOf(3L), nowMs = 15_000L)
        assertTrue(suppressor.shouldSuppressTextClip("OTP 842910", rawSystemTimestamp = 10_000L, nowMs = 16_000L))

        controller.restoreIntoList(entries)
        assertFalse(suppressor.shouldSuppressTextClip("OTP 842910", rawSystemTimestamp = 10_000L, nowMs = 17_000L))
    }

    @Test
    fun consecutiveDeletesReturnPreviousBatchForDeferredFileCleanup() {
        val controller = ClipboardDeletionController()
        val entries = sampleEntries()

        // First delete stages file clip id=5
        val firstBatch = entries.filter { it.id == 5L }
        val discardedFirst = controller.stageDeletedBatch(firstBatch, nowMs = 10_000L)
        assertTrue(discardedFirst.isEmpty())

        // Second delete replaces pending undo and returns first batch so its file can be deleted
        val secondBatch = entries.filter { it.id == 4L }
        val discardedSecond = controller.stageDeletedBatch(secondBatch, nowMs = 12_000L)
        assertEquals(listOf(5L), discardedSecond.map { it.id })
        assertEquals(1, controller.pendingUndoCount())

        // Expiring undo returns second batch without lifting suppression
        val expired = controller.discardPendingUndo()
        assertEquals(listOf(4L), expired.map { it.id })
        assertFalse(controller.hasPendingUndo())
        assertTrue(controller.suppressor.shouldSuppressTextClip("Link họp chiều nay", 9_000L, 13_000L))
    }
}
