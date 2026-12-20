package rw.itunda.iris

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import rw.itunda.core.designsystem.theme.IdsTheme
import rw.itunda.iris.ai.UnavailableLocalInferenceEngine
import rw.itunda.iris.models.EmptyModelCatalog
import rw.itunda.iris.models.ModelStorage

private data class ChatLine(val text: String, val fromUser: Boolean)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            IdsTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    IrisChatScreen()
                }
            }
        }
    }
}

@Composable
private fun IrisChatScreen() {
    val context = LocalContext.current
    val inference = remember { UnavailableLocalInferenceEngine() }
    val catalog = remember { EmptyModelCatalog() }
    val storage = remember { ModelStorage(context) }
    var input by remember { mutableStateOf("") }
    var runtimeStatus by remember { mutableStateOf("Checking local runtime…") }
    var storageStatus by remember { mutableStateOf("Checking app storage…") }
    var showModels by remember { mutableStateOf(false) }
    val messages = remember { mutableStateListOf<ChatLine>() }
    val availableModels = remember { catalog.availableModels() }

    LaunchedEffect(inference, storage) {
        val status = inference.getStatus()
        runtimeStatus = status.detail ?: status.state.name
        storageStatus = runCatching {
            val bytes = storage.availableBytes()
            "Available device storage: ${bytes / (1024L * 1024L * 1024L)} GB"
        }.getOrElse { "Storage information is currently unavailable." }
    }

    Column(Modifier.fillMaxSize().padding(20.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column {
                Text("Iris", style = MaterialTheme.typography.headlineLarge)
                Text("Your personal assistant", style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Button(onClick = { showModels = !showModels }) {
                Text(if (showModels) "Chat" else "Models")
            }
        }
        Card(
            Modifier.fillMaxWidth().padding(top = 16.dp),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Column(Modifier.padding(16.dp)) {
                Text(if (showModels) "On-device model manager" else "Private on-device AI",
                    style = MaterialTheme.typography.titleMedium)
                Text(
                    if (showModels) "${availableModels.size} approved models available. No model can be installed until its artifact, license, compatibility and checksum are verified."
                    else runtimeStatus,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
        if (!showModels) {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(messages) { line ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = if (line.fromUser) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceVariant,
                        ),
                    ) {
                        Text(line.text, Modifier.padding(14.dp))
                    }
                }
                if (messages.isEmpty()) {
                    item {
                        Text("Ask Iris to help plan your day, find information, or organize tasks. Your conversations will stay on this device.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Message Iris…") },
                    maxLines = 4,
                )
                Button(
                    onClick = {
                        val prompt = input.trim()
                        if (prompt.isNotEmpty()) {
                            messages.add(ChatLine(prompt, true))
                            input = ""
                        }
                    },
                    enabled = input.isNotBlank(),
                ) { Text("Send") }
            }
        } else {
            Column(Modifier.weight(1f).fillMaxWidth().padding(vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Approved model catalogue: ${availableModels.size}")
                Text(storageStatus)
                Text("The model downloader and checksum verifier are implemented, but the catalogue is intentionally empty. No unverified model will be offered.")
                Text("Once a model is approved, Iris will ask you to review its license before downloading it.")
            }
        }
    }
}
