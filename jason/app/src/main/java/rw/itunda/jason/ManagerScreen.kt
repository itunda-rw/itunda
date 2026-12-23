package rw.itunda.jason

import android.Manifest
import android.app.TimePickerDialog
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun ManagerScreen(vm: JasonViewModel) {
    BackHandler { vm.showManager = false }
    val context = LocalContext.current
    val manager = remember { Manager(context.applicationContext) }
    val memory = remember { Memory(context.applicationContext) }
    // Bumped after every change so the screen reads the stored values again.
    var version by remember { mutableIntStateOf(0) }
    val enabled = remember(version) { manager.enabled }
    val prefs = remember(version) { manager.prefs }
    val canNotify = remember(version) { manager.canNotify() }
    var briefing by remember { mutableStateOf("") }
    LaunchedEffect(version) { briefing = withContext(Dispatchers.IO) { manager.briefing() } }

    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        manager.enabled = true
        version++
    }
    fun turnOn() {
        val wanted = mutableListOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
        if (Build.VERSION.SDK_INT >= 33) wanted += Manifest.permission.POST_NOTIFICATIONS
        ask.launch(wanted.toTypedArray())
    }
    fun save(next: Prefs) {
        manager.prefs = next
        version++
    }
    fun pick(current: LocalTime, chosen: (LocalTime) -> Unit) =
        TimePickerDialog(context, { _, h, m -> chosen(LocalTime.of(h, m)) }, current.hour, current.minute, true).show()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("My manager", Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
            TextButton({ vm.showManager = false }) { Text("Done") }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Let Jason manage my day", Modifier.weight(1f))
            Switch(enabled, { on ->
                if (on) turnOn() else {
                    manager.enabled = false
                    version++
                }
            })
        }
        if (enabled && !canNotify) {
            Text("Notifications are off, so Jason can't reach you. Turn them on for Jason in Android Settings.", color = MaterialTheme.colorScheme.error)
        }
        OutlinedButton({ pick(prefs.morning) { save(prefs.copy(morning = it)) } }) { Text("Morning briefing at ${prefs.morning}") }
        OutlinedButton({ pick(prefs.evening) { save(prefs.copy(evening = it)) } }) { Text("Evening wrap-up at ${prefs.evening}") }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Remind me ${prefs.leadMinutes} min before events (getting ready + travel)", Modifier.weight(1f))
            TextButton({ save(prefs.copy(leadMinutes = (prefs.leadMinutes - 15).coerceAtLeast(15))) }) { Text("−15") }
            TextButton({ save(prefs.copy(leadMinutes = (prefs.leadMinutes + 15).coerceAtMost(180))) }) { Text("+15") }
        }
        Text("Today", style = MaterialTheme.typography.titleLarge)
        Text(briefing)
        Text("To-dos", style = MaterialTheme.typography.titleLarge)
        Entry("Add a to-do") { memory.addTask(it); version++ }
        remember(version) { memory.tasks }.forEach { task ->
            Item(task, "Done") { memory.removeTask(task); version++ }
        }
        Text("What Jason knows about you", style = MaterialTheme.typography.titleLarge)
        Entry("e.g. I don't take meetings before 10") { memory.remember(it); version++ }
        remember(version) { memory.facts }.forEach { fact ->
            Item(fact, "Forget") { memory.forget(fact); version++ }
        }
        Text(
            "Some phones delay reminders to save battery. In Android Settings, set Jason's battery use to Unrestricted.",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun Entry(hint: String, add: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(text, { text = it }, Modifier.weight(1f), placeholder = { Text(hint) })
        TextButton({ add(text); text = "" }, enabled = text.isNotBlank()) { Text("Add") }
    }
}

@Composable
private fun Item(text: String, action: String, act: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f))
        TextButton(act) { Text(action) }
    }
}
