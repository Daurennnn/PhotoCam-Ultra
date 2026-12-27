package com.photocamultra

import android.content.Context
import android.graphics.SurfaceTexture
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/**
 * Camera preview drawn with OpenGL so zebra, false color and peaking are computed per pixel
 * on the live preview itself: full resolution, no lag, no drift.
 */
class GlPreview(ctx: Context) : GLSurfaceView(ctx), GLSurfaceView.Renderer, SurfaceTexture.OnFrameAvailableListener {
    var onTextureReady: ((SurfaceTexture) -> Unit)? = null

    @Volatile var zebra = false
    /** Film effects shown live: grain, halation, glow, vignette and leak (dust and date only appear in the photo). */
    @Volatile var fx: FilmFx? = null
    /** Part of the view that becomes the photo: x, y, width, height (0..1, y down). */
    @Volatile var frame = floatArrayOf(0f, 0f, 1f, 1f)
    /** Colour table shown live: a film look or an imported LUT. Uploaded to a texture on the GL thread. */
    @Volatile var lut: CubeLut? = null
    private var lutTex = 0; private var lutShown: CubeLut? = null; private var lutN = 0
    @Volatile var falseColor = false
    @Volatile var peaking = false
    @Volatile var zebraLevel = 0.95f
    @Volatile var peakThreshold = 0.12f
    @Volatile var peakColor = 0xFFFF1744.toInt()
    @Volatile var bufW = 1440
    @Volatile var bufH = 1080
    /** While sleeping, frames are consumed but not drawn. */
    @Volatile var sleeping = false
    /** Focus magnifier: zoom factor (1 = off) and the point it zooms into, in view coordinates 0..1 (y down). */
    @Volatile var mag = 1f
    @Volatile var magX = 0.5f
    @Volatile var magY = 0.5f
    /** Crop zoom shown as a real zoom of the preview (when the Dazz-style frame is off). */
    @Volatile var baseZoom = 1f
    /** Middle of that zoom against the middle of the picture (view coordinates, y down). */
    @Volatile var midX = 0f
    @Volatile var midY = 0f

    // The next lens needs a moment to start. Its zoom is only used from its first picture on, so the view doesn't jump.
    @Volatile private var waiting = false
    @Volatile private var nextZoom = 1f
    @Volatile private var oldStamp = 0L
    fun zoomTo(z: Float) { if (waiting) nextZoom = z else baseZoom = z }
    /** Another lens is starting: its zoom waits for its first picture, so the view doesn't jump. */
    fun newCamera() { nextZoom = baseZoom; oldStamp = stamp; waiting = true }
    @Volatile private var stamp = 0L

    private var st: SurfaceTexture? = null
    private var tex = 0
    private var prog = 0
    /** Uniform locations, looked up once per program instead of every frame. */
    private val places = HashMap<String, Int>()
    private val mtx = FloatArray(16)
    private var count = 0
    /** Handedness of the picture (+1 / -1): differs between a mirrored and an unmirrored camera. */
    @Volatile var flip = 0; private set
    private val main = Handler(Looper.getMainLooper())
    private val stripe = ctx.dp(7f)

    private val quad: FloatBuffer = ByteBuffer.allocateDirect(16 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
        put(floatArrayOf(-1f, -1f, 0f, 0f, 1f, -1f, 1f, 0f, -1f, 1f, 0f, 1f, 1f, 1f, 1f, 1f)); position(0)
    }

    init {
        setEGLContextClientVersion(2)
        preserveEGLContextOnPause = true
        setRenderer(this)
        renderMode = RENDERMODE_WHEN_DIRTY
    }

    private val VS = """
        attribute vec2 aPos; attribute vec2 aTex; uniform mat4 uTex; uniform float uMag; uniform vec2 uMagC; varying vec2 vTex; varying vec2 vPos; varying vec2 vAll;
        void main() {
            vPos = vec2(aTex.x, 1.0 - aTex.y);
            gl_Position = vec4(aPos, 0.0, 1.0);
            vec2 t = uMagC + aTex * uMag;
            vAll = t; vTex = (uTex * vec4(t, 0.0, 1.0)).xy;
        }
    """.trimIndent()

