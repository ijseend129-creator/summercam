package nl.summercam.camera

import android.graphics.Bitmap
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLUtils
import android.view.Surface
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/** Al het OpenGL ES-werk. Alleen gebruiken vanaf de GL-thread. */
class GlRenderer(fragmentSource: String) {
    private val display: EGLDisplay
    private val config: EGLConfig
    private val context: EGLContext
    private val pbuffer: EGLSurface
    val cameraTexture: Int
    private val camProgram: Int
    private val stampProgram: Int
    private var stampTexture = 0
    private var stampAspect = 1f
    private val quad: FloatBuffer = floats(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)

    init {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val version = IntArray(2)
        check(EGL14.eglInitialize(display, version, 0, version, 1)) { "eglInitialize mislukt" }
        val attribs = intArrayOf(
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT or EGL14.EGL_PBUFFER_BIT,
            0x3142 /* EGL_RECORDABLE_ANDROID */, 1,
            EGL14.EGL_NONE
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        check(EGL14.eglChooseConfig(display, attribs, 0, configs, 0, 1, count, 0) && count[0] > 0) { "Geen EGL-config" }
        config = configs[0]!!
        context = EGL14.eglCreateContext(
            display, config, EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0
        )
        pbuffer = EGL14.eglCreatePbufferSurface(
            display, config, intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0
        )
        makeCurrent(pbuffer)

        cameraTexture = newTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES)
        camProgram = program(
            """
            attribute vec2 aPos;
            uniform vec2 uFlip;
            varying vec2 vUv;
            void main() {
                vUv = aPos * 0.5 + 0.5;
                gl_Position = vec4(aPos * uFlip, 0.0, 1.0);
            }
            """, fragmentSource
        )
        stampProgram = program(
            """
            attribute vec2 aPos;
            uniform vec4 uRect;
            uniform float uFlipY;
            varying vec2 vUv;
            void main() {
                vec2 t = aPos * 0.5 + 0.5;
                vUv = vec2(t.x, 1.0 - t.y);
                vec2 p = uRect.xy + t * uRect.zw;
                gl_Position = vec4(p.x, p.y * uFlipY, 0.0, 1.0);
            }
            """,
            """
            precision mediump float;
            uniform sampler2D uTex;
            varying vec2 vUv;
            void main() { gl_FragColor = texture2D(uTex, vUv); }
            """
        )
    }

    fun createWindowSurface(surface: Surface): EGLSurface {
        val s = EGL14.eglCreateWindowSurface(display, config, surface, intArrayOf(EGL14.EGL_NONE), 0)
        check(s != null && s != EGL14.EGL_NO_SURFACE) { "Kan EGL-surface niet maken" }
        return s
    }

    fun makeCurrent(surface: EGLSurface = pbuffer) {
        EGL14.eglMakeCurrent(display, surface, surface, context)
    }

    fun destroySurface(surface: EGLSurface) {
        makeCurrent()
        EGL14.eglDestroySurface(display, surface)
    }

    fun swap(surface: EGLSurface, timeNanos: Long? = null) {
        if (timeNanos != null) EGLExt.eglPresentationTimeANDROID(display, surface, timeNanos)
        EGL14.eglSwapBuffers(display, surface)
    }

