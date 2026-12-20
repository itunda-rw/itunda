package rw.itunda.iris.reflectionprobe

import android.app.Activity
import android.os.Bundle
import android.widget.TextView

class ProbeActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val present = LiteRtReflectionProbe.isRuntimePresent()
        setContentView(TextView(this).apply {
            text = if (present) "LiteRT-LM classes packaged" else "LiteRT-LM classes unavailable"
        })
    }
}
