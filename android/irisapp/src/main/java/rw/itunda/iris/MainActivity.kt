package rw.itunda.iris

import android.os.Bundle
import android.content.Intent
import android.net.Uri
import android.Manifest
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import rw.itunda.core.designsystem.theme.IdsTheme
import rw.itunda.iris.ai.UnavailableLocalInferenceEngine
import rw.itunda.iris.models.IrisModelCatalog
import rw.itunda.iris.models.ModelDownloader
import rw.itunda.iris.models.ModelDescriptor
import rw.itunda.iris.models.InstalledModel
import rw.itunda.iris.memory.LocalConversationStore
import rw.itunda.iris.memory.StoredConversationMessage
import rw.itunda.iris.models.ModelStorage
import rw.itunda.iris.tools.LocalReminderScheduler
import rw.itunda.iris.tools.ReminderRecord
import rw.itunda.iris.tools.PreparedReminder
import java.util.UUID
import java.time.Instant
import java.util.Calendar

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
    val scope = rememberCoroutineScope()
    val inference = remember { UnavailableLocalInferenceEngine() }
    val catalog = remember { IrisModelCatalog() }
    val storage = remember { ModelStorage(context) }
    val modelDownloader = remember { ModelDownloader(storage) }
    val conversationStore = remember { LocalConversationStore(context) }
    var input by remember { mutableStateOf("") }
    var persistenceJob by remember { mutableStateOf<Job?>(null) }
    var runtimeStatus by remember { mutableStateOf("Checking local runtime…") }
    var storageStatus by remember { mutableStateOf("Checking app storage…") }
    var modelInstallStatus by remember { mutableStateOf("Checking local AI model…") }
    var modelDownloadProgress by remember { mutableFloatStateOf(0f) }
    var modelDownloadRunning by remember { mutableStateOf(false) }
    var modelDownloadStarted by remember { mutableStateOf(false) }
    var showModelLicenseConsent by remember { mutableStateOf(false) }
    var installedModel by remember { mutableStateOf<InstalledModel?>(null) }
    var showModels by remember { mutableStateOf(false) }
    var showMemoryManager by remember { mutableStateOf(false) }
    var showReminderEditor by remember { mutableStateOf(false) }
    var showReminderManager by remember { mutableStateOf(false) }
    var reminderRecords by remember { mutableStateOf(emptyList<ReminderRecord>()) }
    var reminderTitle by remember { mutableStateOf("") }
    var reminderDateTime by remember { mutableLongStateOf(System.currentTimeMillis() + 5 * 60 * 1000L) }
    var pendingReminder by remember { mutableStateOf<PreparedReminder?>(null) }
    var editingReminderId by remember { mutableStateOf<UUID?>(null) }
    var persistenceStatus by remember { mutableStateOf("Opening encrypted history…") }
    val reminderScheduler = remember { LocalReminderScheduler(context) }
    fun refreshReminders() { reminderRecords = runCatching { reminderScheduler.reminders().sortedBy { it.dueAtEpochMillis } }.getOrDefault(emptyList()) }
    fun scheduleConfirmed(reminder: PreparedReminder) {
        runCatching {
            val editingId = editingReminderId
            if (editingId != null) reminderScheduler.reschedule(editingId, reminder, userConfirmed = true)
            else reminderScheduler.schedule(reminder, userConfirmed = true)
        }
            .onSuccess { persistenceStatus = if (editingReminderId != null) "Reminder updated." else "Reminder scheduled on this device."; editingReminderId = null; refreshReminders() }
            .onFailure { persistenceStatus = it.message ?: "Could not schedule reminder." }
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val reminder = pendingReminder
        pendingReminder = null
        if (granted && reminder != null) scheduleConfirmed(reminder)
        else persistenceStatus = "Notification permission was not granted. No reminder was scheduled."
    }
    var showClearConfirmation by remember { mutableStateOf(false) }
    var historyReady by remember { mutableStateOf(false) }
    val messages = remember { mutableStateListOf<StoredConversationMessage>() }
    val availableModels = remember { catalog.availableModels() }

    val primaryModel = availableModels.firstOrNull()

    fun beginModelInstall(model: ModelDescriptor) {
        if (modelDownloadRunning || modelDownloadStarted) return
        modelDownloadStarted = true
        modelDownloadRunning = true
        modelInstallStatus = "Preparing secure model download…"
        scope.launch {
            try {
                val accepted = context.getSharedPreferences("iris_model_setup", 0).getBoolean("qwen3_license_accepted_v1", false)
                val installed = modelDownloader.downloadAndInstall(model, licenseAccepted = accepted) { progress ->
                    scope.launch {
                        modelDownloadProgress = progress.fraction
                        modelInstallStatus = "Downloading AI model: ${(progress.fraction * 100).toInt()}%"
                    }
                }
                installedModel = installed
                modelDownloadProgress = 1f
                modelInstallStatus = "Model downloaded and SHA-256 verified on this device."
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                modelInstallStatus = error.message ?: "Model installation failed. Reopen Iris to resume the partial download."
                modelDownloadStarted = false
            } finally {
                modelDownloadRunning = false
            }
        }
    }

    LaunchedEffect(primaryModel?.id) {
        val model = primaryModel ?: return@LaunchedEffect
        installedModel = withContext(Dispatchers.IO) { storage.findInstalled(model) }
        if (installedModel != null) modelInstallStatus = "AI model installed and integrity-checked."
        else {
            val accepted = context.getSharedPreferences("iris_model_setup", 0).getBoolean("qwen3_license_accepted_v1", false)
            if (accepted) beginModelInstall(model) else showModelLicenseConsent = true
        }
    }

    if (showModelLicenseConsent && primaryModel != null) {
        AlertDialog(
            onDismissRequest = { showModelLicenseConsent = false },
            title = { Text("Set up Iris Local AI") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Iris will download the Qwen3 0.6B INT4 model (about 347 MB) from its pinned Hugging Face release and store it privately on this phone. The downloaded file is checked against its published SHA-256 before installation. The model is licensed under Apache-2.0. This uses your internet connection; your conversations are not uploaded.")
                    TextButton(onClick = {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(primaryModel.licenseUrl)))
                    }) { Text("Read Apache-2.0 license") }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    context.getSharedPreferences("iris_model_setup", 0).edit().putBoolean("qwen3_license_accepted_v1", true).apply()
                    showModelLicenseConsent = false
                    beginModelInstall(primaryModel)
                }) { Text("Accept & install") }
            },
            dismissButton = { TextButton(onClick = { showModelLicenseConsent = false }) { Text("Not now") } },
        )
    }

    LaunchedEffect(inference, storage, conversationStore) {
        runtimeStatus = runCatching {
            val status = inference.getStatus()
            status.detail ?: status.state.name
        }.getOrElse { "Local AI runtime status unavailable." }
        storageStatus = runCatching {
            val bytes = withContext(Dispatchers.IO) { storage.availableBytes() }
            "Available device storage: ${bytes / (1024L * 1024L * 1024L)} GB"
        }.getOrElse { "Storage information is currently unavailable." }
        runCatching {
            val restored = withContext(Dispatchers.IO) { conversationStore.load() }
            messages.clear()
            messages.addAll(restored)
            persistenceStatus = "Encrypted on-device history"
            historyReady = true
        }.onFailure {
            persistenceStatus = "Could not open encrypted history. Sending is disabled to protect existing data."
        }
    }

    LaunchedEffect(reminderScheduler) { refreshReminders() }

    if (showMemoryManager) SemanticMemoryManager(onDismiss = { showMemoryManager = false })

    if (showReminderManager) {
        AlertDialog(
            onDismissRequest = { showReminderManager = false },
            title = { Text("Your reminders") },
            text = {
                if (reminderRecords.isEmpty()) Text("No upcoming reminders are saved on this device.")
                else LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(reminderRecords, key = { it.id.toString() }) { record ->
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp)) {
                                Text(record.title, style = MaterialTheme.typography.titleSmall)
                                Text(java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(java.util.Date(record.dueAtEpochMillis)), style = MaterialTheme.typography.bodySmall)
                                Row {
                                    TextButton(onClick = {
                                        editingReminderId = record.id
                                        reminderTitle = record.title
                                        reminderDateTime = record.dueAtEpochMillis
                                        showReminderManager = false
                                        showReminderEditor = true
                                    }) { Text("Reschedule") }
                                    TextButton(onClick = {
                                    runCatching { reminderScheduler.cancel(record.id) }
                                        .onSuccess { persistenceStatus = "Reminder cancelled."; refreshReminders() }
                                        .onFailure { persistenceStatus = it.message ?: "Could not cancel reminder." }
                                    }) { Text("Cancel reminder") }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showReminderManager = false }) { Text("Done") } },
        )
    }

    if (showReminderEditor) {
        AlertDialog(
            onDismissRequest = { showReminderEditor = false; editingReminderId = null },
            title = { Text(if (editingReminderId == null) "New reminder" else "Reschedule reminder") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = reminderTitle,
                        onValueChange = { reminderTitle = it.take(120) },
                        label = { Text("What should Iris remind you about?") },
                        singleLine = true,
                    )
                    val formatted = java.text.DateFormat.getDateTimeInstance(
                        java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT
                    ).format(java.util.Date(reminderDateTime))
                    Text("Scheduled for: $formatted")
                    Text("Iris uses a local notification on this device. Android may ask permission before scheduling; no reminder is created unless you confirm here.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = {
                            val calendar = Calendar.getInstance().apply { timeInMillis = reminderDateTime }
                            DatePickerDialog(
                                context,
                                { _, year, month, day ->
                                    val updated = Calendar.getInstance().apply {
                                        timeInMillis = reminderDateTime
                                        set(Calendar.YEAR, year); set(Calendar.MONTH, month); set(Calendar.DAY_OF_MONTH, day)
                                    }
                                    reminderDateTime = updated.timeInMillis
                                },
                                calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH), calendar.get(Calendar.DAY_OF_MONTH),
                            ).show()
                        }) { Text("Choose date") }
                        TextButton(onClick = {
                            val calendar = Calendar.getInstance().apply { timeInMillis = reminderDateTime }
                            TimePickerDialog(
                                context,
                                { _, hour, minute ->
                                    val updated = Calendar.getInstance().apply {
                                        timeInMillis = reminderDateTime
                                        set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, minute); set(Calendar.SECOND, 0)
                                    }
                                    reminderDateTime = updated.timeInMillis
                                },
                                calendar.get(Calendar.HOUR_OF_DAY), calendar.get(Calendar.MINUTE), false,
                            ).show()
                        }) { Text("Choose time") }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val title = reminderTitle.trim()
                    val instant = Instant.ofEpochMilli(reminderDateTime)
                    if (title.isNotEmpty() && instant.isAfter(Instant.now())) {
                        val prepared = PreparedReminder(title, instant.toString())
                        showReminderEditor = false
                        pendingReminder = prepared
                        if (Build.VERSION.SDK_INT >= 33 &&
                            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                        ) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            pendingReminder = null
                            scheduleConfirmed(prepared)
                        }
                        reminderTitle = ""
                    } else {
                        persistenceStatus = if (title.isEmpty()) "Enter a reminder title." else "Choose a future date and time."
                    }
                }) { Text(if (editingReminderId == null) "Confirm & schedule" else "Confirm new time") }
            },
            dismissButton = { TextButton(onClick = { showReminderEditor = false; editingReminderId = null }) { Text("Cancel") } },
        )
    }

    if (showClearConfirmation) {
        AlertDialog(
            onDismissRequest = { showClearConfirmation = false },
            title = { Text("Clear conversation history?") },
            text = { Text("This permanently deletes the locally stored encrypted conversation history from this device.") },
            confirmButton = {
                TextButton(onClick = {
                    showClearConfirmation = false
                    val previous = persistenceJob
                    persistenceJob = scope.launch {
                        previous?.join()
                        runCatching { withContext(Dispatchers.IO) { conversationStore.clear() } }
                            .onSuccess {
                                messages.clear()
                                persistenceStatus = "Encrypted history cleared"
                            }
                            .onFailure { persistenceStatus = "Could not clear encrypted history." }
                    }
                }) { Text("Clear history") }
            },
            dismissButton = { TextButton(onClick = { showClearConfirmation = false }) { Text("Cancel") } },
        )
    }

    Column(Modifier.fillMaxSize().padding(20.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column {
                Text("Iris", style = MaterialTheme.typography.headlineLarge)
                Text("Your personal assistant", style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!showModels) {
                    TextButton(onClick = { showMemoryManager = true }) { Text("Memories") }
                    TextButton(onClick = { refreshReminders(); showReminderManager = true }) { Text("My reminders") }
                    TextButton(onClick = {
                        editingReminderId = null
                        reminderTitle = ""
                        reminderDateTime = System.currentTimeMillis() + 5 * 60 * 1000L
                        showReminderEditor = true
                    }) { Text("Reminder") }
                }
                if (!showModels && messages.isNotEmpty()) {
                    TextButton(onClick = { showClearConfirmation = true }) { Text("Clear") }
                }
                Button(onClick = { showModels = !showModels }) { Text(if (showModels) "Chat" else "Models") }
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
                    if (showModels) "${availableModels.size} approved models available. No unverified model can be installed."
                    else runtimeStatus,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 6.dp),
                )
                if (!showModels) {
                    Text(
                        modelInstallStatus,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 8.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (modelDownloadRunning) {
                        LinearProgressIndicator(
                            progress = modelDownloadProgress,
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        )
                    }
                    if (installedModel == null) {
                        TextButton(
                            onClick = { showModels = true },
                            modifier = Modifier.padding(top = 2.dp),
                        ) { Text(if (modelDownloadRunning) "View model download" else "Set up local AI model") }
                    } else {
                        Text(
                            "Model file verified on this device. AI replies are not enabled until the local runtime is connected.",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 6.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        if (!showModels) {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(messages, key = { it.id }) { line ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = if (line.role == "user") MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceVariant,
                        ),
                    ) { Text(line.content, Modifier.padding(14.dp)) }
                }
                if (messages.isEmpty()) {
                    item {
                        Text("Ask Iris to help plan your day, find information, or organize tasks. Your encrypted conversation history stays on this device.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Text(persistenceStatus, style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                "AI replies are not enabled in this build yet. You can install and verify the model from Models, but sending messages is disabled until the on-device runtime is connected.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp, bottom = 6.dp),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = input, onValueChange = { input = it },
                    modifier = Modifier.weight(1f), placeholder = { Text("Message Iris…") }, maxLines = 4)
                Button(
                    onClick = {
                        val prompt = input.trim()
                        if (prompt.isNotEmpty()) {
                            val pending = StoredConversationMessage(
                                id = UUID.randomUUID().toString(), role = "user", content = prompt,
                                createdAtEpochMillis = System.currentTimeMillis(),
                            )
                            messages.add(pending)
                            input = ""
                            val previous = persistenceJob
                            persistenceJob = scope.launch {
                                previous?.join()
                                runCatching { withContext(Dispatchers.IO) { conversationStore.append(pending) } }
                                    .onSuccess { persisted ->
                                        messages.clear()
                                        messages.addAll(persisted)
                                        persistenceStatus = "Encrypted on-device history"
                                    }
                                    .onFailure { persistenceStatus = "Message is visible, but could not be saved securely." }
                            }
                        }
                    },
                    enabled = false,
                ) { Text("AI not ready") }
            }
        } else {
            Column(Modifier.weight(1f).fillMaxWidth().padding(vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Available local models: ${availableModels.size}")
                Text(storageStatus)
                Text(primaryModel?.displayName ?: "No approved model is available.")
                Text(modelInstallStatus)
                if (modelDownloadRunning) {
                    LinearProgressIndicator(progress = modelDownloadProgress, modifier = Modifier.fillMaxWidth())
                    Text("Keep Iris open during the initial download. If interrupted, reopen Iris to resume.")
                } else if (installedModel == null && primaryModel != null) {
                    Button(onClick = {
                        val accepted = context.getSharedPreferences("iris_model_setup", 0).getBoolean("qwen3_license_accepted_v1", false)
                        if (accepted) beginModelInstall(primaryModel) else showModelLicenseConsent = true
                    }) { Text(if (modelDownloadStarted) "Retry model download" else "Install local AI model") }
                }
                if (installedModel != null) Text("Installed file: ${installedModel!!.file.name}")
                Text("The model file can be installed now; local inference will be enabled after the runtime passes device tests.")
            }
        }
    }
}
