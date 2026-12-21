package com.vinyl.wrapped

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.vinyl.R
import com.vinyl.library.ArtworkColors
import com.vinyl.library.ArtworkRequest
import com.vinyl.personalization.GeneratedArtworkBox
import com.vinyl.personalization.calculateGeneratedArtPalette
import com.vinyl.shared.ui.VinylIcons
import com.vinyl.shared.ui.VinylTheme
import java.time.YearMonth

private const val STORY_SLIDE_COUNT = 6
private const val STORY_DURATION_MS = 6_000f

@Composable
internal fun WrappedRoute(
    factory: ViewModelProvider.Factory,
    findArtworkColors: suspend (ArtworkRequest) -> ArtworkColors?,
) {
    val model: WrappedViewModel = viewModel(factory = factory)
    val state by model.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val targets = remember(context) { ShareHelper.availableTargets(context) }
    var showStory by rememberSaveable { mutableStateOf(false) }

    BackHandler(enabled = showStory) { showStory = false }

    if (showStory && state.data?.hasData == true) {
        WrappedStoryPlayer(
            data = state.data!!,
            isSharing = state.isSharing,
            targets = targets,
            findArtworkColors = findArtworkColors,
            onShare = { format, target ->
                model.renderAndShare(format) { card ->
                    ShareHelper.shareWrappedCard(context, card, target)
                }
            },
            onClose = { showStory = false },
        )
    } else {
        WrappedScreen(
            state = state,
            targets = targets,
            onSelectMonth = model::selectMonth,
            onOpenStory = { showStory = true },
            onShare = { format, target ->
                model.renderAndShare(format) { card ->
                    ShareHelper.shareWrappedCard(context, card, target)
                }
            },
            onRetry = model::retry,
            onClearError = model::clearError,
        )
    }
}

