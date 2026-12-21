package com.aegisplus.starry.feature.connections.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aegisplus.starry.core.designsystem.theme.StarryTheme
import com.aegisplus.starry.core.llm.ConnectionTestResult
import com.aegisplus.starry.core.llm.UrlSecurity
import com.aegisplus.starry.core.model.ApiFamily
import com.aegisplus.starry.core.model.ApiProvider
import com.aegisplus.starry.core.model.ConnectionProfile
import com.aegisplus.starry.core.model.SamplerSettings
import com.aegisplus.starry.core.prompt.BuiltInTemplates
import com.aegisplus.starry.feature.connections.R
import com.aegisplus.starry.feature.connections.label

@Composable
internal fun ConnectionEditorRoute(onBack: () -> Unit, viewModel: ConnectionEditorViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.finished) { if (state.finished) onBack() }
    if (!state.loaded) return
    ConnectionEditorScreen(
        state = state,
        actions = EditorActions(
            onBack = onBack,
            onEdit = viewModel::edit,
            onEditSampler = viewModel::editSampler,
            onProvider = viewModel::setProvider,
            onApiKey = viewModel::setApiKeyInput,
            onClearKey = viewModel::clearSavedKey,
            onFetchModels = viewModel::fetchModels,
            onTest = viewModel::test,
            onSave = viewModel::save,
            onDelete = viewModel::delete,
        ),
    )
}

internal class EditorActions(
    val onBack: () -> Unit = {},
    val onEdit: ((ConnectionProfile) -> ConnectionProfile) -> Unit = {},
    val onEditSampler: ((SamplerSettings) -> SamplerSettings) -> Unit = {},
    val onProvider: (ApiProvider) -> Unit = {},
    val onApiKey: (String) -> Unit = {},
    val onClearKey: () -> Unit = {},
    val onFetchModels: () -> Unit = {},
    val onTest: () -> Unit = {},
    val onSave: () -> Unit = {},
    val onDelete: () -> Unit = {},
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ConnectionEditorScreen(state: ConnectionEditorState, actions: EditorActions) {
    val profile = state.profile
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(
                            if (state.isNew) R.string.feature_connections_new else R.string.feature_connections_edit,
                        ),
                    )
                },
                navigationIcon = {
                    IconButton(onClick = actions.onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.feature_connections_back))
                    }
                },
                actions = {
                    if (!state.isNew) {
                        IconButton(onClick = { confirmDelete = true }) {
                            Icon(Icons.Outlined.Delete, stringResource(R.string.feature_connections_delete))
                        }
                    }
                    TextButton(onClick = actions.onSave) { Text(stringResource(R.string.feature_connections_save)) }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = profile.name,
                onValueChange = { v -> actions.onEdit { it.copy(name = v) } },
                label = { Text(stringResource(R.string.feature_connections_name)) },
                placeholder = { Text(profile.provider.label()) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Picker(
                label = stringResource(R.string.feature_connections_provider),
                selected = profile.provider,
                options = ApiProvider.entries,
                optionLabel = { it.label() },
                onSelect = actions.onProvider,
            )
            BaseUrlField(profile.baseUrl) { v -> actions.onEdit { it.copy(baseUrl = v) } }
            ApiKeyField(state, actions)
            ModelField(state, actions)

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = actions.onTest, enabled = !state.testing) {
                    Text(stringResource(R.string.feature_connections_test))
                }
                when (val result = state.testResult) {
                    null -> if (state.testing) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    is ConnectionTestResult.Success -> StatusLine(
                        icon = { Icon(Icons.Outlined.CheckCircle, null, tint = MaterialTheme.colorScheme.primary) },
                        text = result.modelCount?.let {
                            pluralStringResource(R.plurals.feature_connections_test_ok_models, it, it)
                        } ?: stringResource(R.string.feature_connections_test_ok),
                    )
                    is ConnectionTestResult.Failure -> StatusLine(
                        icon = { Icon(Icons.Outlined.ErrorOutline, null, tint = MaterialTheme.colorScheme.error) },
                        text = result.message,
                    )
                }
            }

            SectionTitle(stringResource(R.string.feature_connections_prompt))
            if (profile.provider.family == ApiFamily.TextCompletion) {
                val none = stringResource(R.string.feature_connections_none)
                Picker(
                    label = stringResource(R.string.feature_connections_instruct),
                    selected = profile.instructTemplate,
                    options = listOf<String?>(null) + BuiltInTemplates.instructTemplateNames,
                    optionLabel = { it ?: none },
                    onSelect = { v -> actions.onEdit { it.copy(instructTemplate = v) } },
                )
                Picker(
                    label = stringResource(R.string.feature_connections_context),
                    selected = profile.contextTemplate,
                    options = listOf<String?>(null) + BuiltInTemplates.contextTemplateNames.filter { it != "Default" },
                    optionLabel = { it ?: "Default" },
                    onSelect = { v -> actions.onEdit { it.copy(contextTemplate = v) } },
                )
            } else {
                Picker(
                    label = stringResource(R.string.feature_connections_preset),
                    selected = profile.promptPreset,
                    options = listOf<String?>(null) + BuiltInTemplates.promptPresetNames.filter { it != "Default" },
                    optionLabel = { it ?: "Default" },
                    onSelect = { v -> actions.onEdit { it.copy(promptPreset = v) } },
                )
            }
            OutlinedTextField(
                value = profile.systemPrompt.orEmpty(),
                onValueChange = { v -> actions.onEdit { it.copy(systemPrompt = v.ifEmpty { null }) } },
                label = { Text(stringResource(R.string.feature_connections_system_prompt)) },
                supportingText = { Text(stringResource(R.string.feature_connections_system_prompt_body)) },
                minLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )
            if (profile.provider == ApiProvider.Claude || profile.provider == ApiProvider.Gemini) {
                SwitchRow(
                    title = stringResource(R.string.feature_connections_use_system_prompt),
                    checked = profile.useSystemPrompt,
                    onChange = { v -> actions.onEdit { it.copy(useSystemPrompt = v) } },
                )
            }
            SwitchRow(
                title = stringResource(R.string.feature_connections_show_reasoning),
                checked = profile.showReasoning,
                onChange = { v -> actions.onEdit { it.copy(showReasoning = v) } },
            )

            SectionTitle(stringResource(R.string.feature_connections_sampler))
            SamplerFields(profile, actions.onEditSampler)
            Spacer(Modifier.size(24.dp))
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.feature_connections_delete_title)) },
            text = { Text(profile.name) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    actions.onDelete()
                }) { Text(stringResource(R.string.feature_connections_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text(stringResource(R.string.feature_connections_cancel))
                }
            },
        )
    }
}

