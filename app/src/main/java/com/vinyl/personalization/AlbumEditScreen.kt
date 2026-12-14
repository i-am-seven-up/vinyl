package com.vinyl.personalization

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.vinyl.R
import com.vinyl.library.ArtworkRequest
import com.vinyl.shared.database.AlbumSummary
import com.vinyl.shared.database.PLAYER_STYLE_DEFAULT
import com.vinyl.shared.database.PLAYER_STYLE_VINYL
import com.vinyl.shared.ui.VinylIcons
import com.vinyl.shared.ui.VinylTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max

@Composable
internal fun AlbumEditRoute(
    factory: ViewModelProvider.Factory,
    onBack: () -> Unit,
) {
    val model: AlbumEditViewModel = viewModel(factory = factory)
    val state by model.uiState.collectAsStateWithLifecycle()
    var pendingCropUri by remember { mutableStateOf<Uri?>(null) }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) pendingCropUri = uri
    }

    LaunchedEffect(state.savedSuccessfully) {
        if (state.savedSuccessfully) onBack()
    }

    AlbumEditScreen(
        state = state,
        onTitleChange = model::setTitleInput,
        onArtistChange = model::setArtistInput,
        onYearChange = model::setYearInput,
        onUseGeneratedArtChange = model::setUseGeneratedArt,
        onVinylStyleChange = { enabled ->
            model.setPlayerStyle(if (enabled) PLAYER_STYLE_VINYL else PLAYER_STYLE_DEFAULT)
        },
        onPickArtwork = {
            photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        },
        onSave = model::saveDetails,
        onReset = model::resetAlbum,
        onBack = onBack,
    )

    val cropUri = pendingCropUri
    if (cropUri != null) {
        ImageCropDialog(
            sourceUri = cropUri,
            onDismiss = { pendingCropUri = null },
            onConfirm = { rect ->
                pendingCropUri = null
                model.saveCroppedArtwork(cropUri, rect)
            },
        )
    }
}

