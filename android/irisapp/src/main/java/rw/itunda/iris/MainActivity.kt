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
import kotlinx.coroutines.delay
import rw.itunda.core.designsystem.theme.IdsTheme
import rw.itunda.iris.ai.LiteRtLocalInferenceEngine
import rw.itunda.iris.ai.ConversationMessage
import rw.itunda.iris.ai.MessageRole
import rw.itunda.iris.ai.GenerationRequest
import rw.itunda.iris.ai.GenerationEvent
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
import rw.itunda.iris.tools.CalendarAgendaReader
import java.util.UUID
import java.time.Instant
import java.util.Calendar

private const val IRIS_SYSTEM_PROMPT = """
You are Iris, a capable and thoughtful personal assistant who feels present in the conversation.
Be calm, confident, warm, observant, and proactive. Speak naturally, not like a help-desk script.
Understand the user's intent rather than repeating their words. Give a direct answer first.
Use short, plain language that a child or an older adult can easily understand. Avoid jargon.
When a request is unclear, ask only the single most useful question. Do not overwhelm the user with menus.
Help the user move from intention to action. Break complicated tasks into clear next steps.
Be honest about your abilities: never claim to have read, changed, sent, called, booked, or completed anything unless the app confirms that action.
If Android permission or user confirmation is required, explain simply why it is needed and wait for the system or user result.
Never invent calendar events, messages, contacts, locations, reminders, or other personal data.
Respect privacy. Use only information explicitly provided in this conversation or returned by an enabled on-device capability.
Keep your personality consistent: intelligent, composed, attentive, reassuring, and quietly resourceful.
""".trimIndent()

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
    val inference = remember { LiteRtLocalInferenceEngine() }
    val catalog = remember { IrisModelCatalog() }
    val storage = remember { ModelStorage(context) }
    val modelDownloader = remember { ModelDownloader(storage) }
    val conversationStore = remember { LocalConversationStore(context) }
    var input by remember { mutableStateOf("") }
    var persistenceJob by remember { mutableStateOf<Job?>(null) }
    var generationJob by remember { mutableStateOf<Job?>(null) }
    var isGenerating by remember { mutableStateOf(false) }
    var isThinking by remember { mutableStateOf(false) }
    var isResponding by remember { mutableStateOf(false) }
    var streamingText by remember { mutableStateOf("") }
    var generationError by remember { mutableStateOf<String?>(null) }
    var runtimeReady by remember { mutableStateOf(false) }
    var runtimeStatus by remember { mutableStateOf("Checking local runtime…") }
    var storageStatus by remember { mutableStateOf("Checking app storage…") }
    var modelInstallStatus by remember { mutableStateOf("Preparing Iris…") }
    var modelDownloadProgress by remember { mutableFloatStateOf(0f) }
    var modelDownloadRunning by remember { mutableStateOf(false) }
    var modelDownloadStarted by remember { mutableStateOf(false) }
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
    var pendingCalendarPrompt by remember { mutableStateOf<String?>(null) }
    val calendarReader = remember { CalendarAgendaReader(context) }
    val messages = remember { mutableStateListOf<StoredConversationMessage>() }
    fun isCalendarRequest(text: String): Boolean {
        val normalized = text.lowercase()
        val asksForSchedule = listOf("schedule", "calendar", "appointments", "events", "일정", "약속", "캘린더").any { normalized.contains(it) }
        val asksForToday = listOf("today", "this day", "오늘", "금일").any { normalized.contains(it) }
        return asksForSchedule && asksForToday
    }

    suspend fun appendCalendarResult(message: String) {
        val assistant = StoredConversationMessage(
            id = UUID.randomUUID().toString(),
            role = "assistant",
            content = message,
            createdAtEpochMillis = System.currentTimeMillis(),
        )
        val updated = withContext(Dispatchers.IO) { conversationStore.append(assistant) }
        messages.clear()
        messages.addAll(updated)
        isGenerating = false
        isThinking = false
        isResponding = true
        delay(1600)
        isResponding = false
    }

    val calendarPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val originalPrompt = pendingCalendarPrompt
        pendingCalendarPrompt = null
        if (originalPrompt != null) {
            scope.launch {
                isGenerating = true
                isThinking = true
                val answer = if (!granted) {
                    "I can't see your calendar yet because calendar access wasn't allowed. You can still ask me other questions."
                } else {
                    runCatching { withContext(Dispatchers.IO) { calendarReader.today().asPlainLanguage() } }
                        .getOrElse { "I couldn't read your calendar. Please check that a calendar is available on this phone and try again." }
                }
                appendCalendarResult(answer)
            }
        }
    }

    val availableModels = remember { catalog.availableModels() }

    val primaryModel = availableModels.firstOrNull()

    fun beginModelInstall(model: ModelDescriptor) {
        if (modelDownloadRunning || modelDownloadStarted) return
        modelDownloadStarted = true
        modelDownloadRunning = true
        modelInstallStatus = "Preparing Iris…"
        scope.launch {
            try {
                val installed = modelDownloader.downloadAndInstall(model, licenseAccepted = true) { progress ->
                    scope.launch {
                        modelDownloadProgress = progress.fraction
                        modelInstallStatus = "Preparing Iris: ${(progress.fraction * 100).toInt()}%"
                    }
                }
                installedModel = installed
                modelDownloadProgress = 1f
                modelInstallStatus = "Iris setup complete."
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                modelInstallStatus = error.message ?: "Iris setup could not finish. Reopen the app to resume."
                modelDownloadStarted = false
            } finally {
                modelDownloadRunning = false
            }
        }
    }

    LaunchedEffect(primaryModel?.id) {
        val model = primaryModel ?: return@LaunchedEffect
        installedModel = withContext(Dispatchers.IO) { storage.findInstalled(model) }
        if (installedModel != null) modelInstallStatus = "Iris setup files verified."
        else beginModelInstall(model)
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

    LaunchedEffect(installedModel?.id) {
        val model = installedModel ?: return@LaunchedEffect
        runtimeReady = false
        runtimeStatus = "Loading local assistant…"
        runCatching { inference.load(model.file.absolutePath) }
            .onSuccess {
                runtimeReady = true
                runtimeStatus = "Ready on this device"
                modelInstallStatus = "Iris is ready."
            }
            .onFailure {
                runtimeReady = false
                runtimeStatus = it.message ?: "Local assistant could not start."
            }
    }

    LaunchedEffect(reminderScheduler) { refreshReminders() }

    val characterState = when {
        isThinking -> IrisCharacterState.THINKING
        isGenerating -> IrisCharacterState.WORKING
        isResponding -> IrisCharacterState.RESPONDING
        else -> IrisCharacterState.IDLE
    }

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
                Button(onClick = { showModels = !showModels }) { Text(if (showModels) "Chat" else "Setup") }
            }
        }
        Card(
            Modifier.fillMaxWidth().padding(top = 16.dp),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Column(Modifier.padding(16.dp)) {
                Text(if (showModels) "Iris setup" else "Your personal assistant",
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
                        ) { Text(if (modelDownloadRunning) "View setup progress" else "View setup status") }
                    } else {
                        Text(
                            "Iris setup files are verified on this device. Local assistant replies will be enabled after runtime verification.",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 6.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        if (!showModels) {
            IrisCharacter(
                state = characterState,
                modifier = Modifier.padding(top = 8.dp, bottom = 8.dp),
            )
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
                    ) { Text(line.content, Modifier.padding(16.dp), style = MaterialTheme.typography.bodyLarge) }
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
            if (generationError != null) {
                Text(generationError!!, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(vertical = 6.dp))
            }
            if (streamingText.isNotEmpty()) {
                Card(Modifier.fillMaxWidth()) { Text(streamingText, Modifier.padding(14.dp)) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = input, onValueChange = { input = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Talk to Iris…", style = MaterialTheme.typography.bodyLarge) }, maxLines = 4)
                Button(
                    onClick = {
                        if (isGenerating) {
                            inference.cancelActiveGeneration()
                            generationJob?.cancel()
                        } else {
                            val prompt = input.trim()
                            if (prompt.isNotEmpty() && historyReady && (runtimeReady || isCalendarRequest(prompt))) {
                                val pending = StoredConversationMessage(
                                    id = UUID.randomUUID().toString(), role = "user", content = prompt,
                                    createdAtEpochMillis = System.currentTimeMillis(),
                                )
                                messages.add(pending)
                                input = ""
                                generationError = null
                                streamingText = ""
                                isGenerating = true
                                isThinking = true
                                if (isCalendarRequest(prompt)) {
                                    generationJob = scope.launch {
                                        try {
                                            persistenceJob?.join()
                                            val saved = withContext(Dispatchers.IO) { conversationStore.append(pending) }
                                            messages.clear()
                                            messages.addAll(saved)
                                            if (calendarReader.hasPermission()) {
                                                appendCalendarResult(withContext(Dispatchers.IO) { calendarReader.today().asPlainLanguage() })
                                            } else {
                                                pendingCalendarPrompt = prompt
                                                isGenerating = false
                                                isThinking = false
                                                calendarPermissionLauncher.launch(Manifest.permission.READ_CALENDAR)
                                            }
                                        } catch (error: Exception) {
                                            generationError = error.message ?: "I couldn't read your calendar."
                                            isGenerating = false
                                            isThinking = false
                                        }
                                    }
                                } else {
                                generationJob = scope.launch {
                                    try {
                                        persistenceJob?.join()
                                        val saved = withContext(Dispatchers.IO) { conversationStore.append(pending) }
                                        messages.clear()
                                        messages.addAll(saved)
                                        persistenceStatus = "Encrypted on-device history"
                                        val requestMessages = buildList {
                                            add(ConversationMessage(MessageRole.SYSTEM, IRIS_SYSTEM_PROMPT))
                                            addAll(messages.mapNotNull { line ->
                                                val role = when (line.role) {
                                                    "user" -> MessageRole.USER
                                                    "assistant" -> MessageRole.ASSISTANT
                                                    "system" -> MessageRole.SYSTEM
                                                    "tool" -> MessageRole.TOOL
                                                    else -> null
                                                }
                                                role?.let { ConversationMessage(it, line.content) }
                                            })
                                        }
                                        isThinking = false
                                        val response = StringBuilder()
                                        inference.generate(GenerationRequest(requestMessages)) { event ->
                                            if (event is GenerationEvent.TextDelta) {
                                                response.append(event.text)
                                                scope.launch { streamingText = response.toString() }
                                            }
                                        }
                                        val answer = response.toString().trim()
                                        if (answer.isNotEmpty()) {
                                            val assistant = StoredConversationMessage(
                                                id = UUID.randomUUID().toString(), role = "assistant", content = answer,
                                                createdAtEpochMillis = System.currentTimeMillis(),
                                            )
                                            val updated = withContext(Dispatchers.IO) { conversationStore.append(assistant) }
                                            messages.clear()
                                            messages.addAll(updated)
                                            streamingText = ""
                                            isResponding = true
                                            scope.launch { delay(1800); isResponding = false }
                                        } else {
                                            generationError = "The local model returned an empty response. Please try again."
                                        }
                                    } catch (cancelled: CancellationException) {
                                        generationError = "Response stopped."
                                        throw cancelled
                                    } catch (error: Exception) {
                                        generationError = error.message ?: "Local response failed."
                                    } finally {
                                        isGenerating = false
                                        isThinking = false
                                        streamingText = ""
                                        runtimeStatus = runCatching { inference.getStatus().state.name }.getOrDefault("Runtime status unavailable")
                                    }
                                }
                                }
                            }
                        }
                    },
                    enabled = isGenerating || (input.isNotBlank() && historyReady && (runtimeReady || isCalendarRequest(input))),
                ) { Text(if (isGenerating) "Stop" else "Send") }
            }
        } else {
            Column(Modifier.weight(1f).fillMaxWidth().padding(vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Iris setup")
                Text(storageStatus)
                Text(modelInstallStatus)
                if (modelDownloadRunning) {
                    LinearProgressIndicator(progress = modelDownloadProgress, modifier = Modifier.fillMaxWidth())
                    Text("Preparing the on-device assistant. Keep Iris open; setup will resume automatically if interrupted.")
                } else if (installedModel == null && primaryModel != null) {
                    Button(onClick = { beginModelInstall(primaryModel) }) { Text("Retry setup") }
                }
                if (installedModel != null) Text("Setup files verified on this device.")
                Text("Your messages are processed on this device. Responses are available when the local model is ready.")
            }
        }
    }
}
