package rw.itunda.iris

import android.content.Context
import android.graphics.Color as AndroidColor
import android.util.Base64
import android.view.View
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.io.ByteArrayInputStream
import java.util.zip.GZIPInputStream

internal enum class IrisCharacterState(
    val message: String,
    val visualCue: String,
) {
    PREPARING("I'm getting ready for you.", "…"),
    IDLE("I'm here. Tell me what you need.", "?"),
    LISTENING("I'm listening.", "…"),
    THINKING("Let me think about that.", "⋯"),
    WORKING("I'm working on it.", "↗"),
    RESPONDING("Here's what I found.", "✦")
}

/**
 * Reuses the user's original Jason character renderer and animation code.
 * The rest of Iris remains a native Android Compose application. The isolated
 * WebView has no network, file, content, or DOM-storage access.
 */
@Composable
internal fun IrisCharacter(
    state: IrisCharacterState,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val latestState = rememberUpdatedState(state)
    val html = remember(context) { originalCharacterDocument(context) }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        AndroidView(
            modifier = Modifier.fillMaxWidth().height(190.dp),
            factory = { viewContext ->
                WebView(viewContext).apply {
                    setBackgroundColor(AndroidColor.TRANSPARENT)
                    overScrollMode = View.OVER_SCROLL_NEVER
                    isVerticalScrollBarEnabled = false
                    isHorizontalScrollBarEnabled = false
                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = false
                        allowFileAccess = false
                        allowContentAccess = false
                        javaScriptCanOpenWindowsAutomatically = false
                        setSupportZoom(false)
                        cacheMode = WebSettings.LOAD_NO_CACHE
                        blockNetworkLoads = true
                    }
                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView, url: String) {
                            view.evaluateJavascript(stateScript(latestState.value), null)
                        }
                    }
                    loadDataWithBaseURL(
                        "https://iris.local/",
                        html,
                        "text/html",
                        "UTF-8",
                        null,
                    )
                }
            },
            update = { webView ->
                webView.evaluateJavascript(stateScript(state), null)
            },
        )
        Text("LUNA", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
        Text(state.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun stateScript(state: IrisCharacterState): String {
    val (pose, expression, speaking) = when (state) {
        IrisCharacterState.PREPARING -> Triple("Stand", "Thinking", false)
        IrisCharacterState.IDLE -> Triple("Stand", "Smile", false)
        IrisCharacterState.LISTENING -> Triple("Wave", "Calm", false)
        IrisCharacterState.THINKING -> Triple("Stand", "Thinking", false)
        IrisCharacterState.WORKING -> Triple("Walk", "Thinking", false)
        IrisCharacterState.RESPONDING -> Triple("Wave", "Smile", true)
    }
    val busy = state == IrisCharacterState.THINKING || state == IrisCharacterState.WORKING
    return "window.irisSetState && window.irisSetState('$pose','$expression',$speaking,$busy)"
}

private fun originalCharacterDocument(context: Context): String {
    val encoded = context.assets.open("jason-character-script.gz.b64")
        .bufferedReader(Charsets.US_ASCII).use { it.readText() }
    val compressed = Base64.decode(encoded, Base64.DEFAULT)
    val renderer = GZIPInputStream(ByteArrayInputStream(compressed))
        .bufferedReader(Charsets.UTF_8).use { it.readText() }

    return """
        <!doctype html>
        <html>
        <head>
          <meta charset="utf-8">
          <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no">
          <style>
            html,body,#app,#stage { width:100%;height:100%;margin:0;padding:0;overflow:hidden;background:transparent; }
            body { font-family:system-ui,sans-serif; }
            #app { position:relative; }
            #stage { position:relative; isolation:isolate; }
            #stage:before { content:"";position:absolute;inset:5% 18% 2%;z-index:-1;border-radius:50%;
              background:radial-gradient(ellipse,#ffffff 0%,#9ee6ff55 42%,transparent 72%);filter:blur(12px); }
            #c { display:block;width:100%;height:100%;touch-action:pan-y; }
            #b,#f { display:none!important; }
          </style>
        </head>
        <body>
          <div id="app"><div id="stage"><canvas id="c" aria-label="Luna animated character"></canvas></div><div id="b"></div><div id="f"></div></div>
          <script>$renderer</script>
          <script>
            window.irisSetState = function(pose, expression, speaking, busy) {
              mode = pose;
              expr = expression;
              talk = !!speaking;
              document.getElementById('app').dataset.busy = busy ? '1' : '0';
              mark();
            };
          </script>
        </body>
        </html>
    """.trimIndent()
}