@Composable
internal fun WrappedScreen(
    state: WrappedUiState,
    targets: List<ShareTarget>,
    onSelectMonth: (YearMonth) -> Unit,
    onOpenStory: () -> Unit,
    onShare: (ShareFormat, ShareTarget) -> Unit,
    onRetry: () -> Unit,
    onClearError: () -> Unit,
) {
    var shareFormat by remember { mutableStateOf(ShareFormat.STORY_9_16) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(stringResource(R.string.wrapped_title), style = MaterialTheme.typography.headlineLarge)
        Text(
            text = stringResource(R.string.wrapped_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(state.availableMonths, key = { it.toString() }) { month ->
                FilterChip(
                    selected = month == state.selectedMonth,
                    onClick = { onSelectMonth(month) },
                    label = { Text("Tháng ${month.monthValue}/${month.year}") },
                )
            }
        }

        if (state.errorMessage != null) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(state.errorMessage, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    TextButton(onClick = onRetry) { Text(stringResource(R.string.library_retry)) }
                    TextButton(onClick = onClearError) { Text(stringResource(R.string.playlist_close)) }
                }
            }
        }

        if (state.isLoading) {
            Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return
        }

        val data = state.data
        if (data == null || !data.hasData) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = VinylIcons.Sparkles,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(44.dp),
                    )
                    Text(stringResource(R.string.wrapped_empty_title), style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = stringResource(R.string.wrapped_empty_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            return
        }

        val palette = remember(data.topAlbum?.title, data.yearMonth) {
            calculateGeneratedArtPalette(data.topAlbum?.title ?: data.yearMonth.toString())
        }
        Surface(
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.linearGradient(listOf(Color(palette.startArgb), Color(palette.endArgb))),
                    )
                    .padding(22.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "THÁNG ${data.yearMonth.monthValue}/${data.yearMonth.year}",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White.copy(alpha = 0.85f),
                    )
                    Text(
                        text = "${data.totalMinutes.coerceAtLeast(1)} ${stringResource(R.string.wrapped_minutes_unit)}",
                        style = MaterialTheme.typography.displaySmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                    Text(
                        text = "${data.playCount} lượt nghe · Giờ vàng ${data.goldenHour}:00",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.9f),
                    )
                    Button(onClick = onOpenStory, modifier = Modifier.fillMaxWidth()) {
                        Icon(VinylIcons.Sparkles, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.wrapped_open_story))
                    }
                }
            }
        }

        if (data.topSongs.isNotEmpty()) {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.wrapped_top_songs), style = MaterialTheme.typography.titleMedium)
                    data.topSongs.forEachIndexed { idx, song ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = "#${idx + 1}",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.width(28.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(song.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    text = song.artist,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                text = "${(song.listenedMs / 60_000L).coerceAtLeast(1)}p",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Chia sẻ thẻ Wrapped", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = shareFormat == ShareFormat.STORY_9_16,
                        onClick = { shareFormat = ShareFormat.STORY_9_16 },
                        label = { Text(stringResource(R.string.wrapped_format_story)) },
                    )
                    FilterChip(
                        selected = shareFormat == ShareFormat.FEED_4_5,
                        onClick = { shareFormat = ShareFormat.FEED_4_5 },
                        label = { Text(stringResource(R.string.wrapped_format_feed)) },
                    )
                }
                ShareTargetButtons(
                    targets = targets,
                    isSharing = state.isSharing,
                    onClick = { target -> onShare(shareFormat, target) },
                )
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun WrappedStoryPlayer(
    data: MonthlyWrappedData,
    isSharing: Boolean,
    targets: List<ShareTarget>,
    findArtworkColors: suspend (ArtworkRequest) -> ArtworkColors?,
    onShare: (ShareFormat, ShareTarget) -> Unit,
    onClose: () -> Unit,
) {
    var slideIndex by remember { mutableIntStateOf(0) }
    var progress by remember { mutableFloatStateOf(0f) }
    var isPaused by remember { mutableStateOf(false) }
    var shareFormat by remember { mutableStateOf(ShareFormat.STORY_9_16) }

    val albumColors by produceState<ArtworkColors?>(null, data.topAlbum?.artworkRequest) {
        val req = data.topAlbum?.artworkRequest
        value = if (req == null) null else findArtworkColors(req)
    }

    LaunchedEffect(slideIndex, isPaused) {
        if (isPaused || slideIndex == STORY_SLIDE_COUNT - 1) return@LaunchedEffect
        var lastNanos = 0L
        while (progress < 1f) {
            withFrameNanos { now ->
                if (lastNanos != 0L) {
                    val deltaMs = (now - lastNanos) / 1_000_000f
                    progress = (progress + deltaMs / STORY_DURATION_MS).coerceAtMost(1f)
                }
                lastNanos = now
            }
        }
        if (slideIndex < STORY_SLIDE_COUNT - 1) {
            slideIndex++
            progress = 0f
        }
    }

    val slideGradient = remember(slideIndex, albumColors) {
        when (slideIndex) {
            0 -> listOf(Color(0xFF1D2B64), Color(0xFF4A6FA5))
            1 -> listOf(Color(0xFF3A1C71), Color(0xFFD76D77))
            2 -> listOf(Color(0xFF134E5E), Color(0xFF71B280))
            3 -> {
                val bg = albumColors?.let { Color(it.background) } ?: Color(0xFF42275A)
                listOf(bg, Color(0xFF141418))
            }
            4 -> listOf(Color(0xFF0F2027), Color(0xFF2C5364))
            else -> listOf(Color(0xFF232526), Color(0xFF5A3F37))
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(slideGradient))
            .pointerInput(slideIndex) {
                detectTapGestures(
                    onPress = {
                        isPaused = true
                        tryAwaitRelease()
                        isPaused = false
                    },
                    onTap = { offset ->
                        if (offset.x < size.width * 0.33f) {
                            if (slideIndex > 0) slideIndex--
                            progress = 0f
                        } else if (slideIndex < STORY_SLIDE_COUNT - 1) {
                            slideIndex++
                            progress = 0f
                        }
                    },
                )
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for (i in 0 until STORY_SLIDE_COUNT) {
                        val barProgress = when {
                            i < slideIndex -> 1f
                            i == slideIndex -> if (slideIndex == STORY_SLIDE_COUNT - 1) 1f else progress
                            else -> 0f
                        }
                        LinearProgressIndicator(
                            progress = { barProgress },
                            modifier = Modifier
                                .weight(1f)
                                .height(3.dp)
                                .clip(RoundedCornerShape(2.dp)),
                            color = Color.White,
                            trackColor = Color.White.copy(alpha = 0.25f),
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "VINYL WRAPPED · THÁNG ${data.yearMonth.monthValue}/${data.yearMonth.year}",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.85f),
                    )
                    IconButton(onClick = onClose) {
                        Icon(VinylIcons.Close, contentDescription = stringResource(R.string.playlist_close), tint = Color.White)
                    }
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                when (slideIndex) {
                    0 -> SlideTotalMinutes(data)
                    1 -> SlideTopSongs(data)
                    2 -> SlideTopArtists(data)
                    3 -> SlideAlbumOfMonth(data)
                    4 -> SlideGoldenHour(data)
                    else -> SlideSummary(
                        data = data,
                        format = shareFormat,
                        onFormatChange = { shareFormat = it },
                        targets = targets,
                        isSharing = isSharing,
                        onShare = { target -> onShare(shareFormat, target) },
                    )
                }
            }

            Text(
                text = "${slideIndex + 1} / $STORY_SLIDE_COUNT · Chạm trái/phải để chuyển, giữ để dừng",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.65f),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun SlideTotalMinutes(data: MonthlyWrappedData) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.wrapped_total_minutes),
            style = MaterialTheme.typography.titleLarge,
            color = Color.White.copy(alpha = 0.85f),
        )
        Text(
            text = "${data.totalMinutes.coerceAtLeast(1)}",
            fontSize = 84.sp,
            fontWeight = FontWeight.ExtraBold,
            color = Color.White,
        )
        Text(
            text = "${stringResource(R.string.wrapped_minutes_unit)} · ${data.playCount} lượt nghe",
            style = MaterialTheme.typography.titleMedium,
            color = Color.White.copy(alpha = 0.9f),
        )
    }
}

