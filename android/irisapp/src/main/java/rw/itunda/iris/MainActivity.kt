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
import androidx.compose.ui.unit.dp
import rw.itunda.core.designsystem.theme.IdsTheme
import rw.itunda.iris.ai.UnavailableLocalInferenceEngine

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
    val engine = remember { UnavailableLocalInferenceEngine() }
    var input by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Local AI is not configured yet.") }
    var showModels by remember { mutableStateOf(false) }
    val messages = remember { mutableStateListOf<ChatLine>() }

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
                Text(if (showModels) "On-device models" else "Private on-device AI",
                    style = MaterialTheme.typography.titleMedium)
                Text(
                    if (showModels) "No model has been approved for installation yet. Iris will only offer models with verified source, compatibility details and SHA-256 checksums."
                    else status,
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
                            status = "Your message is saved only in this screen. The local model runtime is not installed, so Iris has not generated a reply."
                            messages.add(ChatLine("I can't answer yet because the on-device AI model is not installed. No cloud service was contacted.", false))
                        }
                    },
                    enabled = input.isNotBlank(),
                ) { Text("Send") }
            }
        } else {
            Spacer(Modifier.weight(1f))
            Text("Model downloads are not enabled yet. Model files will be verified locally before Iris can load them.",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(vertical = 20.dp))
        }
    }
}
