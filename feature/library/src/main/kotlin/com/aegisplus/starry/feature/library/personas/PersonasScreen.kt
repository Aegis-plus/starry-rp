package com.aegisplus.starry.feature.library.personas

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Face
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aegisplus.starry.core.designsystem.component.EmptyState
import com.aegisplus.starry.core.designsystem.component.StarryAvatar
import com.aegisplus.starry.core.designsystem.theme.StarryTheme
import com.aegisplus.starry.core.model.Persona
import com.aegisplus.starry.core.model.PersonaPosition
import com.aegisplus.starry.feature.library.R

@Composable
internal fun PersonasRoute(onBack: () -> Unit, viewModel: PersonasViewModel = hiltViewModel()) {
    val personas by viewModel.personas.collectAsStateWithLifecycle()
    PersonasScreen(
        personas = personas.orEmpty(),
        onBack = onBack,
        onSave = viewModel::save,
        onSetDefault = viewModel::setDefault,
        onDelete = viewModel::delete,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PersonasScreen(
    personas: List<Persona>,
    onBack: () -> Unit,
    onSave: (Persona) -> Unit,
    onSetDefault: (String) -> Unit,
    onDelete: (String) -> Unit,
) {
    var editing by remember { mutableStateOf<Persona?>(null) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.feature_library_personas)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.feature_library_back))
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { editing = Persona(id = "", name = "") },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.feature_library_persona_new)) },
            )
        },
    ) { padding ->
        if (personas.isEmpty()) {
            EmptyState(
                title = stringResource(R.string.feature_library_personas_empty_title),
                body = stringResource(R.string.feature_library_personas_empty_body),
                icon = Icons.Outlined.Face,
                modifier = Modifier.padding(padding),
            )
        } else {
            LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(bottom = 88.dp)) {
                items(personas, key = { it.id }) { persona ->
                    ListItem(
                        modifier = Modifier.clickable { editing = persona },
                        leadingContent = { StarryAvatar(persona.name, imagePath = persona.avatarPath) },
                        supportingContent = {
                            Text(persona.description, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        },
                        trailingContent = {
                            RadioButton(selected = persona.isDefault, onClick = { onSetDefault(persona.id) })
                        },
                    ) { Text(persona.name) }
                }
            }
        }
    }
    editing?.let { persona ->
        PersonaDialog(
            initial = persona,
            onDismiss = { editing = null },
            onSave = {
                onSave(it)
                editing = null
            },
            onDelete = if (persona.id.isNotBlank()) {
                {
                    onDelete(persona.id)
                    editing = null
                }
            } else {
                null
            },
        )
    }
}

private val positions = listOf(PersonaPosition.InPrompt, PersonaPosition.AtDepth, PersonaPosition.None)

@Composable
private fun PersonaDialog(initial: Persona, onDismiss: () -> Unit, onSave: (Persona) -> Unit, onDelete: (() -> Unit)?) {
    var persona by remember(initial) { mutableStateOf(initial) }
    var depthText by remember(initial) { mutableStateOf(initial.depth.toString()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (initial.id.isBlank()) R.string.feature_library_persona_new else R.string.feature_library_persona_edit,
                ),
            )
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = persona.name,
                    onValueChange = { persona = persona.copy(name = it) },
                    label = { Text(stringResource(R.string.feature_library_persona_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = persona.description,
                    onValueChange = { persona = persona.copy(description = it) },
                    label = { Text(stringResource(R.string.feature_library_persona_description)) },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(stringResource(R.string.feature_library_persona_position))
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    positions.forEachIndexed { i, position ->
                        SegmentedButton(
                            selected = persona.position == position ||
                                (i == 0 && persona.position !in positions),
                            onClick = { persona = persona.copy(position = position) },
                            shape = SegmentedButtonDefaults.itemShape(i, positions.size),
                            icon = {},
                        ) { Text(stringResource(position.label()), maxLines = 1) }
                    }
                }
                if (persona.position == PersonaPosition.AtDepth) {
                    OutlinedTextField(
                        value = depthText,
                        onValueChange = { v ->
                            depthText = v
                            v.toIntOrNull()?.takeIf { it >= 0 }?.let { persona = persona.copy(depth = it) }
                        },
                        label = { Text(stringResource(R.string.feature_library_persona_depth)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (onDelete != null) {
                    TextButton(onClick = onDelete) { Text(stringResource(R.string.feature_library_delete)) }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(persona.copy(name = persona.name.trim())) },
                enabled = persona.name.isNotBlank(),
            ) { Text(stringResource(R.string.feature_library_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
    )
}

private fun PersonaPosition.label() = when (this) {
    PersonaPosition.AtDepth -> R.string.feature_library_persona_position_depth
    PersonaPosition.None -> R.string.feature_library_persona_position_none
    else -> R.string.feature_library_persona_position_prompt
}

@Preview
@Composable
private fun PersonasPreview() {
    StarryTheme {
        PersonasScreen(
            personas = listOf(Persona("1", "Alex", "A traveler.", isDefault = true), Persona("2", "Sam")),
            onBack = {}, onSave = {}, onSetDefault = {}, onDelete = {},
        )
    }
}
