package com.photocamultra

import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.util.Log
import java.nio.FloatBuffer

/**
 * A strongly blurred, very small copy of the live picture. [GlPreview] fills the border with it while a wider lens is still starting.
 * Only made while there is a border, and only [SIDE] points wide, so it costs next to nothing. Used on the drawing thread only.
 */
class EdgeBlur {
    /** The finished copy, upright like the screen. */
    var tex = 0; private set
    private val t = IntArray(2); private val fbo = IntArray(2); private var w = 0; private var h = 0; private var copy = 0; private var soft = 0

    /** The graphics memory was cleared by Android: everything has to be made again. */
    fun lost() { tex = 0; w = 0; h = 0; copy = 0; soft = 0 }

    /** Copies the camera picture [camera] small and blurs it. [m] turns it upright, [viewW] × [viewH] is the screen area drawn to afterwards. */
    fun make(camera: Int, m: FloatArray, viewW: Int, viewH: Int, quad: FloatBuffer) {
        val nh = (SIDE * viewH / viewW.coerceAtLeast(1)).coerceIn(16, 256)
        if (copy == 0) { copy = program(COPY); soft = program(SOFT) }
        if (w == 0 || h != nh) room(SIDE, nh)
        GLES20.glViewport(0, 0, w, h); GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        // Several reads per point, because the picture is made about twenty times smaller.
        GLES20.glUseProgram(copy); GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(copy, "uTex"), 1, false, m, 0); GLES20.glUniform2f(GLES20.glGetUniformLocation(copy, "uStep"), 1f / w, 1f / h)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo[0]); GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, camera); draw(copy, quad)
        // Sideways and downwards, three times, each time wider.
        GLES20.glUseProgram(soft); val step = GLES20.glGetUniformLocation(soft, "uStep")
        for (k in 0..5) { val a = k % 2; val r = (k / 2 + 1).toFloat()
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo[1 - a]); GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, t[a]); GLES20.glUniform2f(step, if (a == 0) r / w else 0f, if (a == 1) r / h else 0f); draw(soft, quad) }
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0); GLES20.glViewport(0, 0, viewW, viewH); tex = t[0]
    }

    /** Two pictures of this size, to blur from one into the other. */
    private fun room(nw: Int, nh: Int) {
        if (w != 0) { GLES20.glDeleteTextures(2, t, 0); GLES20.glDeleteFramebuffers(2, fbo, 0) }
        w = nw; h = nh; GLES20.glGenTextures(2, t, 0); GLES20.glGenFramebuffers(2, fbo, 0); GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        for (i in 0..1) {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, t[i]); GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
            for (k in intArrayOf(GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_TEXTURE_MAG_FILTER)) GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, k, GLES20.GL_LINEAR)
            for (k in intArrayOf(GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_TEXTURE_WRAP_T)) GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, k, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo[i]); GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, t[i], 0)
        }
    }

    /** Fills the target with one shader. */
    private fun draw(p: Int, quad: FloatBuffer) {
        val a = GLES20.glGetAttribLocation(p, "aPos"); val b = GLES20.glGetAttribLocation(p, "aTex")
        quad.position(0); GLES20.glVertexAttribPointer(a, 2, GLES20.GL_FLOAT, false, 16, quad); GLES20.glEnableVertexAttribArray(a)
        quad.position(2); GLES20.glVertexAttribPointer(b, 2, GLES20.GL_FLOAT, false, 16, quad); GLES20.glEnableVertexAttribArray(b)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
    }

    /** Compiles one shader pair and logs its error, if any. */
    private fun program(fs: String): Int {
        val p = GLES20.glCreateProgram()
        for ((k, src) in listOf(GLES20.GL_VERTEX_SHADER to VS, GLES20.GL_FRAGMENT_SHADER to fs)) { val s = GLES20.glCreateShader(k); GLES20.glShaderSource(s, src); GLES20.glCompileShader(s)
            val ok = IntArray(1); GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0); if (ok[0] == 0) Log.e("PhotoCam", "edge blur: " + GLES20.glGetShaderInfoLog(s)); GLES20.glAttachShader(p, s) }
        GLES20.glLinkProgram(p); return p
    }

    private companion object {
        const val SIDE = 72
        const val VS = "attribute vec2 aPos; attribute vec2 aTex; varying highp vec2 v; void main() { v = aTex; gl_Position = vec4(aPos, 0.0, 1.0); }"
        const val COPY = "#extension GL_OES_EGL_image_external : require\nprecision mediump float; varying highp vec2 v; uniform samplerExternalOES sTex; uniform highp mat4 uTex; uniform highp vec2 uStep;" +
            "void main() { vec3 c = vec3(0.0); for (int y = 0; y < 4; y++) for (int x = 0; x < 4; x++) { highp vec2 t = v + (vec2(float(x), float(y)) - 1.5) * 0.25 * uStep; c += texture2D(sTex, (uTex * vec4(t, 0.0, 1.0)).xy).rgb; } gl_FragColor = vec4(c / 16.0, 1.0); }"
        const val SOFT = "precision mediump float; varying highp vec2 v; uniform sampler2D sTex; uniform highp vec2 uStep;" +
            "void main() { vec3 c = vec3(0.0); float n = 0.0; for (int i = -5; i <= 5; i++) { float f = float(i); float w = exp(-f * f / 11.0); c += texture2D(sTex, v + f * uStep).rgb * w; n += w; } gl_FragColor = vec4(c / n, 1.0); }"
    }
}
