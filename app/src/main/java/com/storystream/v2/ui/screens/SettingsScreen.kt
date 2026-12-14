package com.storystream.v2.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.storystream.v2.R
import com.storystream.v2.data.storage.LiveCacheManager
import com.storystream.v2.data.tts.ServerConnectionInfo
import com.storystream.v2.data.tts.ServerEndpointKind
import com.storystream.v2.domain.ServerStatus
import com.storystream.v2.ui.theme.ThemeMode
import com.storystream.v2.ui.theme.statusColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenPronunciation: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val connection by viewModel.connectionInfo.collectAsStateWithLifecycle()
    val libraryAudioBytes by viewModel.libraryAudioBytes.collectAsStateWithLifecycle()

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.action_settings)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ServerCard(viewModel, connection)
            AppearanceCard(settings.themeMode, viewModel::setThemeMode)
            PlaybackCard(settings.autoBookmark, viewModel::setAutoBookmark, onOpenPronunciation)
            StorageCard(libraryAudioBytes, viewModel.cacheSizeBytes, viewModel::clearCache)
        }
    }
}

@Composable
private fun ServerCard(viewModel: SettingsViewModel, connection: ServerConnectionInfo) {
    val focusManager = LocalFocusManager.current
    val primaryMalformed = SettingsViewModel.isMalformed(viewModel.primaryUrl)
    val fallbackMalformed = SettingsViewModel.isMalformed(viewModel.fallbackUrl)
    val canSave = viewModel.isLoaded && !viewModel.isTesting && !primaryMalformed && !fallbackMalformed
    val save = {
        focusManager.clearFocus()
        viewModel.saveAndTest()
    }

    SettingsCard(Icons.Outlined.Dns, stringResource(R.string.settings_server_title)) {
        UrlField(
            value = viewModel.primaryUrl,
            onValueChange = viewModel::onPrimaryUrlChange,
            label = stringResource(R.string.settings_primary_url_label),
            placeholder = stringResource(R.string.settings_primary_url_placeholder),
            isError = primaryMalformed,
            imeAction = ImeAction.Next,
        )
        UrlField(
            value = viewModel.fallbackUrl,
            onValueChange = viewModel::onFallbackUrlChange,
            label = stringResource(R.string.settings_fallback_url_label),
            placeholder = stringResource(R.string.settings_fallback_url_placeholder),
            isError = fallbackMalformed,
            imeAction = ImeAction.Done,
            onDone = save,
        )
        StatusBanner(connection)
        Button(onClick = save, enabled = canSave, modifier = Modifier.fillMaxWidth()) {
            if (viewModel.isTesting) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .padding(end = 10.dp)
                        .size(16.dp),
                    strokeWidth = 2.dp,
                )
            }
            Text(stringResource(R.string.settings_save_and_test))
        }
    }
}

@Composable
private fun UrlField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    isError: Boolean,
    imeAction: ImeAction,
    onDone: (() -> Unit)? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        isError = isError,
        supportingText = if (isError) {
            { Text(stringResource(R.string.settings_url_invalid)) }
        } else {
            null
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Uri,
            imeAction = imeAction,
        ),
        keyboardActions = KeyboardActions(onDone = onDone?.let { action -> { action() } }),
    )
}