@Composable
private fun SlideTopSongs(data: MonthlyWrappedData) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.wrapped_top_songs),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = Color.White,
        )
        data.topSongs.forEachIndexed { index, song ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color.Black.copy(alpha = 0.28f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "${index + 1}",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFFFD166),
                        modifier = Modifier.width(26.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(song.title, color = Color.White, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(song.artist, color = Color.White.copy(alpha = 0.78f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(
                        text = "${(song.listenedMs / 60_000L).coerceAtLeast(1)}p",
                        color = Color.White.copy(alpha = 0.9f),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}

@Composable
private fun SlideTopArtists(data: MonthlyWrappedData) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.wrapped_top_artists),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = Color.White,
        )
        data.topArtists.forEachIndexed { index, artist ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color.Black.copy(alpha = 0.28f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("#${index + 1}", color = Color(0xFF90E0EF), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                        Text(artist.artistName, color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text("${(artist.listenedMs / 60_000L).coerceAtLeast(1)} phút", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun SlideAlbumOfMonth(data: MonthlyWrappedData) {
    val album = data.topAlbum
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            text = stringResource(R.string.wrapped_album_of_month),
            style = MaterialTheme.typography.titleLarge,
            color = Color.White.copy(alpha = 0.85f),
        )
        if (album == null) {
            Text("—", color = Color.White, style = MaterialTheme.typography.headlineMedium)
            return
        }
        Box(
            modifier = Modifier
                .sizeIn(maxWidth = 240.dp)
                .fillMaxWidth(0.7f)
                .aspectRatio(1f)
                .clip(RoundedCornerShape(22.dp))
                .background(Color.Black.copy(alpha = 0.3f)),
            contentAlignment = Alignment.Center,
        ) {
            if (album.useGeneratedArt || album.artworkRequest == null) {
                GeneratedArtworkBox(title = album.title, modifier = Modifier.fillMaxSize())
            } else {
                AsyncImage(
                    model = album.artworkRequest,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Text(album.title, color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text("${album.artist} · ${(album.listenedMs / 60_000L).coerceAtLeast(1)} phút", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun SlideGoldenHour(data: MonthlyWrappedData) {
    val maxMs = (data.hourlyListenedMs.maxOrNull() ?: 1L).coerceAtLeast(1L)
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = stringResource(R.string.wrapped_golden_hour),
            style = MaterialTheme.typography.titleLarge,
            color = Color.White.copy(alpha = 0.85f),
        )
        Text(
            text = "${data.goldenHour.toString().padStart(2, '0')}:00",
            fontSize = 68.sp,
            fontWeight = FontWeight.ExtraBold,
            color = Color(0xFFFFD166),
        )
        Text(
            text = "Khung giờ bạn nghe nhạc nhiều nhất trong tháng",
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = 0.85f),
            textAlign = TextAlign.Center,
        )
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(160.dp)
                .padding(top = 8.dp),
        ) {
            val barSlot = size.width / 24f
            val barWidth = (barSlot * 0.65f).coerceAtLeast(3f)
            data.hourlyListenedMs.forEachIndexed { hour, ms ->
                val frac = (ms.toFloat() / maxMs.toFloat()).coerceIn(0.04f, 1f)
                val barHeight = size.height * frac
                val left = hour * barSlot + (barSlot - barWidth) / 2f
                drawRoundRect(
                    color = if (hour == data.goldenHour) Color(0xFFFFD166) else Color.White.copy(alpha = 0.45f),
                    topLeft = Offset(left, size.height - barHeight),
                    size = Size(barWidth, barHeight),
                    cornerRadius = CornerRadius(4f, 4f),
                )
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("0h", color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelSmall)
            Text("6h", color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelSmall)
            Text("12h", color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelSmall)
            Text("18h", color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelSmall)
            Text("23h", color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun SlideSummary(
    data: MonthlyWrappedData,
    format: ShareFormat,
    onFormatChange: (ShareFormat) -> Unit,
    targets: List<ShareTarget>,
    isSharing: Boolean,
    onShare: (ShareTarget) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.wrapped_summary),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = Color.White,
        )
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = Color.Black.copy(alpha = 0.35f),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${data.totalMinutes.coerceAtLeast(1)} phút · ${data.playCount} lượt nghe", color = Color(0xFFFFD166), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                data.topSongs.firstOrNull()?.let {
                    Text("Bài #1: ${it.title} — ${it.artist}", color = Color.White, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                data.topArtists.firstOrNull()?.let {
                    Text("Nghệ sĩ #1: ${it.artistName}", color = Color.White, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                data.topAlbum?.let {
                    Text("Album #1: ${it.title}", color = Color.White, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text("Giờ vàng: ${data.goldenHour}:00", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodyMedium)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = format == ShareFormat.STORY_9_16,
                onClick = { onFormatChange(ShareFormat.STORY_9_16) },
                label = { Text(stringResource(R.string.wrapped_format_story)) },
            )
            FilterChip(
                selected = format == ShareFormat.FEED_4_5,
                onClick = { onFormatChange(ShareFormat.FEED_4_5) },
                label = { Text(stringResource(R.string.wrapped_format_feed)) },
            )
        }
        ShareTargetButtons(targets = targets, isSharing = isSharing, onClick = onShare)
    }
}

@Composable
private fun ShareTargetButtons(
    targets: List<ShareTarget>,
    isSharing: Boolean,
    onClick: (ShareTarget) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        for (target in targets) {
            val labelRes = when (target) {
                ShareTarget.INSTAGRAM_STORY -> R.string.wrapped_share_ig
                ShareTarget.FACEBOOK_STORY -> R.string.wrapped_share_fb
                ShareTarget.OTHER -> R.string.wrapped_share_other
            }
            if (target == ShareTarget.OTHER) {
                OutlinedButton(
                    onClick = { onClick(target) },
                    enabled = !isSharing,
                    contentPadding = PaddingValues(vertical = 10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(VinylIcons.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(labelRes))
                }
            } else {
                Button(
                    onClick = { onClick(target) },
                    enabled = !isSharing,
                    contentPadding = PaddingValues(vertical = 10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(VinylIcons.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(labelRes))
                }
            }
        }
    }
}

@Preview(name = "Wrapped - Empty Light", showBackground = true)
@Composable
private fun WrappedEmptyPreview() {
    VinylTheme {
        Surface {
            WrappedScreen(
                state = WrappedUiState(isLoading = false),
                targets = listOf(ShareTarget.OTHER),
                onSelectMonth = {},
                onOpenStory = {},
                onShare = { _, _ -> },
                onRetry = {},
                onClearError = {},
            )
        }
    }
}

@Preview(name = "Wrapped - Data Dark", showBackground = true)
@Composable
private fun WrappedDataDarkPreview() {
    val sample = MonthlyWrappedData(
        yearMonth = YearMonth.of(2026, 12),
        totalListenedMs = 420 * 60_000L,
        playCount = 68,
        topSongs = listOf(
            TopSongStat("1", "Đường về", "Đặng", "Mùa hè", 65 * 60_000L, 12, null),
            TopSongStat("2", "Chiều thu", "Vinyl Band", "Mùa thu", 48 * 60_000L, 9, null),
        ),
        topArtists = listOf(TopArtistStat("Đặng", 120 * 60_000L, 20)),
        topAlbum = TopAlbumStat("a1", "Mùa hè", "Đặng", 120 * 60_000L, 20, null, true),
        hourlyListenedMs = List(24) { if (it == 21) 80 * 60_000L else (it * 2) * 60_000L },
        goldenHour = 21,
    )
    VinylTheme(isDarkTheme = true) {
        Surface {
            WrappedScreen(
                state = WrappedUiState(isLoading = false, data = sample),
                targets = listOf(ShareTarget.INSTAGRAM_STORY, ShareTarget.OTHER),
                onSelectMonth = {},
                onOpenStory = {},
                onShare = { _, _ -> },
                onRetry = {},
                onClearError = {},
            )
        }
    }
}
