package nl.summercam.camera

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.graphics.Typeface
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.media.MediaActionSound
import android.media.MediaRecorder
import android.opengl.EGLSurface
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Size
import android.view.Surface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import nl.summercam.media.MediaRepo

private const val VIDEO_W = 640   // VGA, zoals in 2005
private const val VIDEO_H = 480

/**
 * Camera2 -> SurfaceTexture -> OpenGL ES -> scherm, foto en video.
 * Alles wat je op het scherm ziet, komt ook zo in de foto of video.
 * Publieke functies worden vanaf de UI-thread aangeroepen; callbacks komen daar ook terug.
 */
class CameraEngine(private val context: Context) {
    @Volatile var mode = 0
    var onMessage: (String) -> Unit = {}
    var onRecording: (Boolean) -> Unit = {}

    private val main = Handler(Looper.getMainLooper())
    private val glThread = HandlerThread("gl").apply { start() }
    private val gl = Handler(glThread.looper)
    private val camThread = HandlerThread("camera").apply { start() }
    private val cam = Handler(camThread.looper)
    private val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private val sound = MediaActionSound()

    // Alleen op de GL-thread
    private var renderer: GlRenderer? = null
    private var preview: EGLSurface? = null
    private var previewW = 0
    private var previewH = 0
    private var texture: SurfaceTexture? = null
    private var cameraSurface: Surface? = null
    private val matrix = FloatArray(16)
    private var photoRequested = false
    private var recorder: MediaRecorder? = null
    private var encoder: EGLSurface? = null
    private var video: MediaRepo.Pending? = null
    private var videoFd: ParcelFileDescriptor? = null
    private var frameSize = Size(1440, 1080)
    private var stampOn = true
    private var rotation = 1

    // Alleen op de camera-thread
    private var device: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var request: CaptureRequest.Builder? = null
    private var generation = 0
    private var zoom = 1f
    private var activeArray: Rect? = null
    private var maxZoom = 1f

    @Volatile private var front = false
    @Volatile private var hasFlash = false
    private var released = false

    fun start(surface: Surface, width: Int, height: Int, useFront: Boolean, displayRotation: Int) {
        if (released) return
        front = useFront
        gl.post {
            try {
                stopGl()
                rotation = displayRotation
                val r = renderer ?: GlRenderer(
                    context.assets.open("filter.frag").bufferedReader().use { it.readText() }
                ).also { renderer = it }
                preview = r.createWindowSurface(surface)
                previewW = width
                previewH = height
                r.setStamp(if (stampOn) dateStamp() else null)

                val id = cameraId(useFront) ?: error("Geen camera gevonden")
                val chars = manager.getCameraCharacteristics(id)
                frameSize = chooseSize(chars)
                val st = SurfaceTexture(r.cameraTexture)
                st.setDefaultBufferSize(frameSize.width, frameSize.height)
                st.setOnFrameAvailableListener({ onFrame(it) }, gl)
                texture = st
                val s = Surface(st)
                cameraSurface = s
                openCamera(id, chars, s)
            } catch (e: Exception) {
                report("Camera starten mislukt: ${e.message}")
            }
        }
    }

    /** Blokkeert tot alles losgelaten is; nodig voordat het scherm-surface verdwijnt. */
    fun stop() {
        if (released) return
        val done = CountDownLatch(1)
        gl.post { try { stopGl() } finally { done.countDown() } }
        done.await(2, TimeUnit.SECONDS)
    }

    fun release() {
        if (released) return
        stop()
        released = true
        gl.post { renderer?.release(); renderer = null; glThread.quitSafely() }
        cam.post { camThread.quitSafely() }
        sound.release()
    }

    fun setStamp(on: Boolean) {
        gl.post {
            stampOn = on
            renderer?.setStamp(if (on) dateStamp() else null)
        }
    }

    fun setZoom(value: Float) {
        cam.post {
            zoom = value.coerceIn(1f, maxZoom)
            applyZoom()
            submit()
        }
    }

    fun takePhoto(flash: Boolean) {
        cam.post {
            val useTorch = flash && hasFlash && request != null
            if (useTorch) setTorch(true)
            cam.postDelayed({
                gl.post { photoRequested = true }
                if (useTorch) cam.postDelayed({ setTorch(false) }, 300)
            }, if (useTorch) 700L else 0L)
        }
    }