    private val FS = """
        #extension GL_OES_EGL_image_external : require
        #ifdef GL_FRAGMENT_PRECISION_HIGH
        precision highp float;
        #else
        precision mediump float;
        #endif
        uniform samplerExternalOES sTex; varying vec2 vTex; varying vec2 vPos; varying vec2 vAll;
        uniform float uZebra, uFc, uPeak, uZebraLvl, uPeakThr, uPhase, uStripe;
        uniform vec2 uTexel; uniform vec3 uPeakCol;
        uniform float uFx, uGrain, uGrainPx, uHal, uGlow, uVig, uLeak, uSeed; uniform vec4 uFrame; uniform vec2 uView;
        float hash(vec2 p) { vec3 q = fract(vec3(p.xyx) * 0.1031); q += dot(q, q.yzx + 33.33); return fract((q.x + q.y) * q.z); }
        float grain(vec2 p) { vec2 i = floor(p); vec2 f = fract(p); return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), f.x), mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), f.x), f.y) * 2.0 - 1.0; }
        uniform sampler2D uLut; uniform float uLutOn, uLutN;
        // 3D table packed as N slices side by side (N*N × N): two bilinear reads, mixed along blue.
        vec3 lut3(vec3 c) {
            float n = uLutN; c = clamp(c, 0.0, 1.0);
            float b = c.b * (n - 1.0); float b0 = floor(b); float b1 = min(b0 + 1.0, n - 1.0); float f = b - b0;
            float x = (c.r * (n - 1.0) + 0.5) / (n * n); float y = (c.g * (n - 1.0) + 0.5) / n;
            vec3 s0 = texture2D(uLut, vec2(x + b0 / n, y)).rgb; vec3 s1 = texture2D(uLut, vec2(x + b1 / n, y)).rgb;
            return mix(s0, s1, f);
        }
        const vec3 W = vec3(0.2126, 0.7152, 0.0722);
        float L(vec2 o) { return dot(texture2D(sTex, vTex + o * uTexel).rgb, W); }
        void main() {
            // Zoomed out past the edge while a wider lens starts: nothing there yet.
            if (vAll.x < -0.001 || vAll.y < -0.001 || vAll.x > 1.001 || vAll.y > 1.001) { gl_FragColor = vec4(0.03, 0.03, 0.03, 1.0); return; }
            vec3 c = texture2D(sTex, vTex).rgb;
            float y = dot(c, W);
            if (uLutOn > 0.5) c = lut3(c);
            if (uFx > 0.5) {
                vec2 q = (vPos - uFrame.xy) / uFrame.zw; vec2 px = uFrame.zw * uView; vec2 d = (q - 0.5) * px / (0.5 * length(px));
                c *= 1.0 - uVig * smoothstep(0.0, 1.0, (dot(d, d) - 0.12) / 0.95);
                if (uHal + uGlow > 0.0) {
                    // A ring of samples stands in for the wide blur of the photo.
                    float h = 0.0; float w = 0.0;
                    for (int i = 0; i < 10; i++) { float a = float(i) * 2.4 + uSeed; float r = 0.0035 + 0.0016 * float(i); vec2 o = vec2(cos(a), sin(a)) * r;
                        float v = dot(texture2D(sTex, vTex + o * vec2(1.0, uTexel.y / uTexel.x)).rgb, vec3(0.35, 0.5, 0.15)); h += smoothstep(0.80, 1.0, v); w += v * v; }
                    float ha = min(1.0, h * 0.17) * uHal; float gl = min(1.0, (h * 0.07 + w * 0.03) * 1.2) * uGlow;
                    c += (1.0 - c) * ha * vec3(0.92, 0.30, 0.07); c += (1.0 - c) * gl * vec3(1.0, 0.95, 0.86);
                }
                if (uLeak > 0.0) { float s = 0.17 * (1.0 + 0.25 * sin(q.y * 9.0)); float v = exp(-(1.0 - q.x) / s) * exp(-(q.y - 0.4) * (q.y - 0.4) / 0.2) * uLeak; c += (1.0 - c) * vec3(v, v * v * 0.72, v * v * v * 0.22); }
                if (uGrain > 0.0) { float e = dot(c, vec3(0.3, 0.6, 0.1)); c += uGrain * (0.30 + 2.8 * e * (1.0 - e)) * (1.0 - 0.35 * e) * grain(gl_FragCoord.xy / uGrainPx + uSeed * 61.0); }
                c = clamp(c, 0.0, 1.0);
            }
            if (uFc > 0.5) {
                float p = y * 100.0;
                vec3 g = vec3(y);
                if (p < 2.0) g = vec3(0.48, 0.12, 0.64);
                else if (p < 10.0) g = vec3(0.12, 0.24, 1.0);
                else if (p < 20.0) g = vec3(0.16, 0.71, 0.96);
                else if (p >= 42.0 && p < 52.0) g = vec3(0.24, 0.69, 0.26);
                else if (p >= 58.0 && p < 68.0) g = vec3(1.0, 0.56, 0.69);
                else if (p >= 85.0 && p < 93.0) g = vec3(1.0, 0.95, 0.46);
                else if (p >= 93.0 && p < 97.0) g = vec3(1.0, 0.76, 0.03);
                else if (p >= 97.0 && p < 99.0) g = vec3(1.0, 0.44, 0.0);
                else if (p >= 99.0) g = vec3(0.9, 0.22, 0.21);
                c = g;
            } else {
                if (uPeak > 0.5) {
                    float gx = -L(vec2(-1.0, -1.0)) - 2.0 * L(vec2(-1.0, 0.0)) - L(vec2(-1.0, 1.0))
                               + L(vec2(1.0, -1.0)) + 2.0 * L(vec2(1.0, 0.0)) + L(vec2(1.0, 1.0));
                    float gy = -L(vec2(-1.0, -1.0)) - 2.0 * L(vec2(0.0, -1.0)) - L(vec2(1.0, -1.0))
                               + L(vec2(-1.0, 1.0)) + 2.0 * L(vec2(0.0, 1.0)) + L(vec2(1.0, 1.0));
                    float m = sqrt(gx * gx + gy * gy);
                    if (m > uPeakThr) c = mix(c, uPeakCol, clamp((m - uPeakThr) / uPeakThr + 0.6, 0.0, 1.0));
                }
                if (uZebra > 0.5 && y >= uZebraLvl) {
                    float s = mod(gl_FragCoord.x + gl_FragCoord.y + uPhase, uStripe * 2.0);
                    if (s < uStripe) c = vec3(0.0);
                }
            }
            gl_FragColor = vec4(c, 1.0);
        }
    """.trimIndent()

