package com.aegisplus.starry.feature.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Gavel
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aegisplus.starry.core.designsystem.theme.StarryTheme
import com.aegisplus.starry.core.designsystem.theme.supportsDynamicColor
import com.aegisplus.starry.core.model.AppSettings
import com.aegisplus.starry.core.model.ChatStyle
import com.aegisplus.starry.core.model.ThemeMode

private const val SOURCE_URL = "https://github.com/Aegis-plus/starry-rp"
private const val SILLYTAVERN_URL = "https://github.com/SillyTavern/SillyTavern"
private const val LICENSE_URL = "https://www.gnu.org/licenses/agpl-3.0.html"

@Composable
internal fun SettingsRoute(onOpenConnections: () -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    settings?.let {
        SettingsScreen(
            settings = it,
            onThemeMode = viewModel::setThemeMode,
            onAmoled = viewModel::setAmoledDark,
            onDynamicColor = viewModel::setDynamicColor,
            onChatStyle = viewModel::setChatStyle,
            onOpenConnections = onOpenConnections,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsScreen(
    settings: AppSettings,
    onThemeMode: (ThemeMode) -> Unit,
    onAmoled: (Boolean) -> Unit,
    onDynamicColor: (Boolean) -> Unit,
    onChatStyle: (ChatStyle) -> Unit,
    onOpenConnections: () -> Unit,
    dynamicColorSupported: Boolean = supportsDynamicColor(),
) {
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val uriHandler = LocalUriHandler.current
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        contentWindowInsets = WindowInsets(0),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.feature_settings_title)) },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState()),
        ) {
            SectionHeader(stringResource(R.string.feature_settings_ai))
            ListItem(
                modifier = Modifier.clickable(onClick = onOpenConnections),
                leadingContent = { Icon(Icons.Outlined.Hub, contentDescription = null) },
                supportingContent = { Text(stringResource(R.string.feature_settings_connections_body)) },
                trailingContent = { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null) },
            ) { Text(stringResource(R.string.feature_settings_connections)) }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            SectionHeader(stringResource(R.string.feature_settings_appearance))

            ListItem(
                leadingContent = { Icon(Icons.Outlined.DarkMode, contentDescription = null) },
                supportingContent = {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        val modes = ThemeMode.entries
                        modes.forEachIndexed { index, mode ->
                            SegmentedButton(
                                selected = settings.themeMode == mode,
                                onClick = { onThemeMode(mode) },
                                shape = SegmentedButtonDefaults.itemShape(index, modes.size),
                            ) { Text(stringResource(mode.label())) }
                        }
                    }
                },
            ) { Text(stringResource(R.string.feature_settings_theme)) }
            SwitchItem(
                icon = { Icon(Icons.Outlined.Contrast, contentDescription = null) },
                title = stringResource(R.string.feature_settings_amoled),
                body = stringResource(R.string.feature_settings_amoled_body),
                checked = settings.amoledDark,
                onCheckedChange = onAmoled,
            )
            if (dynamicColorSupported) {
                SwitchItem(
                    icon = { Icon(Icons.Outlined.Palette, contentDescription = null) },
                    title = stringResource(R.string.feature_settings_dynamic_color),
                    body = stringResource(R.string.feature_settings_dynamic_color_body),
                    checked = settings.useDynamicColor,
                    onCheckedChange = onDynamicColor,
                )
            }
            ListItem(
                supportingContent = {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        val styles = ChatStyle.entries
                        styles.forEachIndexed { index, style ->
                            SegmentedButton(
                                selected = settings.chatStyle == style,
                                onClick = { onChatStyle(style) },
                                shape = SegmentedButtonDefaults.itemShape(index, styles.size),
                            ) { Text(stringResource(style.label())) }
                        }
                    }
                },
            ) { Text(stringResource(R.string.feature_settings_chat_style)) }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            SectionHeader(stringResource(R.string.feature_settings_about))

            ListItem(
                leadingContent = { Icon(Icons.Outlined.Info, contentDescription = null) },
                supportingContent = { Text(appVersion()) },
            ) { Text(stringResource(R.string.feature_settings_version)) }
            LinkItem(
                icon = { Icon(Icons.Outlined.Code, contentDescription = null) },
                title = stringResource(R.string.feature_settings_source),
                body = SOURCE_URL.removePrefix("https://"),
                onClick = { uriHandler.openUri(SOURCE_URL) },
            )
            LinkItem(
                icon = { Icon(Icons.Outlined.Gavel, contentDescription = null) },
                title = stringResource(R.string.feature_settings_license),
                body = stringResource(R.string.feature_settings_license_body),
                onClick = { uriHandler.openUri(LICENSE_URL) },
            )
            LinkItem(
                icon = null,
                title = stringResource(R.string.feature_settings_credit),
                body = stringResource(R.string.feature_settings_credit_body),
                onClick = { uriHandler.openUri(SILLYTAVERN_URL) },
            )
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun SwitchItem(
    icon: @Composable () -> Unit,
    title: String,
    body: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    ListItem(
        modifier = Modifier.clickable(role = Role.Switch) { onCheckedChange(!checked) },
        leadingContent = icon,
        supportingContent = { Text(body) },
        trailingContent = { Switch(checked = checked, onCheckedChange = null) },
    ) { Text(title) }
}

@Composable
private fun LinkItem(
    icon: (@Composable () -> Unit)?,
    title: String,
    body: String,
    onClick: () -> Unit,
) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        leadingContent = icon,
        supportingContent = { Text(body) },
        trailingContent = { Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null) },
    ) { Text(title) }
}

@Composable
private fun appVersion(): String {
    val context = LocalContext.current
    return runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }.getOrNull() ?: "?"
}

private fun ThemeMode.label() = when (this) {
    ThemeMode.System -> R.string.feature_settings_theme_system
    ThemeMode.Light -> R.string.feature_settings_theme_light
    ThemeMode.Dark -> R.string.feature_settings_theme_dark
}

private fun ChatStyle.label() = when (this) {
    ChatStyle.Bubble -> R.string.feature_settings_chat_style_bubble
    ChatStyle.Flat -> R.string.feature_settings_chat_style_flat
    ChatStyle.Document -> R.string.feature_settings_chat_style_document
}

@Preview
@Composable
private fun SettingsPreview() {
    StarryTheme {
        SettingsScreen(AppSettings(), {}, {}, {}, {}, {}, dynamicColorSupported = true)
    }
}