    fun startRecording(withAudio: Boolean) {
        gl.post {
            val r = renderer ?: return@post
            if (recorder != null || preview == null) return@post
            try {
                val pending = MediaRepo.createVideo(context)
                video = pending
                val fd = context.contentResolver.openFileDescriptor(pending.uri, "w") ?: error("Geen opslag")
                videoFd = fd
                @Suppress("DEPRECATION")
                val rec = MediaRecorder()
                recorder = rec
                if (withAudio) rec.setAudioSource(MediaRecorder.AudioSource.MIC)
                rec.setVideoSource(MediaRecorder.VideoSource.SURFACE)
                rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                rec.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
                rec.setVideoSize(VIDEO_W, VIDEO_H)
                rec.setVideoFrameRate(30)
                rec.setVideoEncodingBitRate(2_500_000)
                if (withAudio) {
                    rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                    rec.setAudioSamplingRate(44100)
                    rec.setAudioEncodingBitRate(96_000)
                }
                rec.setOutputFile(fd.fileDescriptor)
                rec.prepare()
                sound.play(MediaActionSound.START_VIDEO_RECORDING)
                encoder = r.createWindowSurface(rec.surface)
                rec.start()
                main.post { onRecording(true) }
            } catch (e: Exception) {
                finishRecording(failed = true)
                report("Opnemen mislukt: ${e.message}")
            }
        }
    }

    fun stopRecording() {
        gl.post { finishRecording() }
    }

    // ---------- GL-thread ----------

    private fun finishRecording(failed: Boolean = false) {
        val rec = recorder
        val pending = video
        if (rec == null && pending == null) return
        var ok = !failed
        encoder?.let { renderer?.destroySurface(it) }
        encoder = null
        if (rec != null) {
            // stop() gooit een fout als er nog geen enkel frame is opgenomen
            if (ok) ok = runCatching { rec.stop() }.isSuccess
            rec.release()
        }
        recorder = null
        runCatching { videoFd?.close() }
        videoFd = null
        video = null
        if (pending != null) {
            if (ok) {
                MediaRepo.publish(context, pending.uri)
                if (!released) sound.play(MediaActionSound.STOP_VIDEO_RECORDING)
                report("Video opgeslagen")
            } else {
                MediaRepo.delete(context, pending.uri)
            }
        }
        main.post { onRecording(false) }
    }

    private fun stopGl() {
        finishRecording()
        photoRequested = false
        val closed = CountDownLatch(1)
        cam.post { try { closeCamera() } finally { closed.countDown() } }
        closed.await(1, TimeUnit.SECONDS)
        texture?.setOnFrameAvailableListener(null)
        cameraSurface?.release()
        cameraSurface = null
        texture?.release()
        texture = null
        preview?.let { renderer?.destroySurface(it) }
        preview = null
    }

    private fun onFrame(st: SurfaceTexture) {
        if (st !== texture) return
        val r = renderer ?: return
        val screen = preview ?: return
        try {
            r.makeCurrent(screen)
            st.updateTexImage()
            st.getTransformMatrix(matrix)
            val time = (SystemClock.elapsedRealtime() % 100_000L) / 1000f
            r.draw(matrix, previewW, previewH, mode, time, rotation = rotation)
            r.swap(screen)

            // Android spiegelt de selfiecamera al; voor het bestand draaien we dat terug.
            val mirror = front
            encoder?.let {
                r.makeCurrent(it)
                r.draw(matrix, VIDEO_W, VIDEO_H, mode, time, flipX = mirror, rotation = rotation)
                r.swap(it, System.nanoTime())
            }
            if (photoRequested) {
                photoRequested = false
                val bitmap = r.capture(matrix, frameSize.width, frameSize.height, mode, time, mirror, rotation)
                sound.play(MediaActionSound.SHUTTER_CLICK)
                save(bitmap)
            }
        } catch (e: Exception) {
            report("Beeldfout: ${e.message}")
        }
    }

    private fun save(bitmap: Bitmap) {
        Thread {
            val ok = runCatching { MediaRepo.savePhoto(context, bitmap) }.isSuccess
            bitmap.recycle()
            report(if (ok) "Foto opgeslagen" else "Foto opslaan mislukt")
        }.start()
    }