@Composable
private fun BaseUrlField(value: String, onChange: (String) -> Unit) {
    val security = UrlSecurity.of(value)
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(stringResource(R.string.feature_connections_base_url)) },
        singleLine = true,
        isError = value.isNotBlank() && (security == UrlSecurity.Invalid || security == UrlSecurity.CleartextPublic),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        supportingText = {
            when {
                value.isBlank() -> Unit
                security == UrlSecurity.Invalid -> Text(stringResource(R.string.feature_connections_url_invalid))
                security == UrlSecurity.CleartextPublic -> Text(stringResource(R.string.feature_connections_url_public))
                security == UrlSecurity.CleartextLocal -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Warning, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.tertiary)
                    Spacer(Modifier.size(4.dp))
                    Text(stringResource(R.string.feature_connections_url_local))
                }
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ApiKeyField(state: ConnectionEditorState, actions: EditorActions) {
    var visible by remember { mutableStateOf(false) }
    val required = state.profile.provider.needsApiKey
    OutlinedTextField(
        value = state.apiKeyInput,
        onValueChange = actions.onApiKey,
        label = {
            Text(
                stringResource(
                    if (required) R.string.feature_connections_api_key else R.string.feature_connections_api_key_optional,
                ),
            )
        },
        placeholder = { if (state.hasSavedKey) Text(stringResource(R.string.feature_connections_api_key_saved)) },
        singleLine = true,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(
                    if (visible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                    stringResource(R.string.feature_connections_api_key_toggle),
                )
            }
        },
        supportingText = if (state.hasSavedKey) {
            {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.feature_connections_api_key_saved_body), Modifier.weight(1f))
                    TextButton(onClick = actions.onClearKey) {
                        Text(stringResource(R.string.feature_connections_api_key_clear))
                    }
                }
            }
        } else {
            null
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModelField(state: ConnectionEditorState, actions: EditorActions) {
    var expanded by remember { mutableStateOf(false) }
    val query = state.profile.model
    val suggestions = state.models.filter { query.isBlank() || it.id.contains(query, ignoreCase = true) }.take(100)
    ExposedDropdownMenuBox(expanded = expanded && suggestions.isNotEmpty(), onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = query,
            onValueChange = { v ->
                actions.onEdit { it.copy(model = v) }
                expanded = true
            },
            label = { Text(stringResource(R.string.feature_connections_model)) },
            singleLine = true,
            supportingText = {
                when {
                    state.modelsError != null -> Text(state.modelsError, color = MaterialTheme.colorScheme.error)
                    state.models.isNotEmpty() ->
                        Text(pluralStringResource(R.plurals.feature_connections_models_count, state.models.size, state.models.size))
                }
            },
            trailingIcon = {
                if (state.modelsLoading) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    IconButton(onClick = actions.onFetchModels) {
                        Icon(Icons.Outlined.Refresh, stringResource(R.string.feature_connections_fetch_models))
                    }
                }
            },
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable),
        )
        ExposedDropdownMenu(expanded = expanded && suggestions.isNotEmpty(), onDismissRequest = { expanded = false }) {
            suggestions.forEach { model ->
                DropdownMenuItem(
                    text = { Text(model.displayName?.takeIf { it != model.id }?.let { "$it\n${model.id}" } ?: model.id) },
                    onClick = {
                        actions.onEdit { it.copy(model = model.id) }
                        expanded = false
                    },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                )
            }
        }
    }
}