@Composable
internal fun AlbumEditScreen(
    state: AlbumEditUiState,
    onTitleChange: (String) -> Unit,
    onArtistChange: (String) -> Unit,
    onYearChange: (String) -> Unit,
    onUseGeneratedArtChange: (Boolean) -> Unit,
    onVinylStyleChange: (Boolean) -> Unit,
    onPickArtwork: () -> Unit,
    onSave: () -> Unit,
    onReset: () -> Unit,
    onBack: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(VinylIcons.Back, contentDescription = stringResource(R.string.library_back))
            }
            Text(
                text = stringResource(R.string.album_edit_title),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.weight(1f),
            )
            if (state.override != null) {
                TextButton(onClick = onReset, enabled = !state.isSaving) {
                    Text(stringResource(R.string.album_edit_reset))
                }
            }
        }

        if (state.isLoading) {
            Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return
        }

        val album = state.album
        if (album == null) {
            Text(stringResource(R.string.library_album_empty), style = MaterialTheme.typography.bodyMedium)
            return
        }

        if (state.errorMessage != null) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(state.errorMessage, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp))
            }
        }

        val previewTitle = state.titleInput.ifBlank { album.title }
        val artworkRequest = remember(album, state.customArtPath, state.useGeneratedArt, previewTitle) {
            ArtworkRequest(
                songUri = album.artworkUri,
                version = album.artworkVersion + album.overrideVersion,
                relativePath = album.relativePath,
                volumeName = album.volumeName,
                customArtPath = state.customArtPath,
                useGeneratedArt = state.useGeneratedArt,
                fallbackTitle = previewTitle,
            )
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .sizeIn(maxWidth = 220.dp)
                    .fillMaxWidth(0.6f)
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center,
            ) {
                if (state.useGeneratedArt) {
                    GeneratedArtworkBox(title = previewTitle, modifier = Modifier.fillMaxSize())
                } else {
                    Icon(
                        imageVector = VinylIcons.Album,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(48.dp),
                    )
                    AsyncImage(
                        model = artworkRequest,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            OutlinedButton(onClick = onPickArtwork, enabled = !state.isSaving) {
                Icon(VinylIcons.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.album_edit_pick_cover))
            }
        }

        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = state.titleInput,
                    onValueChange = onTitleChange,
                    label = { Text(stringResource(R.string.album_edit_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = state.artistInput,
                    onValueChange = onArtistChange,
                    label = { Text(stringResource(R.string.album_edit_artist)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = state.yearInput,
                    onValueChange = onYearChange,
                    label = { Text(stringResource(R.string.album_edit_year)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.album_edit_generated_art), style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = stringResource(R.string.album_edit_generated_art_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = state.useGeneratedArt,
                        onCheckedChange = onUseGeneratedArtChange,
                        enabled = !state.isSaving,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.album_edit_vinyl_style), style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = stringResource(R.string.album_edit_vinyl_style_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = state.playerStyle == PLAYER_STYLE_VINYL,
                        onCheckedChange = onVinylStyleChange,
                        enabled = !state.isSaving,
                    )
                }
            }
        }

        Button(
            onClick = onSave,
            enabled = !state.isSaving,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (state.isSaving) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
            }
            Text(stringResource(R.string.album_edit_save))
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
internal fun ImageCropDialog(
    sourceUri: Uri,
    onDismiss: () -> Unit,
    onConfirm: (CropRect) -> Unit,
) {
    val context = LocalContext.current
    val previewBitmap by produceState<Bitmap?>(null, sourceUri) {
        value = withContext(Dispatchers.IO) { loadPreviewBitmap(context, sourceUri) }
    }
    var zoom by remember(sourceUri) { mutableFloatStateOf(1f) }
    var offsetX by remember(sourceUri) { mutableFloatStateOf(0f) }
    var offsetY by remember(sourceUri) { mutableFloatStateOf(0f) }
    var boxSizePx by remember { mutableIntStateOf(1) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.crop_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.crop_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.Black)
                        .onSizeChanged { if (it.width > 0) boxSizePx = it.width }
                        .pointerInput(previewBitmap) {
                            val bmp = previewBitmap ?: return@pointerInput
                            detectTransformGestures { _, pan, gestureZoom, _ ->
                                val newZoom = (zoom * gestureZoom).coerceIn(1f, 5f)
                                val baseScale = max(boxSizePx.toFloat() / bmp.width, boxSizePx.toFloat() / bmp.height)
                                val maxX = ((bmp.width * baseScale * newZoom - boxSizePx) / 2f).coerceAtLeast(0f)
                                val maxY = ((bmp.height * baseScale * newZoom - boxSizePx) / 2f).coerceAtLeast(0f)
                                zoom = newZoom
                                offsetX = (offsetX + pan.x).coerceIn(-maxX, maxX)
                                offsetY = (offsetY + pan.y).coerceIn(-maxY, maxY)
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    val bmp = previewBitmap
                    if (bmp == null) {
                        CircularProgressIndicator()
                    } else {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = zoom
                                    scaleY = zoom
                                    translationX = offsetX
                                    translationY = offsetY
                                },
                        )
                        // Rule-of-thirds crop guide overlay.
                        Canvas(Modifier.fillMaxSize()) {
                            val guide = Color.White.copy(alpha = 0.45f)
                            val thirdW = size.width / 3f
                            val thirdH = size.height / 3f
                            drawLine(guide, Offset(thirdW, 0f), Offset(thirdW, size.height), strokeWidth = 1f)
                            drawLine(guide, Offset(thirdW * 2, 0f), Offset(thirdW * 2, size.height), strokeWidth = 1f)
                            drawLine(guide, Offset(0f, thirdH), Offset(size.width, thirdH), strokeWidth = 1f)
                            drawLine(guide, Offset(0f, thirdH * 2), Offset(size.width, thirdH * 2), strokeWidth = 1f)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = previewBitmap != null,
                onClick = {
                    val bmp = previewBitmap ?: return@TextButton
                    onConfirm(
                        calculateSquareCropRect(
                            imageWidth = bmp.width,
                            imageHeight = bmp.height,
                            viewportSize = boxSizePx.toFloat(),
                            zoom = zoom,
                            offsetX = offsetX,
                            offsetY = offsetY,
                        ),
                    )
                },
            ) {
                Text(stringResource(R.string.crop_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.playlist_cancel)) }
        },
    )
}

internal fun calculateSquareCropRect(
    imageWidth: Int,
    imageHeight: Int,
    viewportSize: Float,
    zoom: Float,
    offsetX: Float,
    offsetY: Float,
): CropRect {
    if (imageWidth <= 0 || imageHeight <= 0 || viewportSize <= 0f) return CropRect()
    val safeZoom = zoom.coerceIn(1f, 5f)
    val baseScale = max(viewportSize / imageWidth, viewportSize / imageHeight)
    val drawnWidth = imageWidth * baseScale * safeZoom
    val drawnHeight = imageHeight * baseScale * safeZoom
    val maxOffsetX = ((drawnWidth - viewportSize) / 2f).coerceAtLeast(0f)
    val maxOffsetY = ((drawnHeight - viewportSize) / 2f).coerceAtLeast(0f)
    val clampedX = offsetX.coerceIn(-maxOffsetX, maxOffsetX)
    val clampedY = offsetY.coerceIn(-maxOffsetY, maxOffsetY)
    val imgLeft = (viewportSize - drawnWidth) / 2f + clampedX
    val imgTop = (viewportSize - drawnHeight) / 2f + clampedY
    return CropRect(
        left = (-imgLeft / drawnWidth).coerceIn(0f, 1f),
        top = (-imgTop / drawnHeight).coerceIn(0f, 1f),
        right = ((viewportSize - imgLeft) / drawnWidth).coerceIn(0f, 1f),
        bottom = ((viewportSize - imgTop) / drawnHeight).coerceIn(0f, 1f),
    ).normalized()
}

private fun loadPreviewBitmap(context: android.content.Context, uri: Uri): Bitmap? {
    return try {
        val resolver = context.contentResolver
        val orientation = try {
            resolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > 1200 || bounds.outHeight / sample > 1200) sample *= 2
        val raw = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return null
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            else -> return raw
        }
        val rotated = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
        if (rotated !== raw) raw.recycle()
        rotated
    } catch (_: Exception) {
        null
    }
}

@Preview(name = "AlbumEdit - Light", showBackground = true)
@Composable
private fun AlbumEditPreview() {
    VinylTheme {
        Surface {
            AlbumEditScreen(
                state = AlbumEditUiState(
                    isLoading = false,
                    album = AlbumSummary("a1", "Đường về", "Đặng", 6, "", 0, null, "external"),
                    titleInput = "Đường về",
                    artistInput = "Đặng",
                    yearInput = "2024",
                    useGeneratedArt = true,
                    playerStyle = PLAYER_STYLE_VINYL,
                ),
                onTitleChange = {},
                onArtistChange = {},
                onYearChange = {},
                onUseGeneratedArtChange = {},
                onVinylStyleChange = {},
                onPickArtwork = {},
                onSave = {},
                onReset = {},
                onBack = {},
            )
        }
    }
}

@Preview(name = "AlbumEdit - Dark", showBackground = true)
@Composable
private fun AlbumEditDarkPreview() {
    VinylTheme(isDarkTheme = true) {
        Surface {
            AlbumEditScreen(
                state = AlbumEditUiState(
                    isLoading = false,
                    album = AlbumSummary("a1", "Đường về", "Đặng", 6, "", 0, null, "external"),
                    titleInput = "Đường về",
                    artistInput = "Đặng",
                ),
                onTitleChange = {},
                onArtistChange = {},
                onYearChange = {},
                onUseGeneratedArtChange = {},
                onVinylStyleChange = {},
                onPickArtwork = {},
                onSave = {},
                onReset = {},
                onBack = {},
            )
        }
    }
}
