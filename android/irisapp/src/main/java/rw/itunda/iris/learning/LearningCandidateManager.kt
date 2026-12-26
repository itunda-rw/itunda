package rw.itunda.iris.learning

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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Explicit owner-facing intake and review UI. It never silently learns from chat history. */
@Composable
fun LearningCandidateManager(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { LocalLearningCandidateStore(context) }
    val ownerAccess = remember { OwnerAccessStore(context) }
    var ownerConfigured by remember { mutableStateOf<Boolean?>(null) }
    var ownerAuthenticated by remember { mutableStateOf(false) }
    var ownerPin by remember { mutableStateOf("") }
    var confirmOwnerPin by remember { mutableStateOf("") }
    var content by remember { mutableStateOf("") }
    var firstSource by remember { mutableStateOf("") }
    var secondSource by remember { mutableStateOf("") }
    var candidates by remember { mutableStateOf(emptyList<LearningCandidate>()) }
    var status by remember { mutableStateOf("General knowledge only. Personal information is not accepted here.") }
    var busy by remember { mutableStateOf(false) }

    fun refresh() {
        if (!ownerAuthenticated) return
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { store.listGeneralCandidates() } }
                .onSuccess { candidates = it }
                .onFailure { status = it.message ?: "Could not open the learning review queue." }
        }
    }

    LaunchedEffect(ownerAccess) {
        ownerConfigured = runCatching { withContext(Dispatchers.IO) { ownerAccess.isConfigured() } }
            .getOrElse {
                status = it.message ?: "Owner access could not be checked. Review remains locked."
                true
            }
    }
    LaunchedEffect(ownerAuthenticated) { if (ownerAuthenticated) refresh() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Teach Luna") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Add a general-knowledge candidate for review. Luna does not automatically trust it or change her model.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it.take(AdaptiveLearningPolicy.MAX_CONTENT_CHARACTERS) },
                    label = { Text("What should Luna learn?") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    maxLines = 4,
                )
                OutlinedTextField(
                    value = firstSource,
                    onValueChange = { firstSource = it.take(120) },
                    label = { Text("Supporting reference 1") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                OutlinedTextField(
                    value = secondSource,
                    onValueChange = { secondSource = it.take(120) },
                    label = { Text("Supporting reference 2") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                Text("References are contributor-provided and are not independently verified by this offline intake screen. Review them before approval.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(
                    onClick = {
                        val fact = content.trim()
                        val sourceA = firstSource.trim()
                        val sourceB = secondSource.trim()
                        if (fact.isEmpty() || sourceA.isEmpty() || sourceB.isEmpty()) {
                            status = "Enter the knowledge and both references."
                        } else if (sourceA.equals(sourceB, ignoreCase = true)) {
                            status = "The two references must be different."
                        } else {
                            busy = true
                            scope.launch {
                                val result = runCatching {
                                    withContext(Dispatchers.IO) {
                                        store.submit(
                                            LearningSubmission(
                                                content = fact,
                                                scope = LearningScope.GENERAL_KNOWLEDGE,
                                                sourceReference = "Contributor references: $sourceA | $sourceB",
                                                confidence = 0.65f,
                                                corroboratingSourceCount = 2,
                                            ),
                                        )
                                    }
                                }
                                result.onSuccess { evaluation ->
                                    status = evaluation.reason
                                    if (evaluation.decision == LearningDecision.QUEUE_GENERAL_CANDIDATE) {
                                        content = ""; firstSource = ""; secondSource = ""
                                        refresh()
                                    }
                                }.onFailure { status = it.message ?: "Could not save this candidate." }
                                busy = false
                            }
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (busy) "Saving…" else "Add to review queue") }

                Text("Owner review", style = MaterialTheme.typography.titleSmall)
                when {
                    ownerConfigured == null -> Text("Checking owner access…", style = MaterialTheme.typography.bodySmall)
                    !ownerAuthenticated && ownerConfigured == false -> {
                        Text("Set an owner PIN on this phone. The first person to complete setup becomes the owner for this installation. Keep the PIN private; it cannot be recovered.", style = MaterialTheme.typography.bodySmall)
                        OutlinedTextField(value = ownerPin, onValueChange = { ownerPin = it.filter(Char::isDigit).take(12) }, label = { Text("Create owner PIN (6–12 digits)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                        OutlinedTextField(value = confirmOwnerPin, onValueChange = { confirmOwnerPin = it.filter(Char::isDigit).take(12) }, label = { Text("Confirm owner PIN") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                        Button(
                            enabled = !busy && ownerPin.length in 6..12 && ownerPin == confirmOwnerPin,
                            onClick = {
                                busy = true
                                val pin = ownerPin.toCharArray()
                                scope.launch {
                                    val result = runCatching { withContext(Dispatchers.IO) { ownerAccess.configure(pin) } }
                                    result.onSuccess {
                                        ownerConfigured = true
                                        ownerAuthenticated = true
                                        ownerPin = ""; confirmOwnerPin = ""
                                        status = "Owner access is set up on this phone."
                                    }.onFailure { status = it.message ?: "Could not set up owner access." }
                                    busy = false
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(if (busy) "Setting up…" else "Set owner PIN") }
                    }
                    !ownerAuthenticated -> {
                        Text("Enter the owner PIN to view and review learning candidates. Five incorrect attempts trigger a five-minute lockout.", style = MaterialTheme.typography.bodySmall)
                        OutlinedTextField(value = ownerPin, onValueChange = { ownerPin = it.filter(Char::isDigit).take(12) }, label = { Text("Owner PIN") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                        Button(
                            enabled = !busy && ownerPin.isNotEmpty(),
                            onClick = {
                                busy = true
                                val pin = ownerPin.toCharArray()
                                ownerPin = ""
                                scope.launch {
                                    val result = runCatching { withContext(Dispatchers.IO) { ownerAccess.verify(pin) } }
                                    result.onSuccess { verification ->
                                        when (verification) {
                                            OwnerPinResult.SUCCESS -> { ownerAuthenticated = true; status = "Owner access verified." }
                                            OwnerPinResult.LOCKED_OUT -> status = "Owner access is temporarily locked. Wait five minutes before trying again."
                                            OwnerPinResult.INVALID_PIN -> status = "That PIN is incorrect."
                                            OwnerPinResult.NOT_CONFIGURED -> { ownerConfigured = false; status = "Owner access needs to be set up." }
                                        }
                                    }.onFailure { status = it.message ?: "Owner access check failed. Review remains locked." }
                                    busy = false
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(if (busy) "Checking…" else "Unlock review") }
                    }
                    else -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Owner access verified for this session.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            TextButton(onClick = { ownerAuthenticated = false; candidates = emptyList(); ownerPin = "" }) { Text("Lock") }
                        }
                        if (candidates.isEmpty()) {
                            Text("No general-knowledge candidates yet.", style = MaterialTheme.typography.bodySmall)
                        } else {
                            LazyColumn(modifier = Modifier.heightIn(max = 220.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(candidates, key = { it.id }) { candidate ->
                                    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(candidate.content, style = MaterialTheme.typography.bodyMedium)
                                        Text(candidate.status.name.replace('_', ' '), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(candidate.sourceReference, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        if (candidate.status == LearningCandidateStatus.PENDING_REVIEW) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                TextButton(onClick = {
                                                    busy = true
                                                    scope.launch {
                                                        runCatching { withContext(Dispatchers.IO) { store.review(candidate.id, approved = true) } }
                                                            .onSuccess { candidates = it; status = "Approved for the next processing stage. Luna's model has not changed." }
                                                            .onFailure { status = it.message ?: "Approval failed." }
                                                        busy = false
                                                    }
                                                }, enabled = !busy) { Text("Approve") }
                                                TextButton(onClick = {
                                                    busy = true
                                                    scope.launch {
                                                        runCatching { withContext(Dispatchers.IO) { store.review(candidate.id, approved = false) } }
                                                            .onSuccess { candidates = it; status = "Candidate rejected." }
                                                            .onFailure { status = it.message ?: "Rejection failed." }
                                                        busy = false
                                                    }
                                                }, enabled = !busy) { Text("Reject") }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onClick = { ownerAuthenticated = false; ownerPin = ""; confirmOwnerPin = ""; onDismiss() }) { Text("Done") } },
    )
}