@Composable
private fun StatusBanner(connection: ServerConnectionInfo) {
    val dotColor = when (connection.status) {
        ServerStatus.ONLINE -> MaterialTheme.statusColors.statusOnline
        ServerStatus.OFFLINE -> MaterialTheme.statusColors.statusOffline
        ServerStatus.CHECKING -> MaterialTheme.statusColors.statusChecking
        ServerStatus.NOT_CONFIGURED -> MaterialTheme.colorScheme.outline
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                Modifier
                    .size(8.dp)
                    .background(dotColor, CircleShape),
            )
            Text(text = statusText(connection), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun statusText(connection: ServerConnectionInfo): String {
    val label = stringResource(
        when (connection.status) {
            ServerStatus.ONLINE -> R.string.status_online
            ServerStatus.OFFLINE -> R.string.status_offline
            ServerStatus.CHECKING -> R.string.status_checking
            ServerStatus.NOT_CONFIGURED -> R.string.status_not_configured
        },
    )
    return when (connection.status) {
        ServerStatus.ONLINE -> {
            val endpoint = stringResource(
                if (connection.endpointKind == ServerEndpointKind.FALLBACK) {
                    R.string.settings_endpoint_fallback
                } else {
                    R.string.settings_endpoint_primary
                },
            )
            val details = listOfNotNull(connection.serverDevice, connection.latencyMs?.let { "$it ms" })
            val suffix = if (details.isEmpty()) "" else details.joinToString(" · ", " (", ")")
            "$label · $endpoint$suffix"
        }
        ServerStatus.OFFLINE -> listOfNotNull(label, connection.errorMessage).joinToString(" · ")
        ServerStatus.CHECKING, ServerStatus.NOT_CONFIGURED -> label
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppearanceCard(selected: ThemeMode, onSelect: (ThemeMode) -> Unit) {
    SettingsCard(Icons.Outlined.Palette, stringResource(R.string.settings_appearance_title)) {
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            ThemeMode.entries.forEachIndexed { index, mode ->
                SegmentedButton(
                    selected = mode == selected,
                    onClick = { onSelect(mode) },
                    shape = SegmentedButtonDefaults.itemShape(index, ThemeMode.entries.size),
                ) {
                    Text(
                        stringResource(
                            when (mode) {
                                ThemeMode.SYSTEM -> R.string.theme_system
                                ThemeMode.LIGHT -> R.string.theme_light
                                ThemeMode.DARK -> R.string.theme_dark
                            },
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun PlaybackCard(
    autoBookmark: Boolean,
    onAutoBookmarkChange: (Boolean) -> Unit,
    onOpenPronunciation: () -> Unit,
) {
    SettingsCard(Icons.Outlined.PlayCircle, stringResource(R.string.settings_playback_title)) {
        Row(
            modifier = Modifier.toggleable(
                value = autoBookmark,
                onValueChange = onAutoBookmarkChange,
                role = Role.Switch,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.settings_auto_bookmark_title),
                    style = MaterialTheme.typography.bodyLarge,
                )
                Text(
                    text = stringResource(R.string.settings_auto_bookmark_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            // The whole row is the toggle target.
            Switch(checked = autoBookmark, onCheckedChange = null)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onOpenPronunciation)
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.pronunciation_title),
                    style = MaterialTheme.typography.bodyLarge,
                )
                Text(
                    text = stringResource(R.string.settings_pronunciation_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null)
        }
    }
}

@Composable
private fun StorageCard(libraryAudioBytes: Long?, cacheSizeBytes: Long?, onClearCache: () -> Unit) {
    SettingsCard(Icons.Outlined.Storage, stringResource(R.string.settings_storage_title)) {
        Text(
            text = stringResource(
                R.string.settings_library_audio_size,
                libraryAudioBytes?.let(LiveCacheManager::formatBytes) ?: "…",
            ),
            style = MaterialTheme.typography.bodyLarge,
        )
        Text(
            text = stringResource(
                R.string.settings_cache_size,
                cacheSizeBytes?.let(LiveCacheManager::formatBytes) ?: "…",
            ),
            style = MaterialTheme.typography.bodyLarge,
        )
        OutlinedButton(onClick = onClearCache) {
            Text(stringResource(R.string.settings_clear_cache))
        }
    }
}

@Composable
private fun SettingsCard(
    icon: ImageVector,
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier
                            .padding(8.dp)
                            .size(20.dp),
                    )
                }
                Text(text = title, style = MaterialTheme.typography.titleMedium)
            }
            content()
        }
    }
}
