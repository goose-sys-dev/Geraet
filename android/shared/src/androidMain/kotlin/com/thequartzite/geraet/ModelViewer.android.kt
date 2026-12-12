package com.thequartzite.geraet

import android.content.Context
import android.graphics.BitmapFactory
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.IntBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

@Composable
actual fun ModelViewer(model: GltfModel?, clip: Int, playing: Boolean, resetKey: Int, background: Color, modifier: Modifier) {
    AndroidView(factory = { ModelSurface(it) }, modifier = modifier, update = { v ->
        v.renderer.background = floatArrayOf(background.red, background.green, background.blue)
        v.show(model, clip, playing, resetKey)
    })
}

private fun floats(a: FloatArray): FloatBuffer =
    ByteBuffer.allocateDirect(a.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(a); position(0) }
private fun ints(a: IntArray): IntBuffer =
    ByteBuffer.allocateDirect(a.size * 4).order(ByteOrder.nativeOrder()).asIntBuffer().apply { put(a); position(0) }

class ModelSurface(ctx: Context) : GLSurfaceView(ctx) {
    val renderer = ModelRenderer()
    private var shown: GltfModel? = null
    private var resetKey = 0

    private val scale = ScaleGestureDetector(ctx, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: ScaleGestureDetector): Boolean { renderer.cam.zoom(d.scaleFactor); requestRender(); return true }
    })
    private val gestures = GestureDetector(ctx, object : GestureDetector.SimpleOnGestureListener() {
        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
            if (e2.pointerCount == 1) { renderer.cam.rotate(-dx * 0.6f, -dy * 0.6f); requestRender() }
            return true
        }
        override fun onDoubleTap(e: MotionEvent): Boolean { renderer.cam.reset(); requestRender(); return true }
    })

    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(8, 8, 8, 8, 24, 0)
        setRenderer(renderer)
        renderMode = RENDERMODE_WHEN_DIRTY
    }

    fun show(model: GltfModel?, clip: Int, playing: Boolean, reset: Int) {
        if (model !== shown) {
            shown = model
            queueEvent { renderer.setModel(model) }
        }
        if (reset != resetKey) { resetKey = reset; renderer.cam.reset() }
        renderer.clip = clip
        renderer.setPlaying(playing)
        renderMode = if (model != null && model.clips.isNotEmpty() && playing) RENDERMODE_CONTINUOUSLY else RENDERMODE_WHEN_DIRTY
        requestRender()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        parent?.requestDisallowInterceptTouchEvent(true)
        scale.onTouchEvent(event)
        if (!scale.isInProgress) gestures.onTouchEvent(event)
        return true
    }
}

class ModelRenderer : GLSurfaceView.Renderer {
    val cam = OrbitCamera()
    @Volatile var background = floatArrayOf(0f, 0f, 0f)
    @Volatile var clip = 0
    private var model: GltfModel? = null
    private var program = 0
    private var w = 1; private var h = 1
    private var t0 = System.nanoTime()
    private var pausedAt = -1f
    private var lastClip = -2
    private var lastT = -1f

    private class Gpu(val pos: Int, val nrm: Int, val uv: Int, val idx: Int, val count: Int, val tex: Int, val color: FloatArray)
    private val gpu = mutableListOf<Gpu>()

    fun setPlaying(on: Boolean) {
        val now = (System.nanoTime() - t0) / 1e9f
        if (!on && pausedAt < 0) pausedAt = now
        if (on && pausedAt >= 0) { t0 = System.nanoTime() - (pausedAt * 1e9).toLong(); pausedAt = -1f }
    }