    fun setStamp(bitmap: Bitmap?) {
        makeCurrent()
        if (stampTexture != 0) GLES20.glDeleteTextures(1, intArrayOf(stampTexture), 0)
        stampTexture = 0
        if (bitmap == null) return
        stampTexture = newTexture(GLES20.GL_TEXTURE_2D)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)
        stampAspect = bitmap.height.toFloat() / bitmap.width
    }

    /** Teken het camerabeeld met filter en datumstempel op het huidige doel. */
    fun draw(
        texMatrix: FloatArray, width: Int, height: Int, mode: Int, time: Float,
        flipX: Boolean = false, flipY: Boolean = false, rotation: Int = 0
    ) {
        GLES20.glViewport(0, 0, width, height)
        GLES20.glUseProgram(camProgram)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, cameraTexture)
        GLES20.glUniform1i(uniform(camProgram, "uTex"), 0)
        GLES20.glUniformMatrix4fv(uniform(camProgram, "uTexMatrix"), 1, false, texMatrix, 0)
        GLES20.glUniform2f(uniform(camProgram, "uFlip"), if (flipX) -1f else 1f, if (flipY) -1f else 1f)
        GLES20.glUniform2f(uniform(camProgram, "uRes"), width.toFloat(), height.toFloat())
        GLES20.glUniform1f(uniform(camProgram, "uTime"), time)
        GLES20.glUniform1i(uniform(camProgram, "uMode"), mode)
        GLES20.glUniform1i(uniform(camProgram, "uRot"), rotation)
        drawQuad(camProgram)

        if (stampTexture != 0) {
            GLES20.glEnable(GLES20.GL_BLEND)
            GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA)
            GLES20.glUseProgram(stampProgram)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, stampTexture)
            GLES20.glUniform1i(uniform(stampProgram, "uTex"), 0)
            val w = 0.62f                             // 31% van de beeldbreedte
            val h = w * stampAspect * width / height
            GLES20.glUniform4f(uniform(stampProgram, "uRect"), 0.95f - w, -0.95f, w, h)
            GLES20.glUniform1f(uniform(stampProgram, "uFlipY"), if (flipY) -1f else 1f)
            drawQuad(stampProgram)
            GLES20.glDisable(GLES20.GL_BLEND)
        }
    }

    /** Render één frame buiten beeld en geef het terug als foto. */
    fun capture(texMatrix: FloatArray, width: Int, height: Int, mode: Int, time: Float, mirror: Boolean, rotation: Int): Bitmap {
        makeCurrent()
        val tex = newTexture(GLES20.GL_TEXTURE_2D)
        GLES20.glTexImage2D(
            GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, width, height, 0,
            GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null
        )
        val fbo = IntArray(1)
        GLES20.glGenFramebuffers(1, fbo, 0)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo[0])
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, tex, 0)
        // flipY: glReadPixels leest van onder naar boven, een Bitmap van boven naar onder.
        draw(texMatrix, width, height, mode, time, flipX = mirror, flipY = true, rotation = rotation)
        val buffer = ByteBuffer.allocateDirect(width * height * 4).order(ByteOrder.nativeOrder())
        GLES20.glReadPixels(0, 0, width, height, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buffer)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        GLES20.glDeleteFramebuffers(1, fbo, 0)
        GLES20.glDeleteTextures(1, intArrayOf(tex), 0)
        buffer.rewind()
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { copyPixelsFromBuffer(buffer) }
    }

    fun release() {
        makeCurrent()
        GLES20.glDeleteProgram(camProgram)
        GLES20.glDeleteProgram(stampProgram)
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        EGL14.eglDestroySurface(display, pbuffer)
        EGL14.eglDestroyContext(display, context)
        EGL14.eglReleaseThread()
    }

    private fun uniform(program: Int, name: String) = GLES20.glGetUniformLocation(program, name)

    private fun drawQuad(program: Int) {
        val pos = GLES20.glGetAttribLocation(program, "aPos")
        GLES20.glEnableVertexAttribArray(pos)
        GLES20.glVertexAttribPointer(pos, 2, GLES20.GL_FLOAT, false, 0, quad)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(pos)
    }

    private fun newTexture(target: Int): Int {
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        GLES20.glBindTexture(target, ids[0])
        GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        return ids[0]
    }

    private fun program(vertex: String, fragment: String): Int {
        fun shader(type: Int, source: String): Int {
            val id = GLES20.glCreateShader(type)
            // #extension moet de eerste regel zijn
            GLES20.glShaderSource(id, source.trimStart())
            GLES20.glCompileShader(id)
            val ok = IntArray(1)
            GLES20.glGetShaderiv(id, GLES20.GL_COMPILE_STATUS, ok, 0)
            check(ok[0] != 0) { "Shaderfout: " + GLES20.glGetShaderInfoLog(id) }
            return id
        }
        val v = shader(GLES20.GL_VERTEX_SHADER, vertex)
        val f = shader(GLES20.GL_FRAGMENT_SHADER, fragment)
        val p = GLES20.glCreateProgram()
        GLES20.glAttachShader(p, v)
        GLES20.glAttachShader(p, f)
        GLES20.glLinkProgram(p)
        val ok = IntArray(1)
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0)
        check(ok[0] != 0) { "Linkfout: " + GLES20.glGetProgramInfoLog(p) }
        GLES20.glDeleteShader(v)
        GLES20.glDeleteShader(f)
        return p
    }

    private fun floats(vararg v: Float): FloatBuffer =
        ByteBuffer.allocateDirect(v.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(v); position(0) }
}
