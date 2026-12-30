package com.vinyl.player

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.vinyl.shared.database.Song
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal class UndoReplaceQueueDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private fun onMain(action: () -> Unit) {
        instrumentation.runOnMainSync(action)
    }

    @Test fun undoRestoresPlayingQueueTrackPositionAndState() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val files = mutableListOf<File>()
        val listA = listOf(
            createWavSong(context, files, "a1", "A1", 6, 440.0),
            createWavSong(context, files, "a2", "A2", 6, 520.0),
        )
        val listB = listOf(
            createWavSong(context, files, "b1", "B1", 6, 660.0),
            createWavSong(context, files, "b2", "B2", 6, 740.0),
        )
        lateinit var controller: PlayerController
        onMain { controller = PlayerController(context); controller.connect() }
        try {
            await { controller.uiState.value.isConnected }
            clearQueue(controller)

            onMain { controller.playSongs(listA, 1) }
            await {
                controller.uiState.value.isPlaying &&
                    controller.uiState.value.title == "A2" &&
                    controller.uiState.value.durationMs >= 5000L
            }
            onMain { controller.seekTo(2500L) }
            await {
                onMain { controller.updatePosition() }
                controller.uiState.value.isPlaying && controller.uiState.value.positionMs >= 2400L
            }

            var expectedPositionMs = 0L
            onMain {
                controller.updatePosition()
                expectedPositionMs = controller.uiState.value.positionMs
                controller.playSongs(listB, 0)
            }
            assertNotNull(controller.undoId.value)
            await {
                controller.uiState.value.title == "B1" &&
                    controller.uiState.value.queue.map { it.mediaId } == listB.map { it.contentUri }
            }

            onMain { controller.undoReplaceQueue() }
            await {
                controller.uiState.value.queue.map { it.mediaId } == listA.map { it.contentUri } &&
                    controller.uiState.value.currentIndex == 1 &&
                    controller.uiState.value.title == "A2" &&
                    controller.uiState.value.isPlaying
            }
            onMain { controller.updatePosition() }
            val restoredState = controller.uiState.value
            assertNull(controller.undoId.value)
            assertNull(restoredState.errorMessage)
            assertTrue(
                "Expected restored position near $expectedPositionMs ms, was ${restoredState.positionMs} ms",
                abs(restoredState.positionMs - expectedPositionMs) < 1000L,
            )
        } finally {
            clearQueueIfConnected(controller)
            onMain { controller.disconnect() }
            files.forEach { it.delete() }
        }
    }

    @Test fun undoRestoresPausedQueueAndStaysPaused() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val files = mutableListOf<File>()
        val listA = listOf(
            createWavSong(context, files, "pa1", "PA1", 6, 440.0),
            createWavSong(context, files, "pa2", "PA2", 6, 520.0),
        )
        val listB = listOf(
            createWavSong(context, files, "pb1", "PB1", 6, 660.0),
        )
        lateinit var controller: PlayerController
        onMain { controller = PlayerController(context); controller.connect() }
        try {
            await { controller.uiState.value.isConnected }
            clearQueue(controller)

            onMain { controller.playSongs(listA, 0) }
            await {
                controller.uiState.value.isPlaying &&
                    controller.uiState.value.title == "PA1" &&
                    controller.uiState.value.durationMs >= 5000L
            }
            onMain { controller.seekTo(2000L) }
            await {
                onMain { controller.updatePosition() }
                controller.uiState.value.positionMs >= 1900L
            }
            onMain { controller.playPause() }
            await { !controller.uiState.value.isPlaying }

            var expectedPositionMs = 0L
            onMain {
                controller.updatePosition()
                expectedPositionMs = controller.uiState.value.positionMs
                controller.playSongs(listB, 0)
            }
            assertNotNull(controller.undoId.value)
            await { controller.uiState.value.title == "PB1" && controller.uiState.value.isPlaying }

            onMain { controller.undoReplaceQueue() }
            await {
                controller.uiState.value.queue.map { it.mediaId } == listA.map { it.contentUri } &&
                    controller.uiState.value.currentIndex == 0 &&
                    controller.uiState.value.title == "PA1" &&
                    !controller.uiState.value.isPlaying
            }
            Thread.sleep(500)
            onMain { controller.updatePosition() }
            val restoredState = controller.uiState.value
            assertTrue("Expected player to remain paused after undo", !restoredState.isPlaying)
            assertNull(controller.undoId.value)
            assertNull(restoredState.errorMessage)
            assertTrue(
                "Expected restored position near $expectedPositionMs ms, was ${restoredState.positionMs} ms",
                abs(restoredState.positionMs - expectedPositionMs) < 1000L,
            )
        } finally {
            clearQueueIfConnected(controller)
            onMain { controller.disconnect() }
            files.forEach { it.delete() }
        }
    }

    @Test fun emptyQueueAndSameListKeepUndoIdNull() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val files = mutableListOf<File>()
        val listA = listOf(
            createWavSong(context, files, "sa1", "SA1", 4, 440.0),
            createWavSong(context, files, "sa2", "SA2", 4, 520.0),
        )
        val listB = listOf(
            createWavSong(context, files, "sb1", "SB1", 4, 660.0),
        )
        lateinit var controller: PlayerController
        onMain { controller = PlayerController(context); controller.connect() }
        try {
            await { controller.uiState.value.isConnected }
            clearQueue(controller)
            assertNull(controller.undoId.value)

            onMain { controller.playSongs(listA, 0) }
            await { controller.uiState.value.title == "SA1" }
            assertNull(controller.undoId.value)

            onMain { controller.playSongs(listA, 1) }
            await { controller.uiState.value.title == "SA2" && controller.uiState.value.currentIndex == 1 }
            assertNull(controller.undoId.value)

            onMain { controller.playSongs(listB, 0) }
            val firstUndoId = requireNotNull(controller.undoId.value)
            onMain { controller.clearReplacedQueue(firstUndoId - 1L) }
            assertEquals(firstUndoId, controller.undoId.value)
            onMain { controller.clearReplacedQueue(firstUndoId) }
            assertNull(controller.undoId.value)

            onMain { controller.playSongs(listA, 0) }
            assertNotNull(controller.undoId.value)
            onMain { controller.disconnect() }
            assertNull(controller.undoId.value)
        } finally {
            clearQueueIfConnected(controller)
            onMain { controller.disconnect() }
            files.forEach { it.delete() }
        }
    }

    @Test fun playingIntoClearedQueueDropsOlderUndo() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val files = mutableListOf<File>()
        val listA = listOf(createWavSong(context, files, "ca1", "CA1", 4, 440.0))
        val listB = listOf(createWavSong(context, files, "cb1", "CB1", 4, 660.0))
        lateinit var controller: PlayerController
        onMain { controller = PlayerController(context); controller.connect() }
        try {
            await { controller.uiState.value.isConnected }
            clearQueue(controller)
            onMain { controller.playSongs(listA, 0) }
            await { controller.uiState.value.title == "CA1" }
            onMain { controller.playSongs(listB, 0) }
            await { controller.uiState.value.title == "CB1" }
            assertNotNull(controller.undoId.value)
            clearQueue(controller)
            onMain { controller.playSongs(listB, 0) }
            assertNull(controller.undoId.value)
        } finally {
            clearQueueIfConnected(controller)
            onMain { controller.disconnect() }
            files.forEach { it.delete() }
        }
    }

    @Test fun playSongsStartsAtRequestedPosition() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val files = mutableListOf<File>()
        val songs = listOf(
            createWavSong(context, files, "r1", "R1", 6, 440.0),
            createWavSong(context, files, "r2", "R2", 6, 520.0),
        )
        lateinit var controller: PlayerController
        onMain { controller = PlayerController(context); controller.connect() }
        try {
            await { controller.uiState.value.isConnected }
            clearQueue(controller)
            onMain { controller.playSongs(songs, 1, startPositionMs = 3000L) }
            await { controller.uiState.value.title == "R2" && controller.uiState.value.durationMs >= 5000L }
            onMain { controller.updatePosition() }
            assertTrue("Was ${controller.uiState.value.positionMs} ms", controller.uiState.value.positionMs in 3000L..5000L)
        } finally {
            clearQueueIfConnected(controller)
            onMain { controller.disconnect() }
            files.forEach { it.delete() }
        }
    }

    private fun clearQueue(controller: PlayerController) {
        if (controller.uiState.value.isPlaying) {
            onMain { controller.playPause() }
            await { !controller.uiState.value.isPlaying }
        }
        onMain {
            repeat(controller.uiState.value.queue.size) { controller.removeFromQueue(0) }
        }
        await { !controller.uiState.value.hasMedia }
    }

    private fun clearQueueIfConnected(controller: PlayerController) {
        if (!controller.uiState.value.isConnected) return
        clearQueue(controller)
    }

    private fun createWavSong(
        context: Context,
        createdFiles: MutableList<File>,
        prefix: String,
        title: String,
        durationSeconds: Int,
        frequencyHz: Double,
    ): Song {
        val file = File(context.filesDir, "undo-$prefix-${System.nanoTime()}.wav")
        val sampleRate = 8000
        val size = sampleRate * 2 * durationSeconds
        val bytes = ByteBuffer.allocate(44 + size).order(ByteOrder.LITTLE_ENDIAN)
        bytes.put("RIFF".toByteArray()).putInt(36 + size).put("WAVEfmt ".toByteArray()).putInt(16)
        bytes.putShort(1).putShort(1).putInt(sampleRate).putInt(sampleRate * 2).putShort(2).putShort(16)
        bytes.put("data".toByteArray()).putInt(size)
        repeat(size / 2) { sample ->
            bytes.putShort((sin(sample * 2 * Math.PI * frequencyHz / sampleRate) * 1500).toInt().toShort())
        }
        file.writeBytes(bytes.array())
        createdFiles.add(file)
        return Song(
            contentUri = Uri.fromFile(file).toString(),
            albumId = "album-$prefix",
            artistId = "artist-$prefix",
            title = title,
            artist = "Vinyl",
            album = "Test",
            titleNorm = title.lowercase(),
            artistNorm = "vinyl",
            albumNorm = "test",
            durationMs = durationSeconds * 1000L,
            trackNumber = 1,
            dateModified = 0L,
            relativePath = null,
            volumeName = "internal",
        )
    }

    private fun await(condition: () -> Boolean) {
        val deadline = System.nanoTime() + 10_000_000_000
        while (System.nanoTime() < deadline) {
            if (condition()) return
            Thread.sleep(50)
        }
        assertTrue("Timed out waiting for MediaController state", condition())
    }
}
