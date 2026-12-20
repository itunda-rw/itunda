package rw.itunda.iris

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Switch
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rw.itunda.iris.memory.LocalSemanticMemoryStore
import rw.itunda.iris.memory.SavedMemory
import rw.itunda.iris.memory.SemanticMemoryRules

@Composable
internal fun SemanticMemoryManager(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { LocalSemanticMemoryStore(context) }
    var memories by remember { mutableStateOf(emptyList<SavedMemory>()) }
    var content by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("preference") }
    var useForPersonalization by remember { mutableStateOf(true) }
    var editing by remember { mutableStateOf<SavedMemory?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<SavedMemory?>(null) }
    var status by remember { mutableStateOf("Loading saved memories…") }

    fun refresh() {
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { store.list() } }
                .onSuccess { memories = it; status = if (it.isEmpty()) "No saved memories yet." else "Stored only on this device." }
                .onFailure { status = it.message ?: "Could not read saved memories." }
        }
    }

    LaunchedEffect(store) { refresh() }

    if (!showEditor) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Saved memories") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Only memories you explicitly save appear here. They are encrypted on this device.")
                    Text(status, style = MaterialTheme.typography.bodySmall)
                    LazyColumn(Modifier.heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(memories, key = { it.id }) { memory ->
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(12.dp)) {
                                    Text(memory.category.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelMedium)
                                    Text(memory.content, style = MaterialTheme.typography.bodyMedium)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        TextButton(onClick = {
                                            editing = memory
                                            content = memory.content
                                            category = memory.category
                                            useForPersonalization = memory.useForPersonalization
                                            showEditor = true
                                        }) { Text("Edit") }
                                        TextButton(onClick = { deleteTarget = memory }) { Text("Delete") }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Row {
                    TextButton(onClick = {
                        editing = null
                        content = ""
                        category = "preference"
                        useForPersonalization = true
                        showEditor = true
                    }) { Text("Add memory") }
                    TextButton(onClick = onDismiss) { Text("Done") }
                }
            },
        )
    }

    if (showEditor) {
        AlertDialog(
            onDismissRequest = { showEditor = false },
            title = { Text(if (editing == null) "Save a memory" else "Edit memory") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("This text will be saved exactly as written. Iris will not infer or add details.")
                    OutlinedTextField(
                        value = category,
                        onValueChange = { category = it.trim().lowercase() },
                        label = { Text("Category") },
                        supportingText = { Text("profile, preference, goal, relationship, other") },
                        singleLine = true,
                    )
                    Row(horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text("Use in Iris responses", style = MaterialTheme.typography.bodyMedium)
                            Text("Turn off to keep this memory saved but exclude it from AI context.", style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(checked = useForPersonalization, onCheckedChange = { useForPersonalization = it })
                    }
                    OutlinedTextField(
                        value = content,
                        onValueChange = { if (it.length <= 500) content = it },
                        label = { Text("Memory") },
                        supportingText = { Text("${content.length}/500 characters") },
                        minLines = 2,
                        maxLines = 5,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = content.isNotBlank() && category in SemanticMemoryRules.categories,
                    onClick = {
                        val previous = editing
                        val now = System.currentTimeMillis()
                        val memory = SavedMemory(
                            id = previous?.id ?: java.util.UUID.randomUUID().toString(),
                            category = category,
                            content = content.trim(),
                            createdAtEpochMillis = previous?.createdAtEpochMillis ?: now,
                            updatedAtEpochMillis = now,
                            useForPersonalization = useForPersonalization,
                        )
                        scope.launch {
                            runCatching { withContext(Dispatchers.IO) { store.save(memory) } }
                                .onSuccess {
                                    memories = it
                                    status = "Memory saved on this device."
                                    showEditor = false
                                }
                                .onFailure { status = it.message ?: "Could not save memory." }
                        }
                    },
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showEditor = false }) { Text("Cancel") } },
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete this memory?") },
            text = { Text("“${target.content}” will be removed from this device.") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        runCatching { withContext(Dispatchers.IO) { store.delete(target.id) } }
                            .onSuccess { memories = it; status = "Memory deleted."; deleteTarget = null }
                            .onFailure { status = it.message ?: "Could not delete memory."; deleteTarget = null }
                    }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Keep") } },
        )
    }
}
