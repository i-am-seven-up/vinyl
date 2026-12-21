package com.vinyl.wrapped

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.vinyl.BuildConfig

internal enum class ShareTarget {
    INSTAGRAM_STORY,
    FACEBOOK_STORY,
    OTHER,
}

internal object ShareHelper {
    private const val IG_PACKAGE = "com.instagram.android"
    private const val FB_PACKAGE = "com.facebook.katana"

    fun availableTargets(context: Context): List<ShareTarget> {
        val targets = mutableListOf<ShareTarget>()
        if (canResolveStory(context, "com.instagram.share.ADD_TO_STORY", IG_PACKAGE)) {
            targets.add(ShareTarget.INSTAGRAM_STORY)
        }
        if (canResolveStory(context, "com.facebook.stories.ADD_TO_STORY", FB_PACKAGE)) {
            targets.add(ShareTarget.FACEBOOK_STORY)
        }
        targets.add(ShareTarget.OTHER)
        return targets
    }

    fun shareWrappedCard(context: Context, card: RenderedShareCard, target: ShareTarget) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", card.file)
        val topHex = "#%06X".format(0xFFFFFF and card.topColorArgb)
        val bottomHex = "#%06X".format(0xFFFFFF and card.bottomColorArgb)

        val intent = when (target) {
            ShareTarget.INSTAGRAM_STORY -> Intent("com.instagram.share.ADD_TO_STORY").apply {
                setPackage(IG_PACKAGE)
                if (BuildConfig.FB_APP_ID.isNotBlank()) {
                    putExtra("source_application", BuildConfig.FB_APP_ID)
                }
                setDataAndType(uri, "image/png")
                putExtra("top_background_color", topHex)
                putExtra("bottom_background_color", bottomHex)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }.also {
                context.grantUriPermission(IG_PACKAGE, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            ShareTarget.FACEBOOK_STORY -> Intent("com.facebook.stories.ADD_TO_STORY").apply {
                setPackage(FB_PACKAGE)
                if (BuildConfig.FB_APP_ID.isNotBlank()) {
                    putExtra("com.facebook.platform.extra.APPLICATION_ID", BuildConfig.FB_APP_ID)
                }
                setDataAndType(uri, "image/png")
                putExtra("top_background_color", topHex)
                putExtra("bottom_background_color", bottomHex)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }.also {
                context.grantUriPermission(FB_PACKAGE, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            ShareTarget.OTHER -> {
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                Intent.createChooser(send, "Chia sẻ Vinyl Wrapped")
            }
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    private fun canResolveStory(context: Context, action: String, pkg: String): Boolean {
        val probe = Intent(action).apply {
            setPackage(pkg)
            type = "image/png"
        }
        return context.packageManager.resolveActivity(probe, 0) != null
    }
}
