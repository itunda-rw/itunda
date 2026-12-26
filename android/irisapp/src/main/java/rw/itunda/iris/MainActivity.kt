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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import kotlinx.coroutines.isActive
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

private val IRIS_SYSTEM_PROMPT = """
You are Luna, a capable and thoughtful personal assistant who feels present in the conversation.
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
    var modelInstallStatus by remember { mutableStateOf("Preparing Luna…") }
    var modelDownloadProgress by remember { mutableFloatStateOf(0f) }
    var modelDownloadRunning by remember { mutableStateOf(false) }
    var modelDownloadStarted by remember { mutableStateOf(false) }
    var modelDownloadJob by remember { mutableStateOf<Job?>(null) }
    var modelDownloadReceivedBytes by remember { mutableLongStateOf(0L) }
    var modelDownloadTotalBytes by remember { mutableLongStateOf(0L) }
    var setupStage by remember { mutableStateOf("Checking this device…") }
    var startupElapsedSeconds by remember { mutableIntStateOf(0) }
    var setupError by remember { mutableStateOf<String?>(null) }
    var installedModel by remember { mutableStateOf<InstalledModel?>(null) }
    var modelAwaitingLicense by remember { mutableStateOf<ModelDescriptor?>(null) }
    var showModelLicenseDialog by remember { mutableStateOf(false) }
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
        modelDownloadProgress = 0f
        modelDownloadReceivedBytes = 0L
        modelDownloadTotalBytes = model.sizeBytes
        setupStage = "Connecting to the model server…"
        setupError = null
        modelInstallStatus = "Starting the on-device AI download…"
        modelDownloadJob = scope.launch {
            try {
                val installed = modelDownloader.downloadAndInstall(model, licenseAccepted = true) { progress ->
                    scope.launch {
                        modelDownloadProgress = progress.fraction
                        modelDownloadReceivedBytes = progress.receivedBytes
                        modelDownloadTotalBytes = progress.totalBytes
                        setupStage = "Downloading Luna's AI model"
                        modelInstallStatus = "Downloaded ${(progress.fraction * 100).toInt()}%"
                    }
                }
                installedModel = installed
                modelDownloadProgress = 1f
                modelInstallStatus = "Download verified. Starting Luna's AI…"
                setupStage = "Starting the on-device AI…"
            } catch (cancelled: CancellationException) {
                modelInstallStatus = "Download paused. Its partial file is kept for resuming."
                setupStage = "Download paused"
                modelDownloadStarted = false
                throw cancelled
            } catch (error: Exception) {
                setupError = error.message ?: error.javaClass.simpleName
                modelInstallStatus = "Luna couldn't download the AI model."
                setupStage = "Setup needs attention"
                modelDownloadStarted = false
            } finally {
                modelDownloadRunning = false
                modelDownloadJob = null
            }
        }
    }

    LaunchedEffect(primaryModel?.id) {
        val model = primaryModel ?: return@LaunchedEffect
        setupStage = "Checking whether the AI model is already installed…"
        installedModel = withContext(Dispatchers.IO) { storage.findInstalled(model) }
        if (installedModel != null) {
            modelInstallStatus = "AI model verified on this device."
            setupStage = "Starting the on-device AI…"
        } else {
            modelAwaitingLicense = model
            showModelLicenseDialog = true
            setupStage = "Model license review required"
            modelInstallStatus = "Review the model license before downloading it."
        }
    }


    LaunchedEffect(inference, storage, conversationStore) {
        setupStage = "Checking the local AI runtime…"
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
            setupStage = "Conversation history unavailable"
            setupError = it.message ?: "Luna couldn't open the saved conversation history."
        }
    }

    suspend fun initializeInstalledModel(model: InstalledModel) {
        runtimeReady = false
        startupElapsedSeconds = 0
        setupStage = "Loading the AI model into memory…"
        runtimeStatus = "Luna is starting the local AI engine. This step can take several minutes on some phones."
        modelInstallStatus = "Model downloaded and verified. Initializing the AI engine…"
        setupError = null
        // LiteRT initializes through a blocking native call. A coroutine timeout cannot
        // safely stop that native call, so report elapsed time and real runtime status.
        val monitor = scope.launch {
            while (isActive) {
                delay(1_000)
                startupElapsedSeconds += 1
                val status = withContext(Dispatchers.IO) { runCatching { inference.getStatus() }.getOrNull() }
                runtimeStatus = status?.detail ?: when (status?.state?.name) {
                    "LOADING" -> "The model is being loaded into phone memory."
                    "READY" -> "The local AI engine reports ready."
                    else -> "Waiting for the local AI engine to finish initializing."
                }
                if (startupElapsedSeconds >= 180 && !runtimeReady) {
                    setupStage = "AI startup is taking longer than expected"
                    modelInstallStatus = "Still initializing after ${startupElapsedSeconds / 60} min ${startupElapsedSeconds % 60} sec. Luna has not marked itself ready."
                }
            }
        }
        try {
            withContext(Dispatchers.IO) { inference.load(model.file.absolutePath) }
            runtimeReady = true
            runtimeStatus = "Ready on this device"
            modelInstallStatus = "Luna is ready."
            setupStage = "Ready"
            setupError = null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            runtimeReady = false
            setupStage = "AI startup failed"
            setupError = error.message ?: error.javaClass.simpleName
            runtimeStatus = "Luna couldn't start the on-device AI."
            modelInstallStatus = "The model is installed, but the AI engine did not start."
        } finally {
            monitor.cancel()
        }
    }

    LaunchedEffect(installedModel?.id) {
        val model = installedModel ?: return@LaunchedEffect
        initializeInstalledModel(model)
    }

    LaunchedEffect(reminderScheduler) { refreshReminders() }

    val characterState = when {
        isThinking -> IrisCharacterState.THINKING
        isGenerating -> IrisCharacterState.WORKING
        isResponding -> IrisCharacterState.RESPONDING
        !runtimeReady || !historyReady -> IrisCharacterState.PREPARING
        else -> IrisCharacterState.IDLE
    }

    if (showMemoryManager) SemanticMemoryManager(onDismiss = { showMemoryManager = false })

    if (showModelLicenseDialog && modelAwaitingLicense != null) {
        val modelForConsent = modelAwaitingLicense!!
        AlertDialog(
            onDismissRequest = {
                showModelLicenseDialog = false
                modelInstallStatus = "Download not started. Model license approval is required."
            },
            title = { Text("Review Luna's AI model license") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Luna needs to download ${modelForConsent.displayName} (${modelForConsent.sizeBytes / (1024L * 1024L)} MB) to this phone.")
                    Text("License: ${modelForConsent.licenseName}")
                    Text(modelForConsent.licenseUrl, style = MaterialTheme.typography.bodySmall)
                    Text("The model runs on this device after installation. Downloading it requires an internet connection.")
                    Text("Please review the license before continuing. Nothing will download unless you choose Continue.")
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showModelLicenseDialog = false
                    modelAwaitingLicense = null
                    beginModelInstall(modelForConsent)
                }) { Text("Continue") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showModelLicenseDialog = false
                    modelInstallStatus = "Download not started. Model license approval is required."
                }) { Text("Not now") }
            },
        )
    }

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
                        label = { Text("What should Luna remind you about?") },
                        singleLine = true,
                    )
                    val formatted = java.text.DateFormat.getDateTimeInstance(
                        java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT
                    ).format(java.util.Date(reminderDateTime))
                    Text("Scheduled for: $formatted")
                    Text("Luna uses a local notification on this device. Android may ask permission before scheduling; no reminder is created unless you confirm here.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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

    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF080D20), Color(0xFF111B3A), Color(0xFF211A43))))) {
        Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("LUNA", style = MaterialTheme.typography.headlineMedium, color = Color.White)
                    Text("YOUR AI COMPANION", style = MaterialTheme.typography.labelSmall, color = Color(0xFFB9C5F4))
                }
                Surface(color = Color(0xFF172746), shape = RoundedCornerShape(50)) {
                    Text(if (runtimeReady && historyReady) "● READY" else if (setupError != null) "● NEEDS HELP" else if (modelDownloadRunning) "● DOWNLOADING" else "● STARTING", Modifier.padding(horizontal = 12.dp, vertical = 8.dp), color = if (runtimeReady && historyReady) Color(0xFF7CE6C1) else if (setupError != null) Color(0xFFFFA69A) else Color(0xFFFFD18A), style = MaterialTheme.typography.labelMedium)
                }
                TextButton(onClick = { showModels = !showModels }) { Text(if (showModels) "Chat" else "Setup", color = Color.White) }
            }
            if (showModels) {
                Column(Modifier.weight(1f).fillMaxWidth().padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Luna setup", style = MaterialTheme.typography.headlineSmall, color = Color.White)
                    Text(storageStatus, color = Color(0xFFD5DDF8))
                    Text(modelInstallStatus, color = Color(0xFFD5DDF8))
                    Text("Current step: $setupStage", color = Color(0xFFD5DDF8))
                    Text(runtimeStatus, color = Color(0xFFAEBCE6))
                    if (installedModel != null && !runtimeReady) {
                        Text("Time spent initializing: ${startupElapsedSeconds / 60} min ${startupElapsedSeconds % 60} sec", color = Color(0xFFB9C5F4))
                    }
                    if (setupError != null) Text("What went wrong: $setupError", color = Color(0xFFFFB4AB))
                    if (modelDownloadRunning) {
                        LinearProgressIndicator(progress = modelDownloadProgress, modifier = Modifier.fillMaxWidth(), color = Color(0xFF9B91FF))
                        Text("${(modelDownloadProgress * 100).toInt()}% · ${modelDownloadReceivedBytes / (1024L * 1024L)} MB of ${modelDownloadTotalBytes / (1024L * 1024L)} MB", color = Color(0xFFD5DDF8))
                        TextButton(onClick = { modelDownloadJob?.cancel() }) { Text("Pause download") }
                    } else if (setupError != null || (installedModel == null && primaryModel != null)) {
                        Button(onClick = {
                            setupError = null
                            if (installedModel != null) {
                                scope.launch { initializeInstalledModel(installedModel!!) }
                            } else {
                                modelDownloadStarted = false
                                modelAwaitingLicense = primaryModel
                                showModelLicenseDialog = true
                            }
                        }) { Text(if (installedModel != null) "Retry AI startup" else "Retry setup") }
                    }
                    if (installedModel != null) Text("Setup files verified on this device.", color = Color(0xFF7CE6C1))
                    Text("Your conversations stay on this device. The assistant responds when its local model is ready.", color = Color(0xFFAEBCE6))
                }
            } else {
                IrisCharacter(state = characterState, modifier = Modifier.fillMaxWidth().height(224.dp).padding(top = 2.dp))
                if (!runtimeReady || !historyReady) {
                    Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFF172746)), shape = RoundedCornerShape(18.dp)) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            Text(setupStage, color = Color.White, style = MaterialTheme.typography.titleSmall)
                            Text(when {
                                setupError != null -> "Luna isn't ready yet. Here's what stopped: $setupError"
                                !historyReady -> "I'm opening your saved conversation history before enabling chat."
                                modelDownloadRunning -> "I'm downloading the AI model to this phone. You can see the actual progress below."
                                installedModel != null && startupElapsedSeconds >= 180 -> "The model is installed, but the AI engine has not finished after 3 minutes. Chat stays disabled until it is ready. To retry safely, close Luna completely from Recent Apps and reopen it; Luna will load the installed model again automatically."
                                installedModel != null -> "The model is installed. Luna is starting the AI engine. I will keep showing elapsed time and runtime status instead of leaving you with a vague loading message."
                                primaryModel == null -> "No AI model is configured in this app build, so I can't answer messages yet."
                                !historyReady -> "I'm opening your saved conversation history before enabling chat."
                                else -> "I'm checking the app and preparing the on-device AI. If a step fails, I'll explain it here."
                            }, color = Color(0xFFD5DDF8), style = MaterialTheme.typography.bodySmall)
                            if (modelDownloadRunning) {
                                LinearProgressIndicator(progress = modelDownloadProgress, modifier = Modifier.fillMaxWidth(), color = Color(0xFF9B91FF))
                                Text("${(modelDownloadProgress * 100).toInt()}% · ${modelDownloadReceivedBytes / (1024L * 1024L)} MB of ${modelDownloadTotalBytes / (1024L * 1024L)} MB", color = Color(0xFFB9C5F4), style = MaterialTheme.typography.labelSmall)
                                TextButton(onClick = { modelDownloadJob?.cancel() }) { Text("Pause download", color = Color(0xFFE2DFFF)) }
                            }
                            if (!historyReady && !modelDownloadRunning) {
                                Button(onClick = {
                                    setupError = null
                                    setupStage = "Opening saved conversation history…"
                                    scope.launch {
                                        runCatching { withContext(Dispatchers.IO) { conversationStore.load() } }
                                            .onSuccess { restored -> messages.clear(); messages.addAll(restored); historyReady = true; setupError = null; setupStage = "Ready"; persistenceStatus = "Encrypted on-device history" }
                                            .onFailure { setupStage = "Conversation history unavailable"; setupError = it.message ?: "Could not open saved history." }
                                    }
                                }) { Text("Retry opening history") }
                            } else if (setupError != null || (!modelDownloadRunning && !runtimeReady && primaryModel != null && installedModel == null)) {
                                Button(onClick = {
                                    setupError = null
                                    modelDownloadStarted = false
                                    if (installedModel != null) {
                                        setupStage = "Retrying AI startup…"
                                        scope.launch {
                                            initializeInstalledModel(installedModel!!)
                                        }
                                    } else if (primaryModel != null) {
                                        modelAwaitingLicense = primaryModel
                                        showModelLicenseDialog = true
                                    }
                                }) { Text(if (installedModel != null) "Retry AI startup" else "Retry download") }
                            }
                            TextButton(onClick = { showModels = true }) { Text("Open setup details", color = Color(0xFFE2DFFF)) }
                        }
                    }
                }
                if (messages.isEmpty()) {
                    Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("I'm here with you.", style = MaterialTheme.typography.headlineSmall, color = Color.White)
                        Text("Tell me what you want to get done.", style = MaterialTheme.typography.bodyLarge, color = Color(0xFFB9C5F4), modifier = Modifier.padding(top = 4.dp, bottom = 14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { input = "Show my schedule today" }) { Text("🗓 My day", color = Color(0xFFE2DFFF)) }
                            TextButton(onClick = { editingReminderId = null; reminderTitle = ""; reminderDateTime = System.currentTimeMillis() + 5 * 60 * 1000L; showReminderEditor = true }) { Text("⏰ Reminder", color = Color(0xFFE2DFFF)) }
                        }
                    }
                } else {
                    LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        items(messages, key = { it.id }) { line ->
                            val fromUser = line.role == "user"
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = if (fromUser) Arrangement.End else Arrangement.Start) {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(0.88f),
                                    color = if (fromUser) Color(0xFF514A91) else Color(0xFF172746),
                                    shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomEnd = if (fromUser) 5.dp else 18.dp, bottomStart = if (fromUser) 18.dp else 5.dp),
                                ) {
                                    Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                                        Text(if (fromUser) "YOU" else "LUNA", style = MaterialTheme.typography.labelSmall, color = if (fromUser) Color(0xFFE1DDFF) else Color(0xFF8FE5D0))
                                        Text(line.content, color = Color.White, style = MaterialTheme.typography.bodyLarge)
                                    }
                                }
                            }
                        }
                    }
                }
                if (generationError != null) Text(generationError!!, color = Color(0xFFFFB4AB), style = MaterialTheme.typography.bodySmall)
                if (streamingText.isNotEmpty()) Surface(color = Color(0xFF172746), shape = RoundedCornerShape(16.dp)) { Text(streamingText, Modifier.fillMaxWidth().padding(14.dp), color = Color.White) }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = input, onValueChange = { input = it }, modifier = Modifier.weight(1f),
                        placeholder = { Text("Give Luna a mission…", color = Color(0xFF9CAAD1)) }, maxLines = 3, shape = RoundedCornerShape(28.dp),
                        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White, focusedBorderColor = Color(0xFF9B91FF), unfocusedBorderColor = Color(0xFF53618B), cursorColor = Color(0xFFB9AEFF)),
                    )
                    Button(
                        onClick = {
                            if (isGenerating) { inference.cancelActiveGeneration(); generationJob?.cancel() }
                            else {
                                val prompt = input.trim()
                                if (prompt.isNotEmpty() && historyReady && (runtimeReady || isCalendarRequest(prompt))) {
                                    val pending = StoredConversationMessage(id = UUID.randomUUID().toString(), role = "user", content = prompt, createdAtEpochMillis = System.currentTimeMillis())
                                    messages.add(pending); input = ""; generationError = null; streamingText = ""; isGenerating = true; isThinking = true
                                    if (isCalendarRequest(prompt)) {
                                        generationJob = scope.launch {
                                            try {
                                                persistenceJob?.join()
                                                val saved = withContext(Dispatchers.IO) { conversationStore.append(pending) }; messages.clear(); messages.addAll(saved)
                                                if (calendarReader.hasPermission()) appendCalendarResult(withContext(Dispatchers.IO) { calendarReader.today().asPlainLanguage() })
                                                else { pendingCalendarPrompt = prompt; isGenerating = false; isThinking = false; calendarPermissionLauncher.launch(Manifest.permission.READ_CALENDAR) }
                                            } catch (error: Exception) { generationError = error.message ?: "I couldn't read your calendar."; isGenerating = false; isThinking = false }
                                        }
                                    } else {
                                        generationJob = scope.launch {
                                            try {
                                                persistenceJob?.join()
                                                val saved = withContext(Dispatchers.IO) { conversationStore.append(pending) }; messages.clear(); messages.addAll(saved); persistenceStatus = "Encrypted on-device history"
                                                val requestMessages = buildList {
                                                    add(ConversationMessage(MessageRole.SYSTEM, IRIS_SYSTEM_PROMPT))
                                                    addAll(messages.mapNotNull { line ->
                                                        val role = when (line.role) { "user" -> MessageRole.USER; "assistant" -> MessageRole.ASSISTANT; "system" -> MessageRole.SYSTEM; "tool" -> MessageRole.TOOL; else -> null }
                                                        role?.let { ConversationMessage(it, line.content) }
                                                    })
                                                }
                                                isThinking = false
                                                val response = StringBuilder()
                                                inference.generate(GenerationRequest(requestMessages)) { event -> if (event is GenerationEvent.TextDelta) { response.append(event.text); scope.launch { streamingText = response.toString() } } }
                                                val answer = response.toString().trim()
                                                if (answer.isNotEmpty()) {
                                                    val assistant = StoredConversationMessage(id = UUID.randomUUID().toString(), role = "assistant", content = answer, createdAtEpochMillis = System.currentTimeMillis())
                                                    val updated = withContext(Dispatchers.IO) { conversationStore.append(assistant) }; messages.clear(); messages.addAll(updated); streamingText = ""; isResponding = true; scope.launch { delay(1800); isResponding = false }
                                                } else generationError = "The local model returned an empty response. Please try again."
                                            } catch (cancelled: CancellationException) { generationError = "Response stopped."; throw cancelled }
                                            catch (error: Exception) { generationError = error.message ?: "Local response failed." }
                                            finally { isGenerating = false; isThinking = false; streamingText = ""; runtimeStatus = runCatching { inference.getStatus().state.name }.getOrDefault("Runtime status unavailable") }
                                        }
                                    }
                                }
                            }
                        },
                        enabled = isGenerating || (input.isNotBlank() && historyReady && (runtimeReady || isCalendarRequest(input))),
                        shape = RoundedCornerShape(28.dp),
                    ) { Text(if (isGenerating) "Stop" else "➤") }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { showMemoryManager = true }) { Text("✧ Memory", color = Color(0xFFCDD5F4)) }
                    TextButton(onClick = { refreshReminders(); showReminderManager = true }) { Text("◷ Reminders", color = Color(0xFFCDD5F4)) }
                    TextButton(onClick = { if (messages.isNotEmpty()) showClearConfirmation = true }) { Text("⌫ Clear", color = Color(0xFFCDD5F4)) }
                }
                Text(persistenceStatus, Modifier.fillMaxWidth(), color = Color(0xFF8392BC), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