@Composable
private fun SamplerFields(profile: ConnectionProfile, onEdit: ((SamplerSettings) -> SamplerSettings) -> Unit) {
    val s = profile.sampler
    val textCompletion = profile.provider.family == ApiFamily.TextCompletion
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        IntField(stringResource(R.string.feature_connections_max_tokens), s.maxTokens, Modifier.weight(1f)) { v ->
            onEdit { it.copy(maxTokens = v.coerceAtLeast(1)) }
        }
        IntField(stringResource(R.string.feature_connections_context_size), s.contextSize, Modifier.weight(1f)) { v ->
            onEdit { it.copy(contextSize = v.coerceAtLeast(512)) }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        DecimalField(stringResource(R.string.feature_connections_temperature), s.temperature, Modifier.weight(1f)) { v ->
            onEdit { it.copy(temperature = v) }
        }
        DecimalField("Top P", s.topP, Modifier.weight(1f)) { v -> onEdit { it.copy(topP = v) } }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        IntField("Top K", s.topK, Modifier.weight(1f)) { v -> onEdit { it.copy(topK = v.coerceAtLeast(0)) } }
        DecimalField("Min P", s.minP, Modifier.weight(1f)) { v -> onEdit { it.copy(minP = v) } }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        DecimalField(stringResource(R.string.feature_connections_frequency_penalty), s.frequencyPenalty, Modifier.weight(1f)) {
                v ->
            onEdit { it.copy(frequencyPenalty = v) }
        }
        DecimalField(stringResource(R.string.feature_connections_presence_penalty), s.presencePenalty, Modifier.weight(1f)) {
                v ->
            onEdit { it.copy(presencePenalty = v) }
        }
    }
    if (textCompletion) {
        DecimalField(stringResource(R.string.feature_connections_repetition_penalty), s.repetitionPenalty, Modifier.fillMaxWidth()) {
                v ->
            onEdit { it.copy(repetitionPenalty = v) }
        }
    }
    SwitchRow(
        title = stringResource(R.string.feature_connections_streaming),
        checked = s.streaming,
        onChange = { v -> onEdit { it.copy(streaming = v) } },
    )
}

@Composable
private fun IntField(label: String, value: Int, modifier: Modifier, onValue: (Int) -> Unit) =
    NumberField(label, value.toString(), KeyboardType.Number, modifier) { it.toIntOrNull()?.let(onValue) }

@Composable
private fun DecimalField(label: String, value: Double, modifier: Modifier, onValue: (Double) -> Unit) =
    NumberField(label, formatDecimal(value), KeyboardType.Decimal, modifier) {
        it.replace(',', '.').toDoubleOrNull()?.let(onValue)
    }

private fun formatDecimal(value: Double): String =
    if (value == value.toLong().toDouble()) value.toLong().toString() else value.toString()

/** Text field that keeps what the user typed and reports it only when it parses. */
@Composable
private fun NumberField(
    label: String,
    value: String,
    keyboardType: KeyboardType,
    modifier: Modifier,
    onText: (String) -> Unit,
) {
    var text by remember { mutableStateOf(value) }
    OutlinedTextField(
        value = text,
        onValueChange = {
            text = it
            onText(it)
        },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> Picker(label: String, selected: T, options: List<T>, optionLabel: (T) -> String, onSelect: (T) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = optionLabel(selected),
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(optionLabel(option)) },
                    onClick = {
                        onSelect(option)
                        expanded = false
                    },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                )
            }
        }
    }
}

@Composable
private fun SwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun StatusLine(icon: @Composable () -> Unit, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        icon()
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 12.dp),
    )
}

@Preview
@Composable
private fun ConnectionEditorPreview() {
    StarryTheme {
        ConnectionEditorScreen(
            state = ConnectionEditorState(
                loaded = true,
                profile = ConnectionProfile("1", "Home PC", ApiProvider.KoboldCpp, baseUrl = "http://192.168.1.20:5001"),
            ),
            actions = EditorActions(),
        )
    }
}
