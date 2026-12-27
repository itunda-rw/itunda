package rw.itunda.jason

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Outline
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import java.util.concurrent.Executors

/**
 * Your own picture in the corner of a video call. While it is up, frames are checked on the phone
 * for a smile or something held up. None of them are saved or sent.
 */
class CallCamera(
    private val activity: ComponentActivity,
    private val root: FrameLayout,
    private val noticed: (Notice) -> Unit = {},
    /** True while he has asked a yes or no question. */
    private val asked: () -> Boolean = { false },
    /** True while he is thinking or talking, when the processor is needed for that. */
    private val occupied: () -> Boolean = { false },
) {
    private val watcher = Executors.newSingleThreadExecutor()
    private val faces by lazy {
        FaceDetection.getClient(
            FaceDetectorOptions.Builder()
                .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
                .build(),
        )
    }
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
                // A phone that cannot do all three at once still gets the call, without the watching.
                runCatching { provider.bindToLifecycle(activity, camera, preview, still, watching(front)) }
                    .onFailure { provider.bindToLifecycle(activity, camera, preview, still) }
                capture = still
            }
        }, ContextCompat.getMainExecutor(activity))
    }

    /** Looks at a few frames a second. A new one is skipped while the last is being checked. */
    private fun watching(selfie: Boolean): ImageAnalysis {
        val scanner = Scanner()
        val gestures = Gestures()
        var next = 0L
        val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
        analysis.setAnalyzer(watcher) { frame ->
            val now = SystemClock.elapsedRealtime()
            // A nod is quick, so he looks more often while waiting for one.
            val waiting = selfie && asked()
            if (!waiting) gestures.clear()
            if (now >= next && (waiting || !occupied())) {
                next = now + if (waiting) 150 else 1_000
                runCatching {
                    val turn = Matrix().apply { postRotate(frame.imageInfo.rotationDegrees.toFloat()) }
                    val whole = frame.toBitmap()
                    val scale = 320f / maxOf(whole.width, whole.height)
                    turn.postScale(scale, scale)
                    val small = Bitmap.createBitmap(whole, 0, 0, whole.width, whole.height, turn, true)
                    val all = if (selfie) Tasks.await(faces.process(InputImage.fromBitmap(small, 0))) else emptyList()
                    val face = all.maxByOrNull { it.boundingBox.width() }
                    val answer = if (waiting && face != null) gestures.see(face.headEulerAngleX, face.headEulerAngleY, now) else null
                    val notice = scanner.see(sight(small, selfie, face, all.size), now)
                    val seen = answer?.let { if (it) Notice.NOD else Notice.SHAKE } ?: notice?.takeUnless { waiting }
                    seen?.let { activity.runOnUiThread { noticed(it) } }
                }
            }
            frame.close()
        }
        return analysis
    }

    private fun sight(picture: Bitmap, selfie: Boolean, face: Face?, people: Int): Sight {
        val tiny = Bitmap.createScaledBitmap(picture, 16, 16, true)
        val grey = IntArray(256) {
            val pixel = tiny.getPixel(it % 16, it / 16)
            (Color.red(pixel) * 3 + Color.green(pixel) * 6 + Color.blue(pixel)) / 10
        }
        return Sight(
            face = if (selfie) face != null else null,
            smile = face?.smilingProbability ?: 0f,
            eyesOpen = maxOf(face?.leftEyeOpenProbability ?: 1f, face?.rightEyeOpenProbability ?: 1f),
            thumb = grey,
            people = people,
        )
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

internal fun upright(image: ImageProxy): Bitmap {
    val raw = image.toBitmap()
    val scale = minOf(1f, 1600f / maxOf(raw.width, raw.height))
    val turn = Matrix().apply {
        postScale(scale, scale)
        postRotate(image.imageInfo.rotationDegrees.toFloat())
    }
    return Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, turn, true)
}
