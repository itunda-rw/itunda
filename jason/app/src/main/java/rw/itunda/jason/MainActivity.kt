package rw.itunda.jason

import android.Manifest
import android.os.Bundle
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlin.concurrent.thread

class MainActivity : ComponentActivity() {
    private val vm: JasonViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Alarms are lost if the app is force-stopped, so book again on every open.
        thread { Manager(applicationContext).run() }
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Color(0xFFC0245A))) {
                Surface(Modifier.fillMaxSize()) {
                    Box(Modifier.safeDrawingPadding()) {
                        when {
                            vm.showManager -> ManagerScreen(vm)
                            vm.active == null -> Setup(vm)
                            else -> Chat(vm)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Setup(vm: JasonViewModel) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(12.dp)) {
        Text("Jason", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Black)
        Text("Download a brain once. After that, chat works with no internet and stays on this phone.")
        Button({ vm.showManager = true }) { Text("My manager") }
        vm.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        MODELS.forEach { m ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
                    Text(m.title, style = MaterialTheme.typography.titleLarge)
                    Text(m.note)
                    when (val s = vm.downloads[m.id] ?: DownloadState.Missing) {
                        DownloadState.Missing -> Button({ vm.download(m) }) { Text("Download") }
                        is DownloadState.Failed -> {
                            Text(s.reason, color = MaterialTheme.colorScheme.error)
                            Button({ vm.download(m) }) { Text("Try again") }
                        }
                        is DownloadState.Running -> {
                            LinearProgressIndicator({ (s.done.toFloat() / s.total).coerceIn(0f, 1f) }, Modifier.fillMaxWidth())
                            Text("${s.done / 1_000_000} of ${s.total / 1_000_000} MB" + if (s.waiting) " · waiting for network" else "")
                            TextButton({ vm.cancel(m) }) { Text("Cancel") }
                        }
                        DownloadState.Ready -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button({ vm.open(m) }, enabled = vm.loading == null) {
                                Text(if (vm.loading == m) "Waking Jason…" else "Start")
                            }
                            TextButton({ vm.delete(m) }, enabled = vm.loading == null) { Text("Delete") }
                        }
                    }
                }
            }
        }
        Toggle("Download on Wi-Fi only", vm.wifiOnly) { vm.wifiOnly = it }
        Toggle("Use GPU (faster; turn off if the app closes)", vm.gpu) { vm.gpu = it }
    }
}

@Composable
private fun Toggle(label: String, on: Boolean, change: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(on, change)
    }
}

@Composable
private fun Chat(vm: JasonViewModel) {
    BackHandler { vm.leave() }
    val askCalendar = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}
    LaunchedEffect(Unit) {
        askCalendar.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR))
    }
    var draft by remember { mutableStateOf("") }
    val list = rememberLazyListState()
    val last = vm.lines.lastOrNull()?.text
    LaunchedEffect(vm.lines.size, last, vm.pending.size) {
        val count = vm.lines.size + vm.pending.size
        if (count > 0) list.scrollToItem(count - 1, Int.MAX_VALUE / 2)
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Jason", Modifier.weight(1f), fontWeight = FontWeight.Bold)
            TextButton({ vm.brief() }, enabled = !vm.busy) { Text("Brief me") }
            TextButton({ vm.showManager = true }) { Text("Manage") }
            TextButton({ vm.newChat() }, enabled = !vm.busy) { Text("New chat") }
        }
        Avatar(
            face = when {
                vm.busy && last.isNullOrEmpty() -> "'Stand','Thinking',false"
                vm.busy -> "'Stand','Auto',true"
                vm.pending.isNotEmpty() -> "'Wave','Smile',false"
                else -> "'Stand','Auto',false"
            },
            modifier = Modifier.fillMaxWidth().weight(0.7f),
        )
        LazyColumn(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 12.dp), list, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(vm.lines) { line ->
                Box(Modifier.fillMaxWidth(), if (line.mine) Alignment.CenterEnd else Alignment.CenterStart) {
                    Card(colors = CardDefaults.cardColors(if (line.mine) Color(0xFFFFE0EC) else Color(0xFFEAF6FF))) {
                        SelectionContainer { Text(line.text.ifEmpty { "…" }, Modifier.padding(12.dp)) }
                    }
                }
            }
            items(vm.pending) { action ->
                OutlinedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(action.summary, fontWeight = FontWeight.Bold)
                        Row {
                            Button({ vm.confirm(action) }) { Text("Confirm") }
                            TextButton({ vm.dismiss(action) }) { Text("Cancel") }
                        }
                    }
                }
            }
        }
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(draft, { draft = it }, Modifier.weight(1f), placeholder = { Text("Give Jason a mission") }, maxLines = 4)
            Spacer(Modifier.width(8.dp))
            if (vm.busy) Button({ vm.stop() }) { Text("Stop") }
            else Button({ vm.send(draft); draft = "" }, enabled = draft.isNotBlank()) { Text("Run") }
        }
    }
}

/** The animated Jason from the web prototype, drawn from a local asset. */
@Composable
private fun Avatar(face: String, modifier: Modifier) {
    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.blockNetworkLoads = true
                loadUrl("file:///android_asset/avatar.html")
            }
        },
        update = { it.evaluateJavascript("window.jason && jason($face)", null) },
        onRelease = { it.destroy() },
    )
}