    fun setModel(m: GltfModel?) {
        release()
        model = m
        if (m == null) return
        cam.frame(m)
        t0 = System.nanoTime(); lastClip = -2
        val bufs = IntArray(4)
        val textures = HashMap<Int, Int>()
        val frame = m.frame(-1, 0f)
        m.prims.forEachIndexed { i, p ->
            GLES30.glGenBuffers(4, bufs, 0)
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, bufs[0])
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, p.positions.size * 4, floats(frame[i].first), GLES30.GL_DYNAMIC_DRAW)
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, bufs[1])
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, p.normals.size * 4, floats(frame[i].second), GLES30.GL_DYNAMIC_DRAW)
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, bufs[2])
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, p.uvs.size * 4, floats(p.uvs), GLES30.GL_STATIC_DRAW)
            GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, bufs[3])
            GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, p.indices.size * 4, ints(p.indices), GLES30.GL_STATIC_DRAW)
            val tex = p.image?.let { img ->
                textures.getOrPut(img) {
                    val bytes = m.images.getOrNull(img) ?: return@getOrPut 0
                    val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@getOrPut 0
                    val t = IntArray(1); GLES30.glGenTextures(1, t, 0)
                    GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, t[0])
                    GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bmp, 0)
                    GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
                    GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
                    GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
                    bmp.recycle()
                    t[0]
                }
            } ?: 0
            gpu += Gpu(bufs[0], bufs[1], bufs[2], bufs[3], p.indices.size, tex, p.color)
        }
    }

    private fun release() {
        for (g in gpu) {
            GLES30.glDeleteBuffers(4, intArrayOf(g.pos, g.nrm, g.uv, g.idx), 0)
            if (g.tex != 0) GLES30.glDeleteTextures(1, intArrayOf(g.tex), 0)
        }
        gpu.clear()
    }

    override fun onSurfaceCreated(unused: GL10?, config: EGLConfig?) {
        program = link(VERT, FRAG)
        gpu.clear()            // a new context: old buffers are gone
        model?.let { val m = it; model = null; setModel(m) }
    }

    override fun onSurfaceChanged(unused: GL10?, width: Int, height: Int) { w = width; h = maxOf(1, height); GLES30.glViewport(0, 0, width, height) }

    override fun onDrawFrame(unused: GL10?) {
        val bg = background
        GLES30.glClearColor(bg[0], bg[1], bg[2], 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)
        val m = model ?: return
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        // animation: CPU-skinned positions for this moment
        val c = m.clips.getOrNull(clip)
        if (c != null) {
            val now = if (pausedAt >= 0) pausedAt else (System.nanoTime() - t0) / 1e9f
            val t = now % c.length
            if (clip != lastClip || t != lastT) {
                val f = m.frame(clip, t)
                f.forEachIndexed { i, (pos, nrm) ->
                    val g = gpu.getOrNull(i) ?: return@forEachIndexed
                    GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, g.pos); GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, pos.size * 4, floats(pos))
                    GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, g.nrm); GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, nrm.size * 4, floats(nrm))
                }
                lastClip = clip; lastT = t
            }
        } else if (lastClip != -1) {
            m.frame(-1, 0f).forEachIndexed { i, (pos, nrm) ->
                val g = gpu.getOrNull(i) ?: return@forEachIndexed
                GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, g.pos); GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, pos.size * 4, floats(pos))
                GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, g.nrm); GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, nrm.size * 4, floats(nrm))
            }
            lastClip = -1
        }
        GLES30.glUseProgram(program)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(program, "u_vp"), 1, false, cam.viewProj(w.toFloat() / h), 0)
        val eye = cam.eye()
        GLES30.glUniform3f(GLES30.glGetUniformLocation(program, "u_view"), eye[0] - cam.target[0], eye[1] - cam.target[1], eye[2] - cam.target[2])
        GLES30.glUniform1i(GLES30.glGetUniformLocation(program, "u_tex"), 0)
        val uColor = GLES30.glGetUniformLocation(program, "u_color")
        val uHas = GLES30.glGetUniformLocation(program, "u_has_tex")
        for (g in gpu) {
            for ((loc, buf, n) in listOf(Triple(0, g.pos, 3), Triple(1, g.nrm, 3), Triple(2, g.uv, 2))) {
                GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, buf)
                GLES30.glEnableVertexAttribArray(loc)
                GLES30.glVertexAttribPointer(loc, n, GLES30.GL_FLOAT, false, 0, 0)
            }
            GLES30.glUniform4f(uColor, g.color[0], g.color[1], g.color[2], g.color.getOrElse(3) { 1f })
            GLES30.glUniform1i(uHas, if (g.tex != 0) 1 else 0)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, g.tex)
            GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, g.idx)
            GLES30.glDrawElements(GLES30.GL_TRIANGLES, g.count, GLES30.GL_UNSIGNED_INT, 0)
        }
    }

    private fun link(vs: String, fs: String): Int {
        fun shader(type: Int, src: String) = GLES30.glCreateShader(type).also { GLES30.glShaderSource(it, src); GLES30.glCompileShader(it) }
        val p = GLES30.glCreateProgram()
        GLES30.glAttachShader(p, shader(GLES30.GL_VERTEX_SHADER, vs))
        GLES30.glAttachShader(p, shader(GLES30.GL_FRAGMENT_SHADER, fs))
        GLES30.glBindAttribLocation(p, 0, "a_pos"); GLES30.glBindAttribLocation(p, 1, "a_nrm"); GLES30.glBindAttribLocation(p, 2, "a_uv")
        GLES30.glLinkProgram(p)
        return p
    }

    companion object {
        const val VERT = """#version 300 es
layout(location=0) in vec3 a_pos;
layout(location=1) in vec3 a_nrm;
layout(location=2) in vec2 a_uv;
uniform mat4 u_vp;
out vec3 v_nrm;
out vec2 v_uv;
void main() { v_nrm = a_nrm; v_uv = a_uv; gl_Position = u_vp * vec4(a_pos, 1.0); }
"""
        const val FRAG = """#version 300 es
precision mediump float;
in vec3 v_nrm;
in vec2 v_uv;
uniform sampler2D u_tex;
uniform bool u_has_tex;
uniform vec4 u_color;
uniform vec3 u_view;
out vec4 frag;
void main() {
    vec3 n = normalize(v_nrm);
    if (!gl_FrontFacing) n = -n;
    vec4 base = u_color * (u_has_tex ? texture(u_tex, v_uv) : vec4(1.0));
    if (base.a < 0.05) discard;
    float d = max(dot(n, normalize(vec3(0.5, 1.0, 0.8))), 0.0);
    float fill = max(dot(n, normalize(vec3(-0.6, 0.3, -0.7))), 0.0);
    float rim = pow(1.0 - max(dot(n, normalize(u_view)), 0.0), 3.0);
    frag = vec4(base.rgb * (0.38 + 0.72 * d + 0.18 * fill) + vec3(0.12) * rim, base.a);
}
"""
    }
}
