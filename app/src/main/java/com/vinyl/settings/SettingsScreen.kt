package com.vinyl.settings

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.vinyl.BuildConfig
import com.vinyl.R
import com.vinyl.shared.ui.VinylIcons
import com.vinyl.shared.ui.VinylTheme
import kotlin.math.roundToInt

@Composable
internal fun SettingsRoute(
    state: SettingsUiState,
    onTheme: (AppTheme) -> Unit,
    onCrossfadeDuration: (Int) -> Unit,
    onCrossfadeSkipSameAlbum: (Boolean) -> Unit,
    onScan: () -> Unit,
    onRetry: () -> Unit,
    onHistory: () -> Unit,
    onDebug: () -> Unit,
) {
    val context = LocalContext.current
    val permission = if (Build.VERSION.SDK_INT >= 33) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }
    // Check current permission immediately to avoid flashing the permission prompt when returning from History.
    var hasPermission by remember {
        mutableStateOf(context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED)
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPermission = granted
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        hasPermission = context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
    }
    SettingsScreen(
        state = state,
        hasPermission = hasPermission,
        onTheme = onTheme,
        onCrossfadeDuration = onCrossfadeDuration,
        onCrossfadeSkipSameAlbum = onCrossfadeSkipSameAlbum,
        onScan = onScan,
        onRetry = onRetry,
        onPermission = { launcher.launch(permission) },
        onOpenSettings = {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
        },
        onHistory = onHistory,
        onDebug = if (BuildConfig.DEBUG) onDebug else null,
    )
}

@Composable
internal fun SettingsScreen(
    state: SettingsUiState,
    hasPermission: Boolean,
    onTheme: (AppTheme) -> Unit,
    onScan: () -> Unit,
    onRetry: () -> Unit,
    onPermission: () -> Unit,
    onOpenSettings: () -> Unit,
    onHistory: () -> Unit = {},
    onCrossfadeDuration: (Int) -> Unit = {},
    onCrossfadeSkipSameAlbum: (Boolean) -> Unit = {},
    onDebug: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.headlineLarge)

        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.large)
                .clickable(onClick = onHistory),
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = VinylIcons.History,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(stringResource(R.string.history_title), style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = stringResource(R.string.settings_history_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    imageVector = VinylIcons.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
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
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(stringResource(R.string.settings_theme), style = MaterialTheme.typography.titleMedium)
                if (state.isLoading) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.5.dp)
                }
                Column(Modifier.selectableGroup()) {
                    for (theme in AppTheme.entries) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.small)
                                .selectable(
                                    selected = theme == state.theme,
                                    enabled = !state.isLoading && !state.isSaving,
                                    role = Role.RadioButton,
                                    onClick = { onTheme(theme) },
                                )
                                .padding(horizontal = 4.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = theme == state.theme, onClick = null)
                            Text(
                                text = stringResource(
                                    when (theme) {
                                        AppTheme.SYSTEM -> R.string.settings_system
                                        AppTheme.LIGHT -> R.string.settings_light
                                        AppTheme.DARK -> R.string.settings_dark
                                    },
                                ),
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.padding(start = 12.dp),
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
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(stringResource(R.string.settings_library_section), style = MaterialTheme.typography.titleMedium)
                Text(
                    text = stringResource(R.string.settings_rescan_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!hasPermission) {
                    Text(
                        text = stringResource(R.string.library_permission),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(onClick = onPermission, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.library_grant_permission))
                    }
                    OutlinedButton(onClick = onOpenSettings, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.library_open_settings))
                    }
                }
                Button(
                    onClick = onScan,
                    enabled = hasPermission && !state.isScanning,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(VinylIcons.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.library_rescan))
                }
                if (state.isScanning) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.5.dp)
                        Text(stringResource(R.string.library_loading), style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (state.scanCompleted) {
                    Text(
                        text = stringResource(R.string.settings_scan_done),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(VinylIcons.Tune, contentDescription = null, modifier = Modifier.size(20.dp))
                    Text(stringResource(R.string.settings_crossfade_section), style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    text = if (state.crossfadeDurationSec == 0) {
                        stringResource(R.string.settings_crossfade_off)
                    } else {
                        stringResource(R.string.settings_crossfade_duration, state.crossfadeDurationSec)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Slider(
                    value = state.crossfadeDurationSec.toFloat(),
                    onValueChange = { onCrossfadeDuration(it.roundToInt()) },
                    valueRange = 0f..SettingsStore.MAX_CROSSFADE_SECONDS.toFloat(),
                    steps = SettingsStore.MAX_CROSSFADE_SECONDS - 1,
                    enabled = !state.isLoading,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.settings_crossfade_same_album), style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = stringResource(R.string.settings_crossfade_same_album_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = state.crossfadeSkipSameAlbum,
                        onCheckedChange = onCrossfadeSkipSameAlbum,
                        enabled = !state.isLoading && state.crossfadeDurationSec > 0,
                    )
                }
            }
        }

        if (onDebug != null) {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.large)
                    .clickable(onClick = onDebug),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.tertiaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = VinylIcons.BugReport,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(stringResource(R.string.settings_debug_title), style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = stringResource(R.string.settings_debug_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(
                        imageVector = VinylIcons.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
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
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = state.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onRetry) { Text(stringResource(R.string.library_retry)) }
                }
            }
        }
    }
}

@Preview(name = "Settings - Light", showBackground = true)
@Composable
private fun SettingsPreview() {
    VinylTheme { Surface { SettingsScreen(SettingsUiState(isLoading = false), true, {}, {}, {}, {}, {}) } }
}

@Preview(name = "Settings - Dark", showBackground = true)
@Composable
private fun SettingsDarkPreview() {
    VinylTheme(isDarkTheme = true) {
        Surface {
            SettingsScreen(
                state = SettingsUiState(theme = AppTheme.DARK, isLoading = false, errorMessage = "Không quét được nhạc"),
                hasPermission = false,
                onTheme = {},
                onScan = {},
                onRetry = {},
                onPermission = {},
                onOpenSettings = {},
            )
        }
    }
}
