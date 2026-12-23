package com.gamemodelstudio

import android.content.Context
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.view.MotionEvent
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

class ModelPreviewView(context: Context) : GLSurfaceView(context) {
    private val sceneRenderer = ModelPreviewRenderer()
    private var previousX = 0f
    private var previousY = 0f
    private var previousSpan = 0f
    private var previousMidX = 0f
    private var previousMidY = 0f

    init {
        setEGLContextClientVersion(2)
        setRenderer(sceneRenderer)
        renderMode = RENDERMODE_CONTINUOUSLY
        setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                    previousX = event.x
                    previousY = event.y
                    if (event.pointerCount >= 2) {
                        previousSpan = pointerSpan(event)
                        previousMidX = (event.getX(0) + event.getX(1)) * 0.5f
                        previousMidY = (event.getY(0) + event.getY(1)) * 0.5f
                    }
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (event.pointerCount >= 2) {
                        val span = pointerSpan(event)
                        val midX = (event.getX(0) + event.getX(1)) * 0.5f
                        val midY = (event.getY(0) + event.getY(1)) * 0.5f
                        if (previousSpan > 0f) {
                            val zoomFactor = previousSpan / max(span, 1f)
                            val panDx = midX - previousMidX
                            val panDy = midY - previousMidY
                            queueEvent {
                                sceneRenderer.zoom(zoomFactor)
                                sceneRenderer.pan(panDx, panDy)
                            }
                        }
                        previousSpan = span
                        previousMidX = midX
                        previousMidY = midY
                    } else {
                        val dx = event.x - previousX
                        val dy = event.y - previousY
                        queueEvent { sceneRenderer.drag(dx, dy) }
                        previousX = event.x
                        previousY = event.y
                    }
                    requestRender()
                    true
                }
                MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    previousSpan = 0f
                    true
                }
                else -> true
            }
        }
    }

    private fun pointerSpan(event: MotionEvent): Float {
        val dx = event.getX(0) - event.getX(1)
        val dy = event.getY(0) - event.getY(1)
        return kotlin.math.sqrt(dx * dx + dy * dy)
    }

    fun addPrimitive(shape: String) {
        queueEvent { sceneRenderer.addPrimitive(shape) }
        requestRender()
    }

    fun setTool(tool: String) {
        queueEvent { sceneRenderer.setTool(tool) }
    }

    fun selectObject(index: Int) {
        queueEvent { sceneRenderer.selectObject(index) }
    }
}

private data class SceneObject(
    val name: String,
    val vertices: FloatBuffer,
    val vertexCount: Int,
    val editableMesh: MeshData,
    var x: Float = 0f,
    var y: Float = 0f,
    var z: Float = 0f,
    var rotationX: Float = 0f,
    var rotationY: Float = 0f,
    var rotationZ: Float = 0f,
    var scale: Float = 1f
)

private class ModelPreviewRenderer : GLSurfaceView.Renderer {
    @Volatile private var angleX = 22f
    @Volatile private var angleY = -28f
    private var activeTool = "انتخاب"
    private var cameraDistance = 7f
    private var cameraPanX = 0f
    private var cameraPanY = 0f
    private val objects = mutableListOf<SceneObject>()
    private var selectedIndex = 0
    private val projection = FloatArray(16)
    private val view = FloatArray(16)
    private val model = FloatArray(16)
    private val vp = FloatArray(16)
    private val mvp = FloatArray(16)
    private var program = 0

    fun setTool(tool: String) {
        activeTool = tool
    }

    fun selectObject(index: Int) {
        if (index in objects.indices) selectedIndex = index
    }

    fun addPrimitive(shape: String) {
        val mesh = when (shape) {
            "Sphere" -> createSphere()
            "Cylinder" -> createCylinder()
            else -> createCube()
        }
        val index = objects.size
        objects.add(SceneObject(shape, mesh.first, mesh.second, MeshPrimitiveFactory.create(shape),
            x = ((index % 3) - 1) * 1.15f,
            z = -((index / 3) * 1.15f)))
        selectedIndex = objects.lastIndex
    }

    fun zoom(factor: Float) {
        cameraDistance = (cameraDistance * factor).coerceIn(2.5f, 24f)
    }

    fun pan(dx: Float, dy: Float) {
        cameraPanX -= dx * cameraDistance * 0.0015f
        cameraPanY += dy * cameraDistance * 0.0015f
    }

