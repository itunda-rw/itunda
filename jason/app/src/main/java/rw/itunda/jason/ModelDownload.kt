package rw.itunda.jason

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Fetches the model once, showing how far it has got. */
class ModelDownload(
    private val scope: CoroutineScope,
    private val store: ModelStore,
    private val model: Model,
    private val status: (String, Int) -> Unit,
    private val failed: (String) -> Unit,
    private val done: () -> Unit,
) {
    private var job: Job? = null
    val running: Boolean get() = job?.isActive == true

    fun start() {
        if (running) return
        job = scope.launch {
            store.start(model)?.let {
                status("", -1)
                return@launch failed(it)
            }
            while (true) {
                when (val state = withContext(Dispatchers.IO) { store.state(model) }) {
                    is DownloadState.Running -> status(
                        if (state.waiting) "Waiting for the internet." else "Downloading…",
                        (state.done * 100 / state.total).toInt().coerceIn(0, 100),
                    )
                    is DownloadState.Failed -> {
                        store.cancel(model)
                        status("", -1)
                        return@launch failed("The download stopped. ${state.reason}")
                    }
                    DownloadState.Missing -> return@launch status("", -1)
                    DownloadState.Ready -> break
                }
                delay(1000)
            }
            status("", -1)
            done()
        }
    }
}
