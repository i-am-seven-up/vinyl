package com.vinyl

import android.content.Intent
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

internal class MainActivityDeviceTest {
    @Test fun viewIntentAcceptsContentAudio() {
        val uri = Uri.parse("content://provider/music/123")
        val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "audio/mpeg")
        assertEquals(uri, intent.findExternalAudioUri(fromCreate = true))
        assertEquals(uri, Intent(Intent.ACTION_VIEW, uri).findExternalAudioUri(fromCreate = true))
        intent.addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
        assertNull(intent.findExternalAudioUri(fromCreate = true))
        assertEquals(uri, intent.findExternalAudioUri(fromCreate = false))
    }

    @Test fun otherIntentsDoNotOpenAudio() {
        val uri = Uri.parse("content://provider/music/123")
        assertNull(Intent(Intent.ACTION_SEND, uri).findExternalAudioUri(fromCreate = false))
        assertNull(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "image/png").findExternalAudioUri(fromCreate = false))
        assertNull(Intent(Intent.ACTION_VIEW, Uri.parse("file:///music.wav")).findExternalAudioUri(fromCreate = false))
        assertNull(Intent(Intent.ACTION_VIEW).findExternalAudioUri(fromCreate = true))
    }
}