    fun drag(dx: Float, dy: Float) {
        val selected = objects.getOrNull(selectedIndex)
        when (activeTool) {
            "جابجایی" -> if (selected != null) {
                selected.x += dx * 0.008f
                selected.y -= dy * 0.008f
            }
            "چرخش" -> if (selected != null) {
                selected.rotationY += dx * 0.7f
                selected.rotationX += dy * 0.7f
            }
            "مقیاس" -> if (selected != null) {
                selected.scale = (selected.scale + (dx - dy) * 0.003f).coerceIn(0.15f, 4f)
            }
            else -> {
                angleY += dx * 0.45f
                angleX = (angleX + dy * 0.45f).coerceIn(-85f, 85f)
            }
        }
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.035f, 0.055f, 0.085f, 1f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        val vertexShader = """
            attribute vec3 aPosition;
            attribute vec3 aColor;
            uniform mat4 uMvp;
            varying vec3 vColor;
            void main() {
                gl_Position = uMvp * vec4(aPosition, 1.0);
                vColor = aColor;
            }
        """.trimIndent()
        val fragmentShader = """
            precision mediump float;
            varying vec3 vColor;
            void main() { gl_FragColor = vec4(vColor, 1.0); }
        """.trimIndent()
        program = linkProgram(
            compileShader(GLES20.GL_VERTEX_SHADER, vertexShader),
            compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentShader)
        )
        if (objects.isEmpty()) addPrimitive("Cube")
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        Matrix.perspectiveM(projection, 0, 45f, width.toFloat() / max(height, 1), 0.1f, 100f)
        updateCamera()
    }

    private fun updateCamera() {
        Matrix.setLookAtM(view, 0, cameraPanX, cameraPanY, cameraDistance, cameraPanX, cameraPanY, 0f, 0f, 1f, 0f)
    }

    override fun onDrawFrame(gl: GL10?) {
        updateCamera()
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        GLES20.glUseProgram(program)
        val position = GLES20.glGetAttribLocation(program, "aPosition")
        val color = GLES20.glGetAttribLocation(program, "aColor")
        val matrix = GLES20.glGetUniformLocation(program, "uMvp")
        Matrix.setIdentityM(vp, 0)
        val cameraRotation = FloatArray(16)
        Matrix.setIdentityM(cameraRotation, 0)
        Matrix.rotateM(cameraRotation, 0, angleY, 0f, 1f, 0f)
        Matrix.rotateM(cameraRotation, 0, angleX, 1f, 0f, 0f)
        Matrix.multiplyMM(vp, 0, view, 0, cameraRotation, 0)
        val projectionView = FloatArray(16)
        Matrix.multiplyMM(projectionView, 0, projection, 0, vp, 0)

        objects.forEach { item ->
            Matrix.setIdentityM(model, 0)
            Matrix.translateM(model, 0, item.x, item.y, item.z)
            Matrix.rotateM(model, 0, item.rotationY, 0f, 1f, 0f)
            Matrix.rotateM(model, 0, item.rotationX, 1f, 0f, 0f)
            Matrix.rotateM(model, 0, item.rotationZ, 0f, 0f, 1f)
            Matrix.scaleM(model, 0, item.scale, item.scale, item.scale)
            Matrix.multiplyMM(mvp, 0, projectionView, 0, model, 0)

            item.vertices.position(0)
            GLES20.glEnableVertexAttribArray(position)
            GLES20.glVertexAttribPointer(position, 3, GLES20.GL_FLOAT, false, 24, item.vertices)
            item.vertices.position(3)
            GLES20.glEnableVertexAttribArray(color)
            GLES20.glVertexAttribPointer(color, 3, GLES20.GL_FLOAT, false, 24, item.vertices)
            GLES20.glUniformMatrix4fv(matrix, 1, false, mvp, 0)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, item.vertexCount)
        }
        GLES20.glDisableVertexAttribArray(position)
        GLES20.glDisableVertexAttribArray(color)
    }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        check(status[0] == GLES20.GL_TRUE) { GLES20.glGetShaderInfoLog(shader) }
        return shader
    }

    private fun linkProgram(vertex: Int, fragment: Int): Int {
        val result = GLES20.glCreateProgram()
        GLES20.glAttachShader(result, vertex)
        GLES20.glAttachShader(result, fragment)
        GLES20.glLinkProgram(result)
        val status = IntArray(1)
        GLES20.glGetProgramiv(result, GLES20.GL_LINK_STATUS, status, 0)
        check(status[0] == GLES20.GL_TRUE) { GLES20.glGetProgramInfoLog(result) }
        return result
    }

    private fun packTriangles(triangles: List<FloatArray>, faceColors: List<FloatArray>): Pair<FloatBuffer, Int> {
        val data = FloatArray(triangles.size * 3 * 6)
        var offset = 0
        triangles.forEachIndexed { index, triangle ->
            val c = faceColors[index]
            for (vertex in 0 until 3) {
                val p = vertex * 3
                data[offset++] = triangle[p]
                data[offset++] = triangle[p + 1]
                data[offset++] = triangle[p + 2]
                data[offset++] = c[0]
                data[offset++] = c[1]
                data[offset++] = c[2]
            }
        }
        val buffer = ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder())
            .asFloatBuffer().apply { put(data); position(0) }
        return buffer to triangles.size * 3
    }

    private fun createCube(): Pair<FloatBuffer, Int> {
        val faces = listOf(
            floatArrayOf(-1f,-1f,1f, 1f,-1f,1f, 1f,1f,1f, -1f,-1f,1f, 1f,1f,1f, -1f,1f,1f),
            floatArrayOf(1f,-1f,-1f, -1f,-1f,-1f, -1f,1f,-1f, 1f,-1f,-1f, -1f,1f,-1f, 1f,1f,-1f),
            floatArrayOf(-1f,1f,1f, 1f,1f,1f, 1f,1f,-1f, -1f,1f,1f, 1f,1f,-1f, -1f,1f,-1f),
            floatArrayOf(-1f,-1f,-1f, 1f,-1f,-1f, 1f,-1f,1f, -1f,-1f,-1f, 1f,-1f,1f, -1f,-1f,1f),
            floatArrayOf(1f,-1f,1f, 1f,-1f,-1f, 1f,1f,-1f, 1f,-1f,1f, 1f,1f,-1f, 1f,1f,1f),
            floatArrayOf(-1f,-1f,-1f, -1f,-1f,1f, -1f,1f,1f, -1f,-1f,-1f, -1f,1f,1f, -1f,1f,-1f)
        )
        val colors = listOf(
            floatArrayOf(.20f,.82f,.75f), floatArrayOf(.12f,.52f,.58f),
            floatArrayOf(.28f,.90f,.80f), floatArrayOf(.10f,.42f,.48f),
            floatArrayOf(.18f,.68f,.72f), floatArrayOf(.34f,.76f,.86f)
        )
        val triangles = mutableListOf<FloatArray>()
        val faceColors = mutableListOf<FloatArray>()
        faces.forEachIndexed { index, face ->
            for (t in 0 until 2) {
                val start = t * 9
                triangles.add(face.copyOfRange(start, start + 9))
                faceColors.add(colors[index])
            }
        }
        return packTriangles(triangles, faceColors)
    }

    private fun createSphere(): Pair<FloatBuffer, Int> {
        val triangles = mutableListOf<FloatArray>()
        val colors = mutableListOf<FloatArray>()
        val stacks = 14
        val slices = 20
        for (i in 0 until stacks) {
            val phi0 = Math.PI * i / stacks
            val phi1 = Math.PI * (i + 1) / stacks
            for (j in 0 until slices) {
                val theta0 = 2.0 * Math.PI * j / slices
                val theta1 = 2.0 * Math.PI * (j + 1) / slices
                fun point(phi: Double, theta: Double) = floatArrayOf(
                    (sin(phi) * cos(theta)).toFloat(),
                    cos(phi).toFloat(),
                    (sin(phi) * sin(theta)).toFloat()
                )
                val a = point(phi0, theta0); val b = point(phi1, theta0)
                val c = point(phi1, theta1); val d = point(phi0, theta1)
                triangles.add(floatArrayOf(a[0],a[1],a[2], b[0],b[1],b[2], c[0],c[1],c[2]))
                triangles.add(floatArrayOf(a[0],a[1],a[2], c[0],c[1],c[2], d[0],d[1],d[2]))
                val shade = if ((i + j) % 2 == 0) .82f else .68f
                repeat(2) { colors.add(floatArrayOf(.18f * shade,.78f * shade,.72f * shade)) }
            }
        }
        return packTriangles(triangles, colors)
    }

    private fun createCylinder(): Pair<FloatBuffer, Int> {
        val triangles = mutableListOf<FloatArray>()
        val colors = mutableListOf<FloatArray>()
        val segments = 32
        for (i in 0 until segments) {
            val a = 2.0 * Math.PI * i / segments
            val b = 2.0 * Math.PI * (i + 1) / segments
            val x0 = cos(a).toFloat(); val z0 = sin(a).toFloat()
            val x1 = cos(b).toFloat(); val z1 = sin(b).toFloat()
            triangles.add(floatArrayOf(x0,-1f,z0, x1,-1f,z1, x1,1f,z1))
            triangles.add(floatArrayOf(x0,-1f,z0, x1,1f,z1, x0,1f,z0))
            triangles.add(floatArrayOf(0f,1f,0f, x0,1f,z0, x1,1f,z1))
            triangles.add(floatArrayOf(0f,-1f,0f, x1,-1f,z1, x0,-1f,z0))
            colors.add(floatArrayOf(.16f,.72f,.68f))
            colors.add(floatArrayOf(.12f,.58f,.62f))
            colors.add(floatArrayOf(.30f,.88f,.78f))
            colors.add(floatArrayOf(.10f,.45f,.52f))
        }
        return packTriangles(triangles, colors)
    }
}