    /** Compiles a shader and logs its error, if any. */
    private fun shader(type: Int, src: String): Int {
        val s = GLES20.glCreateShader(type)
        GLES20.glShaderSource(s, src); GLES20.glCompileShader(s)
        val ok = IntArray(1); GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0)
        if (ok[0] == 0) Log.e("PhotoCam", "shader: " + GLES20.glGetShaderInfoLog(s))
        return s
    }

    override fun onSurfaceCreated(gl: GL10?, cfg: EGLConfig?) {
        lutTex = 0; lutShown = null      // new GL context: textures are gone
        val t = IntArray(1); GLES20.glGenTextures(1, t, 0); tex = t[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, tex)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        prog = GLES20.glCreateProgram(); places.clear()
        GLES20.glAttachShader(prog, shader(GLES20.GL_VERTEX_SHADER, VS))
        GLES20.glAttachShader(prog, shader(GLES20.GL_FRAGMENT_SHADER, FS))
        GLES20.glLinkProgram(prog)
        st?.release()
        val s = SurfaceTexture(tex)
        s.setOnFrameAvailableListener(this)
        st = s
        main.post { onTextureReady?.invoke(s) }
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) = GLES20.glViewport(0, 0, w, h)

    override fun onDrawFrame(gl: GL10?) {
        val s = st ?: return
        try { s.updateTexImage() } catch (e: Exception) { return }
        stamp = s.timestamp; if (waiting && stamp != oldStamp) { waiting = false; baseZoom = nextZoom }
        if (sleeping) { GLES20.glClearColor(0f, 0f, 0f, 1f); GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT); return }
        s.getTransformMatrix(mtx)
        flip = if (mtx[0] * mtx[5] - mtx[1] * mtx[4] >= 0) 1 else -1
        GLES20.glClearColor(0f, 0f, 0f, 1f); GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        GLES20.glUseProgram(prog)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, tex)
        fun u(n: String) = places.getOrPut(n) { GLES20.glGetUniformLocation(prog, n) }
        GLES20.glUniformMatrix4fv(u("uTex"), 1, false, mtx, 0)
        // View point p keeps showing the same frame point while zoomed: t = off + a * scale.
        val z = baseZoom.coerceAtLeast(0.3f); val scale = 1f / (z * mag.coerceAtLeast(1f))
        val px = magX; val py = 1f - magY
        val fx = 0.5f + midX + (px - 0.5f) / z; val fy = 0.5f - midY + (py - 0.5f) / z
        GLES20.glUniform1f(u("uMag"), scale)
        GLES20.glUniform2f(u("uMagC"), fx - px * scale, fy - py * scale)
        GLES20.glUniform1f(u("uZebra"), if (zebra) 1f else 0f)
        GLES20.glUniform1f(u("uFc"), if (falseColor) 1f else 0f)
        GLES20.glUniform1f(u("uPeak"), if (peaking) 1f else 0f)
        GLES20.glUniform1f(u("uZebraLvl"), zebraLevel)
        GLES20.glUniform1f(u("uPeakThr"), peakThreshold)
        count++
        GLES20.glUniform1f(u("uPhase"), (count / 2 % 1000).toFloat())
        GLES20.glUniform1f(u("uStripe"), stripe)
        GLES20.glUniform2f(u("uTexel"), 1f / bufW, 1f / bufH)
        val lt = lut
        if (lt !== lutShown) {
            lutShown = lt
            if (lt != null) {
                if (lutTex == 0) { val t = IntArray(1); GLES20.glGenTextures(1, t, 0); lutTex = t[0] }
                val k = lt.resized(48); lutN = k.n
                val px = java.nio.ByteBuffer.allocateDirect(k.n * k.n * k.n * 4)
                for (g in 0 until k.n) for (b in 0 until k.n) for (r in 0 until k.n) {   // row g, column r + b*N
                    val o = ((b * k.n + g) * k.n + r) * 3
                    px.put((k.data[o] * 255 + 0.5f).toInt().toByte()); px.put((k.data[o + 1] * 255 + 0.5f).toInt().toByte())
                    px.put((k.data[o + 2] * 255 + 0.5f).toInt().toByte()); px.put(255.toByte())
                }
                px.position(0)
                GLES20.glActiveTexture(GLES20.GL_TEXTURE1); GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, lutTex)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
                GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, k.n * k.n, k.n, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, px)
                GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            }
        }
        GLES20.glUniform1f(u("uLutOn"), if (lt != null && lutTex != 0) 1f else 0f)
        // The LUT sampler always points at unit 1 (a 2D texture there, even a dummy): leaving it on unit 0
        // next to the camera's external texture makes the draw invalid on many GPUs – a black preview.
        if (lutTex == 0) { val t = IntArray(1); GLES20.glGenTextures(1, t, 0); lutTex = t[0]
            GLES20.glActiveTexture(GLES20.GL_TEXTURE1); GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, lutTex)
            val one = java.nio.ByteBuffer.allocateDirect(4).put(byteArrayOf(-1, -1, -1, -1)).also { it.position(0) }
            GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, 1, 1, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, one)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0) }
        GLES20.glActiveTexture(GLES20.GL_TEXTURE1); GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, lutTex)
        GLES20.glUniform1i(u("uLut"), 1); GLES20.glUniform1f(u("uLutN"), lutN.toFloat().coerceAtLeast(2f))
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glUniform1i(u("sTex"), 0)
        val f = this.fx; GLES20.glUniform1f(u("uFx"), if (f == null) 0f else 1f)
        if (f != null) {
            GLES20.glUniform1f(u("uGrain"), f.grain / 100f * 0.17f); GLES20.glUniform1f(u("uGrainPx"), (height / 1500f * f.coarse).coerceAtLeast(1f))
            GLES20.glUniform1f(u("uHal"), f.halation / 100f); GLES20.glUniform1f(u("uGlow"), f.glow / 100f * 0.55f); GLES20.glUniform1f(u("uVig"), f.vignette / 100f * 0.85f); GLES20.glUniform1f(u("uLeak"), f.leak / 100f)
            GLES20.glUniform1f(u("uSeed"), (count / 3 % 97) * 0.37f)
            val r = frame; GLES20.glUniform4f(u("uFrame"), r[0], r[1], r[2].coerceAtLeast(0.01f), r[3].coerceAtLeast(0.01f)); GLES20.glUniform2f(u("uView"), width.toFloat(), height.toFloat())
        }
        val pc = peakColor
        GLES20.glUniform3f(u("uPeakCol"), ((pc shr 16) and 255) / 255f, ((pc shr 8) and 255) / 255f, (pc and 255) / 255f)
        val aPos = GLES20.glGetAttribLocation(prog, "aPos"); val aTex = GLES20.glGetAttribLocation(prog, "aTex")
        quad.position(0); GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 16, quad); GLES20.glEnableVertexAttribArray(aPos)
        quad.position(2); GLES20.glVertexAttribPointer(aTex, 2, GLES20.GL_FLOAT, false, 16, quad); GLES20.glEnableVertexAttribArray(aTex)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
    }

    override fun onFrameAvailable(s: SurfaceTexture) = requestRender()
}
