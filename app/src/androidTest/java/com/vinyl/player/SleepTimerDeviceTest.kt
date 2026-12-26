package com.vinyl.player

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.vinyl.VinylApplication
import com.vinyl.shared.database.Song
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

internal class SleepTimerDeviceTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private fun onMain(action: () -> Unit) { InstrumentationRegistry.getInstrumentation().runOnMainSync(action) }

    @Test fun endOfTrack_stopsWithCrossfadeOff() { assertStopsAtEndOfTrack(crossfadeSec = 0) }
    @Test fun endOfTrack_stopsWithCrossfadeOn() { assertStopsAtEndOfTrack(crossfadeSec = 2) }

    private fun assertStopsAtEndOfTrack(crossfadeSec: Int) {
        val store = (context.applicationContext as VinylApplication).appContainer.settingsStore
        val originalSec = runBlocking { store.observePreferences().first().crossfadeDurationSec }
        val file = File(context.filesDir, "sleep-test-${System.nanoTime()}.wav")
        writeSilentWav(file, seconds = 6)
        val uri = Uri.fromFile(file).toString()
        lateinit var controller: PlayerController
        onMain { controller = PlayerController(context); controller.connect() }
        try {
            runBlocking { store.setCrossfadeDurationSec(crossfadeSec) }
            await { controller.uiState.value.isConnected }
            onMain { controller.playSongs(listOf(createSong(uri, "First"), createSong(uri, "Second")), 0) }
            await { controller.uiState.value.title == "First" && controller.uiState.value.isPlaying }
            onMain { controller.setSleepTimerEndOfTrack() }
            await { controller.uiState.value.sleepTimerEndOfTrack }
            await { controller.uiState.value.title == "Second" && !controller.uiState.value.isPlaying }
            assertEquals(false, controller.uiState.value.sleepTimerEndOfTrack)
        } finally {
            onMain {
                repeat(controller.uiState.value.queue.size) { controller.removeFromQueue(0) }
                controller.disconnect()
            }
            runBlocking { store.setCrossfadeDurationSec(originalSec) }
            file.delete()
        }
    }

    private fun createSong(uri: String, title: String) = Song(
        uri, title, "artist", title, "Artist", title, title, "artist", title, 6000, 1, 0, null, "internal",
    )

    private fun writeSilentWav(file: File, seconds: Int) {
        val size = 8000 * 2 * seconds
        val bytes = ByteBuffer.allocate(44 + size).order(ByteOrder.LITTLE_ENDIAN)
        bytes.put("RIFF".toByteArray()).putInt(36 + size).put("WAVEfmt ".toByteArray()).putInt(16)
        bytes.putShort(1).putShort(1).putInt(8000).putInt(16000).putShort(2).putShort(16)
        bytes.put("data".toByteArray()).putInt(size)
        file.writeBytes(bytes.array())
    }

    private fun await(condition: () -> Boolean) {
        val deadline = System.nanoTime() + 15_000_000_000
        while (System.nanoTime() < deadline) {
            if (condition()) return
            Thread.sleep(50)
        }
        assertTrue("Timed out waiting for playback state", condition())
    }
}
