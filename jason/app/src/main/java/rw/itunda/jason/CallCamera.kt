package rw.itunda.jason

import android.graphics.Bitmap
import android.graphics.Outline
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat

/**
 * Your own picture in the corner of a video call. Nothing is recorded or sent: a frame is only
 * read, on the phone, when you ask Jason to look.
 */
class CallCamera(private val activity: ComponentActivity, private val root: FrameLayout) {
    private var view: PreviewView? = null
    private var capture: ImageCapture? = null
    private var front = true
    val active: Boolean get() = view != null

    fun start() {
        if (view != null) return
        val density = activity.resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        val preview = PreviewView(activity).apply {
            // A texture, so that the rounded corners can cut it.
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) =
                    outline.setRoundRect(0, 0, view.width, view.height, 18 * density)
            }
            clipToOutline = true
        }
        root.addView(
            preview,
            FrameLayout.LayoutParams(dp(108), dp(152), Gravity.TOP or Gravity.END).apply { setMargins(0, dp(20), dp(16), 0) },
        )
        view = preview
        bind()
    }

    private fun bind() {
        val future = ProcessCameraProvider.getInstance(activity)
        future.addListener({
            val shown = view ?: return@addListener
            runCatching {
                val provider = future.get()
                val preview = Preview.Builder().build().apply { surfaceProvider = shown.surfaceProvider }
                val still = ImageCapture.Builder().build()
                provider.unbindAll()
                val camera = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                provider.bindToLifecycle(activity, camera, preview, still)
                capture = still
            }
        }, ContextCompat.getMainExecutor(activity))
    }

    fun flip() {
        front = !front
        if (view != null) bind()
    }

    /** What the camera sees right now. The picture in the corner keeps running. */
    fun snap(done: (Bitmap?) -> Unit) {
        val still = capture ?: return done(null)
        still.takePicture(
            ContextCompat.getMainExecutor(activity),
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    val photo = runCatching { upright(image) }.getOrNull()
                    image.close()
                    done(photo)
                }

                override fun onError(exception: ImageCaptureException) = done(null)
            },
        )
    }

    fun stop() {
        val shown = view ?: return
        view = null
        capture = null
        front = true
        root.removeView(shown)
        val future = ProcessCameraProvider.getInstance(activity)
        future.addListener({ runCatching { future.get().unbindAll() } }, ContextCompat.getMainExecutor(activity))
    }
}