    private fun dateStamp(): Bitmap {
        val text = SimpleDateFormat("dd MM ''05", Locale.US).format(Date())
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textSize = 64f
            color = Color.rgb(255, 150, 30)
            setShadowLayer(10f, 0f, 0f, Color.rgb(255, 60, 0))
        }
        val bitmap = Bitmap.createBitmap(paint.measureText(text).toInt() + 24, 90, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).drawText(text, 12f, 66f, paint)
        return bitmap
    }

    // ---------- camera-thread ----------

    private fun cameraId(useFront: Boolean): String? {
        val facing = if (useFront) CameraCharacteristics.LENS_FACING_FRONT else CameraCharacteristics.LENS_FACING_BACK
        return manager.cameraIdList.firstOrNull {
            manager.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == facing
        } ?: manager.cameraIdList.firstOrNull()
    }

    /** Grootste 4:3-formaat tot ongeveer 3 megapixel. */
    private fun chooseSize(chars: CameraCharacteristics): Size {
        val sizes = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            ?.getOutputSizes(SurfaceTexture::class.java).orEmpty()
        return sizes.filter { it.width * 3 == it.height * 4 && it.width <= 2048 }
            .maxByOrNull { it.width } ?: Size(640, 480)
    }

    @SuppressLint("MissingPermission") // het scherm vraagt de toestemming voordat start() wordt aangeroepen
    private fun openCamera(id: String, chars: CameraCharacteristics, target: Surface) {
        cam.post {
            val mine = ++generation
            hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            activeArray = chars.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)
            maxZoom = chars.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 1f
            zoom = zoom.coerceIn(1f, maxZoom)
            try {
                manager.openCamera(id, object : CameraDevice.StateCallback() {
                    override fun onOpened(camera: CameraDevice) {
                        if (mine != generation) { camera.close(); return }
                        device = camera
                        try {
                            createSession(camera, target, mine)
                        } catch (e: Exception) {
                            report("Camerasessie mislukt: ${e.message}")
                        }
                    }

                    override fun onDisconnected(camera: CameraDevice) {
                        camera.close()
                    }

                    override fun onError(camera: CameraDevice, error: Int) {
                        camera.close()
                        report("Camerafout $error")
                    }
                }, cam)
            } catch (e: Exception) {
                report("Camera openen mislukt: ${e.message}")
            }
        }
    }

    private fun createSession(camera: CameraDevice, target: Surface, mine: Int) {
        val executor = Executor { cam.post(it) }
        val callback = object : CameraCaptureSession.StateCallback() {
            override fun onConfigured(s: CameraCaptureSession) {
                if (mine != generation) return
                try {
                    session = s
                    request = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                        addTarget(target)
                        set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                    }
                    applyZoom()
                    submit()
                } catch (e: Exception) {
                    report("Camerasessie mislukt: ${e.message}")
                }
            }

            override fun onConfigureFailed(s: CameraCaptureSession) {
                report("Camera instellen mislukt")
            }
        }
        camera.createCaptureSession(
            SessionConfiguration(SessionConfiguration.SESSION_REGULAR, listOf(OutputConfiguration(target)), executor, callback)
        )
    }

    private fun applyZoom() {
        val full = activeArray ?: return
        val w = (full.width() / zoom).toInt()
        val h = (full.height() / zoom).toInt()
        val x = (full.width() - w) / 2
        val y = (full.height() - h) / 2
        request?.set(CaptureRequest.SCALER_CROP_REGION, Rect(x, y, x + w, y + h))
    }

    private fun setTorch(on: Boolean) {
        request?.set(
            CaptureRequest.FLASH_MODE,
            if (on) CaptureRequest.FLASH_MODE_TORCH else CaptureRequest.FLASH_MODE_OFF
        )
        submit()
    }

    private fun submit() {
        val r = request ?: return
        runCatching { session?.setRepeatingRequest(r.build(), null, cam) }
    }

    private fun closeCamera() {
        generation++
        runCatching { session?.close() }
        session = null
        request = null
        device?.close()
        device = null
    }

    private fun report(text: String) {
        main.post { onMessage(text) }
    }
}
