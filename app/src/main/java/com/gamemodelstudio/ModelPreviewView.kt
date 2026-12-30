package com.gamemodelstudio

import android.content.Context
import android.graphics.BitmapFactory
import android.opengl.GLES20
import android.opengl.GLUtils
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.view.MotionEvent
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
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
    private var downX = 0f
    private var downY = 0f
    var onElementPicked: ((String) -> Unit)? = null
    var onSelectionCountChanged: ((Int) -> Unit)? = null
    var onSelectedObjectsChanged: ((List<Int>) -> Unit)? = null
    var onTextureMappingChanged: ((Float, Boolean) -> Unit)? = null
    var onMeshOperationResult: ((String) -> Unit)? = null
    var onUvSnapshotChanged: ((Int?, List<MeshCornerUv>) -> Unit)? = null

    init {
        setEGLContextClientVersion(2)
        setRenderer(sceneRenderer)
        renderMode = RENDERMODE_CONTINUOUSLY
        setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                    if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                        queueEvent { sceneRenderer.beginTransform() }
                    } else {
                        queueEvent { sceneRenderer.endTransform() }
                    }
                    previousX = event.x
                    previousY = event.y
                    downX = event.x
                    downY = event.y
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
                MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> {
                    queueEvent { sceneRenderer.endTransform() }
                    previousSpan = 0f
                    true
                }
                MotionEvent.ACTION_UP -> {
                    queueEvent { sceneRenderer.endTransform() }
                    previousSpan = 0f
                    if (kotlin.math.hypot(event.x - downX, event.y - downY) < 14f && event.pointerCount == 1) {
                        val px = event.x
                        val py = event.y
                        queueEvent {
                            val picked = sceneRenderer.pickElement(px, py, width.toFloat(), height.toFloat())
                            val count = sceneRenderer.selectedObjectCount()
                            val selected = sceneRenderer.selectedObjectIndices()
                            val mapping = sceneRenderer.selectedTextureMapping()
                            val uvSnapshot = sceneRenderer.selectedUvSnapshot()
                            post {
                                onElementPicked?.invoke(picked)
                                onSelectionCountChanged?.invoke(count)
                                onSelectedObjectsChanged?.invoke(selected)
                                onTextureMappingChanged?.invoke(mapping.first, mapping.second)
                                onUvSnapshotChanged?.invoke(uvSnapshot.first, uvSnapshot.second)
                            }
                        }
                    }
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

    fun setTextureMapping(scale: Float, flipV: Boolean) {
        queueEvent { sceneRenderer.setTextureMapping(scale, flipV) }
        requestRender()
    }

    fun setSelectedTexture(encodedImage: String?, callback: (String) -> Unit = {}) {
        queueEvent {
            val result = sceneRenderer.setSelectedTexture(encodedImage)
            post { callback(result) }
        }
        requestRender()
    }

    fun setSelectedMaterial(preset: String) {
        queueEvent { sceneRenderer.setSelectedMaterial(preset) }
        requestRender()
    }

    fun transformSelectedFaceUvs(scale: Float, offsetU: Float, offsetV: Float) {
        queueEvent {
            val result = sceneRenderer.transformSelectedFaceUvs(scale, offsetU, offsetV)
            val snapshot = sceneRenderer.selectedUvSnapshot()
            post {
                onMeshOperationResult?.invoke(result)
                onUvSnapshotChanged?.invoke(snapshot.first, snapshot.second)
            }
        }
        requestRender()
    }

    fun rotateSelectedFaceUvs(degrees: Float) {
        queueEvent {
            val result = sceneRenderer.rotateSelectedFaceUvs(degrees)
            val snapshot = sceneRenderer.selectedUvSnapshot()
            post {
                onMeshOperationResult?.invoke(result)
                onUvSnapshotChanged?.invoke(snapshot.first, snapshot.second)
            }
        }
        requestRender()
    }

    fun packSelectedObjectUvs(padding: Float = 0.004f) {
        queueEvent {
            val result = sceneRenderer.packSelectedObjectUvs(padding)
            val snapshot = sceneRenderer.selectedUvSnapshot()
            post {
                onMeshOperationResult?.invoke(result)
                onUvSnapshotChanged?.invoke(snapshot.first, snapshot.second)
            }
        }
        requestRender()
    }

    fun beginUvCornerDrag() {
        queueEvent { sceneRenderer.beginUvCornerDrag() }
    }

    fun setSelectedFaceCornerUv(faceId: Int, vertexId: Int, u: Float, v: Float) {
        queueEvent {
            val result = sceneRenderer.setFaceCornerUv(faceId, vertexId, u, v)
            val snapshot = sceneRenderer.selectedUvSnapshot()
            post {
                if (result.isNotEmpty()) onMeshOperationResult?.invoke(result)
                onUvSnapshotChanged?.invoke(snapshot.first, snapshot.second)
            }
        }
        requestRender()
    }

    fun translateSelectedFaceUvs(faceId: Int, deltaU: Float, deltaV: Float) =
        translateSelectedUvIslands(setOf(faceId), deltaU, deltaV)

    fun translateSelectedUvIslands(faceIds: Set<Int>, deltaU: Float, deltaV: Float) {
        val stableIds = faceIds.toSet()
        queueEvent {
            val result = sceneRenderer.translateFaceIslandsUvs(stableIds, deltaU, deltaV)
            val snapshot = sceneRenderer.selectedUvSnapshot()
            post {
                if (result.isNotEmpty()) onMeshOperationResult?.invoke(result)
                onUvSnapshotChanged?.invoke(snapshot.first, snapshot.second)
            }
        }
        requestRender()
    }

    fun endUvCornerDrag() {
        queueEvent { sceneRenderer.endUvCornerDrag() }
    }

    fun generatePlanarUvs() {
        queueEvent {
            val result = sceneRenderer.generatePlanarUvs()
            post { onMeshOperationResult?.invoke(result) }
        }
        requestRender()
    }

    fun exportProject(callback: (ProjectDocument) -> Unit) {
        queueEvent {
            val document = sceneRenderer.toProjectDocument()
            post { callback(document) }
        }
    }

    fun loadProject(document: ProjectDocument, callback: (List<String>, Int) -> Unit) {
        queueEvent {
            sceneRenderer.loadProject(document)
            val names = sceneRenderer.projectObjectNames()
            val index = sceneRenderer.projectSelectedIndex()
            post { callback(names, index) }
        }
        requestRender()
    }

    fun selectObject(index: Int) {
        queueEvent {
            sceneRenderer.selectObject(index)
            post {
                onSelectionCountChanged?.invoke(sceneRenderer.selectedObjectCount())
                onSelectedObjectsChanged?.invoke(sceneRenderer.selectedObjectIndices())
            }
        }
    }

    fun setMultiSelectEnabled(enabled: Boolean) {
        queueEvent {
            sceneRenderer.setMultiSelectEnabled(enabled)
            post {
                onSelectionCountChanged?.invoke(sceneRenderer.selectedObjectCount())
                onSelectedObjectsChanged?.invoke(sceneRenderer.selectedObjectIndices())
            }
        }
    }

    fun toggleObjectSelection(index: Int) {
        queueEvent {
            sceneRenderer.toggleObjectSelection(index)
            post {
                onSelectionCountChanged?.invoke(sceneRenderer.selectedObjectCount())
                onSelectedObjectsChanged?.invoke(sceneRenderer.selectedObjectIndices())
            }
        }
        requestRender()
    }

    fun setSelectionMode(mode: String) {
        queueEvent { sceneRenderer.setSelectionMode(mode) }
    }

    fun setMultiElementSelectEnabled(enabled: Boolean) {
        queueEvent { sceneRenderer.setMultiElementSelectEnabled(enabled) }
    }

    fun mergeSelectedVertices() {
        queueEvent {
            val success = sceneRenderer.mergeSelectedVertices()
            post { onMeshOperationResult?.invoke(if (success) "رأس‌های انتخاب‌شده ادغام شدند" else "حداقل دو رأس متصل را انتخاب کنید") }
        }
        requestRender()
    }

    fun deleteSelectedFaces() {
        queueEvent {
            val success = sceneRenderer.deleteSelectedFaces()
            post { onMeshOperationResult?.invoke(if (success) "وجه‌های انتخاب‌شده حذف شدند" else "ابتدا یک یا چند وجه انتخاب کنید") }
        }
        requestRender()
    }

    fun deleteSelectedVertices() {
        queueEvent {
            val success = sceneRenderer.deleteSelectedVertices()
            post { onMeshOperationResult?.invoke(if (success) "رأس‌ها و وجه‌های وابسته حذف شدند" else "ابتدا یک یا چند رأس انتخاب کنید") }
        }
        requestRender()
    }

    fun undoTransform() {
        queueEvent { sceneRenderer.undoTransform() }
        requestRender()
    }

    fun redoTransform() {
        queueEvent { sceneRenderer.redoTransform() }
        requestRender()
    }

    fun setCameraPreset(preset: String) {
        queueEvent { sceneRenderer.setCameraPreset(preset) }
        requestRender()
    }

    fun extrudeSelectedFace(distance: Float = 0.35f) {
        queueEvent {
            val success = sceneRenderer.extrudeSelectedFace(distance)
            post { onMeshOperationResult?.invoke(if (success) "Extrude با موفقیت انجام شد" else "برای Extrude ابتدا یک وجه انتخاب کنید") }
        }
        requestRender()
    }

    fun insetSelectedFace(amount: Float = 0.18f) {
        queueEvent {
            val success = sceneRenderer.insetSelectedFace(amount)
            post { onMeshOperationResult?.invoke(if (success) "Inset با موفقیت انجام شد" else "برای Inset ابتدا یک وجه انتخاب کنید") }
        }
        requestRender()
    }

    fun bevelSelectedEdge(amount: Float = 0.15f) {
        queueEvent {
            val success = sceneRenderer.bevelSelectedEdge(amount)
            post { onMeshOperationResult?.invoke(if (success) "Bevel با موفقیت انجام شد" else "برای Bevel یک یال مشترک میان دو وجه انتخاب کنید") }
        }
        requestRender()
    }

    fun mergeSelectedVertexWithNearest() {
        queueEvent {
            val success = sceneRenderer.mergeSelectedVertexWithNearest()
            post { onMeshOperationResult?.invoke(if (success) "Merge رأس‌ها انجام شد" else "برای Merge ابتدا یک رأس انتخاب کنید") }
        }
        requestRender()
    }

    fun undoGeometry() {
        queueEvent { sceneRenderer.undoGeometry() }
        requestRender()
    }

    fun redoGeometry() {
        queueEvent { sceneRenderer.redoGeometry() }
        requestRender()
    }
}

private data class SceneObject(
    val name: String,
    var vertices: FloatBuffer,
    var vertexCount: Int,
    var editableMesh: MeshData,
    var x: Float = 0f,
    var y: Float = 0f,
    var z: Float = 0f,
    var rotationX: Float = 0f,
    var rotationY: Float = 0f,
    var rotationZ: Float = 0f,
    var scaleX: Float = 1f,
    var scaleY: Float = 1f,
    var scaleZ: Float = 1f,
    var colorR: Float = 0.20f,
    var colorG: Float = 0.78f,
    var colorB: Float = 0.70f,
    var colorA: Float = 1f,
    var metallic: Float = 0f,
    var roughness: Float = 0.82f,
    var textureData: String? = null,
    var textureScale: Float = 1f,
    var textureFlipV: Boolean = false,
    var textureId: Int = 0,
    var textureVertices: FloatBuffer? = null,
    var textureVertexCount: Int = 0
)

private data class ObjectTransform(
    val x: Float, val y: Float, val z: Float,
    val rotationX: Float, val rotationY: Float, val rotationZ: Float,
    val scaleX: Float, val scaleY: Float, val scaleZ: Float
)

private class ModelPreviewRenderer : GLSurfaceView.Renderer {
    private val undoHistory = mutableListOf<List<ObjectTransform>>()
    private val redoHistory = mutableListOf<List<ObjectTransform>>()
    private var gestureStart: List<ObjectTransform>? = null
    private val historyLimit = 50
    private val geometryUndo = mutableListOf<List<MeshData>>()
    private val geometryRedo = mutableListOf<List<MeshData>>()
    private var multiElementSelectEnabled = false
    private val selectedVertexIds = linkedSetOf<Int>()
    private val selectedEdges = linkedSetOf<MeshEdge>()
    private val selectedFaceIds = linkedSetOf<Int>()
    @Volatile private var angleX = 22f
    @Volatile private var angleY = -28f
    private var activeTool = "انتخاب"
    private var selectionMode = "Object"
    private var cameraDistance = 7f
    private var cameraPanX = 0f
    private var cameraPanY = 0f
    private val objects = mutableListOf<SceneObject>()
    private var selectedIndex = 0
    private val selectedObjectIndices = linkedSetOf<Int>()
    private var multiSelectEnabled = false
    private val projection = FloatArray(16)
    private val view = FloatArray(16)
    private val model = FloatArray(16)
    private val vp = FloatArray(16)
    private val mvp = FloatArray(16)
    private var program = 0
    private var textureProgram = 0

    fun setTool(tool: String) {
        endTransform()
        activeTool = tool
    }

    fun setCameraPreset(preset: String) {
        cameraPanX = 0f
        cameraPanY = 0f
        cameraDistance = 7f
        when (preset) {
            "Front" -> { angleX = 0f; angleY = 0f }
            "Back" -> { angleX = 0f; angleY = 180f }
            "Left" -> { angleX = 0f; angleY = -90f }
            "Right" -> { angleX = 0f; angleY = 90f }
            "Top" -> { angleX = 89f; angleY = 0f }
            else -> { angleX = 22f; angleY = -28f }
        }
    }

    private fun isTransformTool(): Boolean =
        activeTool.startsWith("جابجایی") || activeTool.startsWith("چرخش") || activeTool.startsWith("مقیاس")

    private fun captureTransforms(): List<ObjectTransform> = objects.map { item ->
        ObjectTransform(item.x, item.y, item.z, item.rotationX, item.rotationY, item.rotationZ,
            item.scaleX, item.scaleY, item.scaleZ)
    }

    private fun restoreTransforms(snapshot: List<ObjectTransform>) {
        snapshot.forEachIndexed { index, state ->
            val item = objects.getOrNull(index) ?: return@forEachIndexed
            item.x = state.x; item.y = state.y; item.z = state.z
            item.rotationX = state.rotationX; item.rotationY = state.rotationY; item.rotationZ = state.rotationZ
            item.scaleX = state.scaleX; item.scaleY = state.scaleY; item.scaleZ = state.scaleZ
        }
    }

    fun beginTransform() {
        gestureStart = if (isTransformTool() && objects.isNotEmpty()) captureTransforms() else null
    }

    fun endTransform() {
        val before = gestureStart ?: return
        gestureStart = null
        val after = captureTransforms()
        if (before != after) {
            undoHistory.add(before)
            if (undoHistory.size > historyLimit) undoHistory.removeAt(0)
            redoHistory.clear()
        }
    }

    fun undoTransform() {
        endTransform()
        val previous = undoHistory.removeLastOrNull() ?: return
        redoHistory.add(captureTransforms())
        restoreTransforms(previous)
    }

    fun redoTransform() {
        endTransform()
        val next = redoHistory.removeLastOrNull() ?: return
        undoHistory.add(captureTransforms())
        restoreTransforms(next)
    }

    private fun saveGeometryUndo() {
        geometryUndo.add(objects.map { it.editableMesh })
        if (geometryUndo.size > historyLimit) geometryUndo.removeAt(0)
        geometryRedo.clear()
    }

    fun undoGeometry() {
        val previous = geometryUndo.removeLastOrNull() ?: return
        geometryRedo.add(objects.map { it.editableMesh })
        objects.forEachIndexed { index, item ->
            previous.getOrNull(index)?.let { mesh -> item.editableMesh = mesh; rebuildRenderMesh(item) }
        }
        clearElementSelection()
    }

    fun redoGeometry() {
        val next = geometryRedo.removeLastOrNull() ?: return
        geometryUndo.add(objects.map { it.editableMesh })
        objects.forEachIndexed { index, item ->
            next.getOrNull(index)?.let { mesh -> item.editableMesh = mesh; rebuildRenderMesh(item) }
        }
        clearElementSelection()
    }

    private fun rebuildRenderMesh(item: SceneObject) {
        val triangles = mutableListOf<FloatArray>()
        val colors = mutableListOf<FloatArray>()
        val texturedVertices = mutableListOf<Float>()
        val byId = item.editableMesh.vertices.associateBy { it.id }
        val palette = listOf(
            floatArrayOf(.82f,1.05f,1.07f), floatArrayOf(.60f,.67f,.83f),
            floatArrayOf(1.12f,1.15f,1.14f), floatArrayOf(.52f,.54f,.69f),
            floatArrayOf(.90f,.87f,1.03f), floatArrayOf(1.10f,.97f,1.12f)
        )
        item.editableMesh.faces.forEachIndexed { index, face ->
            val points = face.vertexIds.map { byId.getValue(it).position }
            val tint = palette[index % palette.size]
            val shade = floatArrayOf(
                (item.colorR * tint[0]).coerceIn(0f, 1f),
                (item.colorG * tint[1]).coerceIn(0f, 1f),
                (item.colorB * tint[2]).coerceIn(0f, 1f)
            )
            val faceUvs = item.editableMesh.cornerUvs.filter { it.faceId == face.id }
                .associate { it.vertexId to (it.u to it.v) }
            val idByPosition = face.vertexIds.mapNotNull { id -> byId[id]?.position?.let { it to id } }.toMap()
            MeshTriangulator.triangulate(face, byId).forEach { triangle ->
                val points = listOf(triangle.a, triangle.b, triangle.c)
                val a = triangle.a; val b = triangle.b; val c = triangle.c
                triangles.add(floatArrayOf(a.x,a.y,a.z, b.x,b.y,b.z, c.x,c.y,c.z))
                colors.add(shade)
                points.forEach { point ->
                    val uv = idByPosition[point]?.let { faceUvs[it] }
                    texturedVertices.add(point.x); texturedVertices.add(point.y); texturedVertices.add(point.z)
                    val rawU = uv?.first ?: 0f
                    val rawV = uv?.second ?: 0f
                    val mappedU = (0.5f + (rawU - 0.5f) * item.textureScale)
                    val mappedV = if (item.textureFlipV) 1f - rawV else rawV
                    texturedVertices.add(mappedU); texturedVertices.add(mappedV)
                }
            }
        }
        val packed = packTriangles(triangles, colors)
        item.vertices = packed.first
        item.vertexCount = packed.second
        item.textureVertices = if (item.editableMesh.cornerUvs.isNotEmpty()) {
            ByteBuffer.allocateDirect(texturedVertices.size * 4).order(ByteOrder.nativeOrder())
                .asFloatBuffer().apply { put(texturedVertices.toFloatArray()); position(0) }
        } else null
        item.textureVertexCount = if (item.textureVertices != null) texturedVertices.size / 5 else 0
    }

    fun extrudeSelectedFace(distance: Float): Boolean {
        val item = objects.getOrNull(selectedIndex) ?: return false
        val faceId = selectedFaceId ?: return false
        val edited = runCatching { MeshOperations.extrudeFace(item.editableMesh, faceId, distance) }.getOrNull() ?: return false
        saveGeometryUndo(); item.editableMesh = edited; rebuildRenderMesh(item); clearElementSelection()
        return true
    }

    fun insetSelectedFace(amount: Float): Boolean {
        val item = objects.getOrNull(selectedIndex) ?: return false
        val faceId = selectedFaceId ?: return false
        val edited = runCatching { MeshOperations.insetFace(item.editableMesh, faceId, amount) }.getOrNull() ?: return false
        saveGeometryUndo(); item.editableMesh = edited; rebuildRenderMesh(item); clearElementSelection()
        return true
    }

    fun bevelSelectedEdge(amount: Float): Boolean {
        val item = objects.getOrNull(selectedIndex) ?: return false
        val edge = selectedEdge ?: return false
        val edited = runCatching { MeshOperations.bevelEdge(item.editableMesh, edge, amount) }.getOrNull() ?: return false
        saveGeometryUndo(); item.editableMesh = edited; rebuildRenderMesh(item); clearElementSelection()
        return true
    }

    fun mergeSelectedVertexWithNearest(): Boolean {
        val item = objects.getOrNull(selectedIndex) ?: return false
        val vertexId = selectedVertexId ?: return false
        val byId = item.editableMesh.vertices.associateBy { it.id }
        val source = byId[vertexId] ?: return false
        val candidates = MeshTopology(item.editableMesh).vertexNeighbors[vertexId].orEmpty()
            .mapNotNull { byId[it] }
        val nearest = candidates.minByOrNull { vertex ->
            val dx = vertex.position.x - source.position.x
            val dy = vertex.position.y - source.position.y
            val dz = vertex.position.z - source.position.z
            dx * dx + dy * dy + dz * dz
        } ?: return false
        val edited = runCatching { MeshOperations.mergeVertices(item.editableMesh, setOf(vertexId, nearest.id)) }.getOrNull() ?: return false
        saveGeometryUndo(); item.editableMesh = edited; rebuildRenderMesh(item); clearElementSelection()
        return true
    }

    fun setSelectionMode(mode: String) {
        selectionMode = mode
        clearElementSelection()
    }

    fun setMultiElementSelectEnabled(enabled: Boolean) {
        multiElementSelectEnabled = enabled
        clearElementSelection()
    }

    fun mergeSelectedVertices(): Boolean {
        val item = objects.getOrNull(selectedIndex) ?: return false
        if (selectedVertexIds.size < 2) return false
        val edited = runCatching { MeshOperations.mergeVertices(item.editableMesh, selectedVertexIds.toSet()) }.getOrNull() ?: return false
        saveGeometryUndo()
        item.editableMesh = edited
        rebuildRenderMesh(item)
        clearElementSelection()
        return true
    }

    fun deleteSelectedFaces(): Boolean {
        val item = objects.getOrNull(selectedIndex) ?: return false
        if (selectedFaceIds.isEmpty()) return false
        val edited = runCatching { MeshOperations.deleteFaces(item.editableMesh, selectedFaceIds.toSet()) }.getOrNull() ?: return false
        saveGeometryUndo()
        item.editableMesh = edited
        rebuildRenderMesh(item)
        clearElementSelection()
        return true
    }

    fun deleteSelectedVertices(): Boolean {
        val item = objects.getOrNull(selectedIndex) ?: return false
        if (selectedVertexIds.isEmpty()) return false
        val edited = runCatching { MeshOperations.deleteVertices(item.editableMesh, selectedVertexIds.toSet()) }.getOrNull() ?: return false
        saveGeometryUndo()
        item.editableMesh = edited
        rebuildRenderMesh(item)
        clearElementSelection()
        return true
    }

    fun setMultiSelectEnabled(enabled: Boolean) {
        endTransform()
        multiSelectEnabled = enabled
        selectedObjectIndices.clear()
        if (selectedIndex in objects.indices) selectedObjectIndices.add(selectedIndex)
    }

    fun selectedObjectCount(): Int = selectedObjectIndices.size

    fun selectedObjectIndices(): List<Int> = selectedObjectIndices.toList()

    fun toggleObjectSelection(index: Int) {
        if (index !in objects.indices) return
        if (!multiSelectEnabled) {
            selectObject(index)
            return
        }
        if (index in selectedObjectIndices) {
            if (selectedObjectIndices.size > 1) {
                selectedObjectIndices.remove(index)
                if (selectedIndex == index) selectedIndex = selectedObjectIndices.first()
            }
        } else {
            selectedObjectIndices.add(index)
            selectedIndex = index
        }
        clearElementSelection()
    }

    private fun clearElementSelection() {
        selectedElementMode = "Object"
        selectedVertexId = null
        selectedEdge = null
        selectedFaceId = null
        selectedVertexIds.clear()
        selectedEdges.clear()
        selectedFaceIds.clear()
    }

    fun selectObject(index: Int) {
        if (index in objects.indices) {
            selectedIndex = index
            selectedObjectIndices.clear()
            selectedObjectIndices.add(index)
            clearElementSelection()
        }
    }

    fun generatePlanarUvs(): String {
        val item = objects.getOrNull(selectedIndex) ?: return "ابتدا یک شیء انتخاب کنید"
        val generated = runCatching { MeshOperations.generatePlanarUvs(item.editableMesh) }
            .getOrElse { return "ساخت UV ناموفق بود: ${it.message ?: "خطای هندسه"}" }
        saveGeometryUndo()
        item.editableMesh = generated
        return "UV خودکار برای ${generated.cornerUvs.size} گوشه از ${generated.faces.size} وجه ساخته شد"
    }

    fun transformSelectedFaceUvs(scale: Float, offsetU: Float, offsetV: Float): String {
        val item = objects.getOrNull(selectedIndex) ?: return "ابتدا یک شیء انتخاب کنید"
        val faceId = selectedFaceId ?: return "ابتدا حالت انتخاب وجه را فعال و یک وجه را انتخاب کنید"
        val edited = runCatching {
            UvEditing.transformFace(item.editableMesh, faceId, scale, offsetU, offsetV)
        }.getOrElse { return "ویرایش UV ناموفق بود: ${it.message ?: "مختصات نامعتبر"}" }
        saveGeometryUndo()
        item.editableMesh = edited
        rebuildRenderMesh(item)
        return "مختصات UV وجه $faceId به‌روزرسانی شد."
    }

    fun rotateSelectedFaceUvs(degrees: Float): String {
        val item = objects.getOrNull(selectedIndex) ?: return "ابتدا یک شیء انتخاب کنید"
        val faceId = selectedFaceId ?: return "ابتدا حالت انتخاب وجه را فعال و یک وجه را انتخاب کنید"
        val edited = runCatching {
            UvEditing.rotateFace(item.editableMesh, faceId, degrees)
        }.getOrElse { return "چرخش UV ناموفق بود: ${it.message ?: "زاویه نامعتبر"}" }
        saveGeometryUndo()
        item.editableMesh = edited
        rebuildRenderMesh(item)
        return "جزیره UV وجه $faceId به اندازه ${"%.1f".format(degrees)} درجه چرخانده شد."
    }

    fun packSelectedObjectUvs(padding: Float): String {
        val item = objects.getOrNull(selectedIndex) ?: return "ابتدا یک شیء انتخاب کنید"
        val edited = runCatching { UvEditing.packIslands(item.editableMesh) }
            .getOrElse { return "چیدمان UV ناموفق بود: ${it.message ?: "خطای بسته‌بندی"}" }
        saveGeometryUndo()
        item.editableMesh = edited
        rebuildRenderMesh(item)
        return "جزیره‌های UV شیء در فضای ۰ تا ۱ مرتب شدند."
    }

    private var uvCornerDragSnapshotSaved = false

    fun beginUvCornerDrag() {
        uvCornerDragSnapshotSaved = false
    }

    fun endUvCornerDrag() {
        uvCornerDragSnapshotSaved = false
    }

    fun translateFaceUvs(faceId: Int, deltaU: Float, deltaV: Float): String =
        translateFaceIslandsUvs(setOf(faceId), deltaU, deltaV)

    fun translateFaceIslandsUvs(faceIds: Set<Int>, deltaU: Float, deltaV: Float): String {
        val item = objects.getOrNull(selectedIndex) ?: return "ابتدا یک شیء انتخاب کنید"
        val edited = runCatching {
            UvEditing.translateFaces(item.editableMesh, faceIds, deltaU, deltaV)
        }.getOrElse { return "جابه‌جایی جزیره‌های UV ناموفق بود: ${it.message ?: "مختصات نامعتبر"}" }
        if (!uvCornerDragSnapshotSaved) {
            saveGeometryUndo()
            uvCornerDragSnapshotSaved = true
        }
        item.editableMesh = edited
        rebuildRenderMesh(item)
        return ""
    }

    fun setFaceCornerUv(faceId: Int, vertexId: Int, u: Float, v: Float): String {
        val item = objects.getOrNull(selectedIndex) ?: return "ابتدا یک شیء انتخاب کنید"
        if (selectedFaceId != faceId) return "وجه انتخاب‌شده تغییر کرده است"
        val edited = runCatching {
            UvEditing.setCorner(item.editableMesh, faceId, vertexId, u, v)
        }.getOrElse { return "ویرایش گوشه UV ناموفق بود: ${it.message ?: "مختصات نامعتبر"}" }
        if (!uvCornerDragSnapshotSaved) {
            saveGeometryUndo()
            uvCornerDragSnapshotSaved = true
        }
        item.editableMesh = edited
        rebuildRenderMesh(item)
        return ""
    }

    fun selectedUvSnapshot(): Pair<Int?, List<MeshCornerUv>> {
        val item = objects.getOrNull(selectedIndex) ?: return null to emptyList()
        return selectedFaceId to item.editableMesh.cornerUvs.toList()
    }

    fun selectedTextureMapping(): Pair<Float, Boolean> {
        val item = objects.getOrNull(selectedIndex) ?: return 1f to false
        return item.textureScale to item.textureFlipV
    }

    fun setTextureMapping(scale: Float, flipV: Boolean) {
        val item = objects.getOrNull(selectedIndex) ?: return
        item.textureScale = scale.coerceIn(0.1f, 8f)
        item.textureFlipV = flipV
        rebuildRenderMesh(item)
    }

    fun setSelectedTexture(encodedImage: String?): String {
        val item = objects.getOrNull(selectedIndex) ?: return "ابتدا یک شیء انتخاب کنید"
        if (encodedImage == null) {
            if (item.textureId != 0) GLES20.glDeleteTextures(1, intArrayOf(item.textureId), 0)
            item.textureId = 0
            item.textureData = null
            item.textureVertices = null
            item.textureVertexCount = 0
            rebuildRenderMesh(item)
            return "بافت شیء انتخاب‌شده پاک شد."
        }

        val newTextureId = runCatching { uploadTexture(encodedImage) }
            .getOrElse { return "بارگذاری بافت ناموفق بود: ${it.message ?: "خطای تصویر یا OpenGL"}" }
        val updatedMesh = runCatching {
            if (item.editableMesh.cornerUvs.isEmpty()) MeshOperations.generatePlanarUvs(item.editableMesh)
            else item.editableMesh
        }.getOrElse {
            GLES20.glDeleteTextures(1, intArrayOf(newTextureId), 0)
            return "ساخت مختصات UV ناموفق بود: ${it.message ?: "خطای هندسه"}"
        }

        val previousTextureId = item.textureId
        item.editableMesh = updatedMesh
        runCatching { rebuildRenderMesh(item) }.onFailure {
            GLES20.glDeleteTextures(1, intArrayOf(newTextureId), 0)
            return "آماده‌سازی مدل برای بافت ناموفق بود: ${it.message ?: "خطای هندسه"}"
        }
        item.textureData = encodedImage
        item.textureId = newTextureId
        if (previousTextureId != 0) GLES20.glDeleteTextures(1, intArrayOf(previousTextureId), 0)
        return "تصویر بافت با موفقیت روی شیء اعمال شد."
    }

    private fun uploadTexture(encoded: String): Int {
        val bytes = Base64.getDecoder().decode(encoded)
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: throw IllegalArgumentException("Invalid texture image")
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        check(ids[0] != 0) { "OpenGL texture allocation failed" }
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, ids[0])
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
        bitmap.recycle()
        return ids[0]
    }

    fun setSelectedMaterial(preset: String) {
        val item = objects.getOrNull(selectedIndex) ?: return
        val material = when (preset) {
            "قرمز" -> floatArrayOf(0.82f, 0.18f, 0.16f, 0.05f, 0.72f)
            "آبی" -> floatArrayOf(0.12f, 0.38f, 0.88f, 0.12f, 0.48f)
            "طلایی" -> floatArrayOf(0.92f, 0.62f, 0.12f, 0.82f, 0.28f)
            "فلزی" -> floatArrayOf(0.58f, 0.64f, 0.70f, 0.92f, 0.22f)
            "سبز" -> floatArrayOf(0.16f, 0.72f, 0.34f, 0.08f, 0.66f)
            else -> floatArrayOf(0.20f, 0.78f, 0.70f, 0f, 0.82f)
        }
        item.colorR = material[0]; item.colorG = material[1]; item.colorB = material[2]
        item.colorA = 1f; item.metallic = material[3]; item.roughness = material[4]
        rebuildRenderMesh(item)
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
        selectedObjectIndices.clear()
        selectedObjectIndices.add(selectedIndex)
        clearElementSelection()
    }


    fun toProjectDocument(): ProjectDocument {
        endTransform()
        return ProjectDocument(
            objects = objects.map { item ->
                ProjectObject(
                    name = item.name,
                    mesh = item.editableMesh,
                    x = item.x, y = item.y, z = item.z,
                    rotationX = item.rotationX, rotationY = item.rotationY, rotationZ = item.rotationZ,
                    scaleX = item.scaleX, scaleY = item.scaleY, scaleZ = item.scaleZ,
                    colorR = item.colorR, colorG = item.colorG, colorB = item.colorB, colorA = item.colorA,
                    metallic = item.metallic, roughness = item.roughness,
                    textureData = item.textureData,
                    textureScale = item.textureScale, textureFlipV = item.textureFlipV
                )
            },
            selectedObjectIndex = if (objects.isEmpty()) 0 else selectedIndex
        )
    }

    fun loadProject(document: ProjectDocument) {
        objects.clear()
        document.objects.forEach { saved ->
            val item = SceneObject(
                name = saved.name,
                vertices = ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder()).asFloatBuffer(),
                vertexCount = 0,
                editableMesh = saved.mesh,
                x = saved.x, y = saved.y, z = saved.z,
                rotationX = saved.rotationX, rotationY = saved.rotationY, rotationZ = saved.rotationZ,
                scaleX = saved.scaleX, scaleY = saved.scaleY, scaleZ = saved.scaleZ,
                colorR = saved.colorR, colorG = saved.colorG, colorB = saved.colorB, colorA = saved.colorA,
                metallic = saved.metallic, roughness = saved.roughness,
                textureData = saved.textureData,
                textureScale = saved.textureScale, textureFlipV = saved.textureFlipV
            )
            rebuildRenderMesh(item)
            item.textureData?.let { encoded -> item.textureId = uploadTexture(encoded) }
            objects.add(item)
        }
        selectedIndex = if (objects.isEmpty()) 0 else document.selectedObjectIndex
        selectedObjectIndices.clear()
        if (objects.isNotEmpty()) selectedObjectIndices.add(selectedIndex)
        undoHistory.clear()
        redoHistory.clear()
        gestureStart = null
        geometryUndo.clear()
        geometryRedo.clear()
        clearElementSelection()
    }

    fun projectObjectNames(): List<String> = objects.map { it.name }

    fun projectSelectedIndex(): Int = if (objects.isEmpty()) 0 else selectedIndex

    private var selectedElementMode = "Object"
    private var selectedVertexId: Int? = null
    private var selectedEdge: MeshEdge? = null
    private var selectedFaceId: Int? = null

    fun pickElement(screenX: Float, screenY: Float, width: Float, height: Float): String {
        if (width <= 0f || height <= 0f || objects.isEmpty()) return "No element"
        updateCamera()
        val rotation = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
        Matrix.rotateM(rotation, 0, angleY, 0f, 1f, 0f)
        Matrix.rotateM(rotation, 0, angleX, 1f, 0f, 0f)
        val viewRotation = FloatArray(16)
        Matrix.multiplyMM(viewRotation, 0, view, 0, rotation, 0)
        val pv = FloatArray(16)
        Matrix.multiplyMM(pv, 0, projection, 0, viewRotation, 0)
        val nx = 2f * screenX / width - 1f
        val ny = 1f - 2f * screenY / height
        var bestScreenDistance = 22f * 22f
        var bestRayDistance = Float.POSITIVE_INFINITY
        var result = "No element"
        var objectHit = -1
        var vertexHit: Int? = null
        var edgeHit: MeshEdge? = null
        var faceHit: Int? = null

        objects.forEachIndexed { objectIndex, item ->
            val modelMatrix = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
            Matrix.translateM(modelMatrix, 0, item.x, item.y, item.z)
            Matrix.rotateM(modelMatrix, 0, item.rotationY, 0f, 1f, 0f)
            Matrix.rotateM(modelMatrix, 0, item.rotationX, 1f, 0f, 0f)
            Matrix.rotateM(modelMatrix, 0, item.rotationZ, 0f, 0f, 1f)
            Matrix.scaleM(modelMatrix, 0, item.scaleX, item.scaleY, item.scaleZ)
            val objectMvp = FloatArray(16)
            Matrix.multiplyMM(objectMvp, 0, pv, 0, modelMatrix, 0)

            fun screenPoint(p: MeshVec3): FloatArray? {
                val clip = FloatArray(4)
                Matrix.multiplyMV(clip, 0, objectMvp, 0, floatArrayOf(p.x, p.y, p.z, 1f), 0)
                if (clip[3] <= 0.0001f) return null
                val x = clip[0] / clip[3]
                val y = clip[1] / clip[3]
                val z = clip[2] / clip[3]
                return floatArrayOf((x + 1f) * width / 2f, (1f - y) * height / 2f, z)
            }

            if (selectionMode == "Vertex") {
                item.editableMesh.vertices.forEach vertexLoop@{ vertex ->
                    val p = screenPoint(vertex.position) ?: return@vertexLoop
                    val dx = p[0] - screenX
                    val dy = p[1] - screenY
                    val distance = dx * dx + dy * dy
                    if (distance < bestScreenDistance && p[2] in -1f..1f) {
                        bestScreenDistance = distance
                        result = "Vertex ${vertex.id} · ${item.name}"
                        objectHit = objectIndex
                        vertexHit = vertex.id
                        edgeHit = null
                        faceHit = null
                    }
                }
            } else if (selectionMode == "Edge") {
                val byId = item.editableMesh.vertices.associateBy { it.id }
                MeshTopology(item.editableMesh).edges.forEach edgeLoop@{ edge ->
                    val a = screenPoint(byId.getValue(edge.firstVertexId).position) ?: return@edgeLoop
                    val b = screenPoint(byId.getValue(edge.secondVertexId).position) ?: return@edgeLoop
                    val vx = b[0] - a[0]
                    val vy = b[1] - a[1]
                    val len = vx * vx + vy * vy
                    val t = if (len < 0.0001f) 0f else (((screenX-a[0])*vx + (screenY-a[1])*vy)/len).coerceIn(0f,1f)
                    val dx = screenX - (a[0] + t * vx)
                    val dy = screenY - (a[1] + t * vy)
                    val distance = dx * dx + dy * dy
                    if (distance < bestScreenDistance && a[2] in -1f..1f && b[2] in -1f..1f) {
                        bestScreenDistance = distance
                        result = "Edge ${edge.firstVertexId}–${edge.secondVertexId} · ${item.name}"
                        objectHit = objectIndex
                        vertexHit = null
                        edgeHit = edge
                        faceHit = null
                    }
                }
            } else {
                val inverse = FloatArray(16)
                if (Matrix.invertM(inverse, 0, objectMvp, 0)) {
                    fun unproject(z: Float): FloatArray {
                        val out = FloatArray(4)
                        Matrix.multiplyMV(out, 0, inverse, 0, floatArrayOf(nx, ny, z, 1f), 0)
                        val w = if (kotlin.math.abs(out[3]) < 0.000001f) 1f else out[3]
                        return floatArrayOf(out[0]/w, out[1]/w, out[2]/w)
                    }
                    val near = unproject(-1f)
                    val far = unproject(1f)
                    val direction = floatArrayOf(far[0]-near[0], far[1]-near[1], far[2]-near[2])
                    var nearest = Float.POSITIVE_INFINITY
                    var nearestFace: Int? = null
                    val byId = item.editableMesh.vertices.associateBy { it.id }
                    item.editableMesh.faces.forEach { face ->
                        val points = face.vertexIds.map { byId.getValue(it).position }
                        for (i in 1 until points.lastIndex) {
                            val t = rayTriangle(near, direction, points[0], points[i], points[i+1])
                            if (t != null && t < nearest) {
                                nearest = t
                                nearestFace = face.id
                            }
                        }
                    }
                    if (nearestFace != null && nearest < bestRayDistance) {
                        bestRayDistance = nearest
                        result = if (selectionMode == "Face") "Face ${nearestFace} · ${item.name}" else item.name
                        objectHit = objectIndex
                        vertexHit = null
                        edgeHit = null
                        faceHit = nearestFace
                    }
                }
            }
        }

        if (objectHit >= 0) {
            if (selectedIndex != objectHit) clearElementSelection()
            if (selectionMode == "Object" && multiSelectEnabled) {
                toggleObjectSelection(objectHit)
            } else {
                selectedIndex = objectHit
                selectedObjectIndices.clear()
                selectedObjectIndices.add(objectHit)
            }
            selectedElementMode = selectionMode
            when (selectionMode) {
                "Vertex" -> {
                    selectedVertexId = vertexHit
                    selectedEdge = null
                    selectedFaceId = null
                    if (!multiElementSelectEnabled) selectedVertexIds.clear()
                    vertexHit?.let { if (multiElementSelectEnabled && it in selectedVertexIds) selectedVertexIds.remove(it) else selectedVertexIds.add(it) }
                }
                "Edge" -> {
                    selectedVertexId = null
                    selectedEdge = edgeHit
                    selectedFaceId = null
                    if (!multiElementSelectEnabled) selectedEdges.clear()
                    edgeHit?.let { if (multiElementSelectEnabled && it in selectedEdges) selectedEdges.remove(it) else selectedEdges.add(it) }
                }
                "Face" -> {
                    selectedVertexId = null
                    selectedEdge = null
                    selectedFaceId = faceHit
                    if (!multiElementSelectEnabled) selectedFaceIds.clear()
                    faceHit?.let { if (multiElementSelectEnabled && it in selectedFaceIds) selectedFaceIds.remove(it) else selectedFaceIds.add(it) }
                }
                else -> clearElementSelection()
            }
        }
        return result
    }

    private fun rayTriangle(origin: FloatArray, direction: FloatArray, a: MeshVec3, b: MeshVec3, c: MeshVec3): Float? {
        val e1 = floatArrayOf(b.x-a.x, b.y-a.y, b.z-a.z)
        val e2 = floatArrayOf(c.x-a.x, c.y-a.y, c.z-a.z)
        val p = floatArrayOf(direction[1]*e2[2]-direction[2]*e2[1], direction[2]*e2[0]-direction[0]*e2[2], direction[0]*e2[1]-direction[1]*e2[0])
        val det = e1[0]*p[0]+e1[1]*p[1]+e1[2]*p[2]
        if (kotlin.math.abs(det) < 0.000001f) return null
        val inv = 1f / det
        val tvec = floatArrayOf(origin[0]-a.x, origin[1]-a.y, origin[2]-a.z)
        val u = (tvec[0]*p[0]+tvec[1]*p[1]+tvec[2]*p[2]) * inv
        if (u < 0f || u > 1f) return null
        val q = floatArrayOf(tvec[1]*e1[2]-tvec[2]*e1[1], tvec[2]*e1[0]-tvec[0]*e1[2], tvec[0]*e1[1]-tvec[1]*e1[0])
        val v = (direction[0]*q[0]+direction[1]*q[1]+direction[2]*q[2]) * inv
        if (v < 0f || u+v > 1f) return null
        val t = (e2[0]*q[0]+e2[1]*q[1]+e2[2]*q[2]) * inv
        return if (t >= 0f) t else null
    }

    fun zoom(factor: Float) {
        cameraDistance = (cameraDistance * factor).coerceIn(2.5f, 24f)
    }

    fun pan(dx: Float, dy: Float) {
        cameraPanX -= dx * cameraDistance * 0.0015f
        cameraPanY += dy * cameraDistance * 0.0015f
    }

    fun drag(dx: Float, dy: Float) {
        val targets = (if (multiSelectEnabled) selectedObjectIndices else setOf(selectedIndex))
            .mapNotNull { objects.getOrNull(it) }
        targets.forEach { item ->
            when (activeTool) {
                "جابجایی" -> {
                    item.x += dx * 0.008f
                    item.y -= dy * 0.008f
                }
                "جابجایی X" -> item.x += dx * 0.008f
                "جابجایی Y" -> item.y -= dy * 0.008f
                "جابجایی Z" -> item.z += (dx - dy) * 0.006f
                "چرخش" -> {
                    item.rotationY += dx * 0.7f
                    item.rotationX += dy * 0.7f
                }
                "چرخش X" -> item.rotationX += dy * 0.7f
                "چرخش Y" -> item.rotationY += dx * 0.7f
                "چرخش Z" -> item.rotationZ += dx * 0.7f
                "مقیاس" -> {
                    val factor = (1f + (dx - dy) * 0.003f).coerceIn(0.85f, 1.15f)
                    item.scaleX = (item.scaleX * factor).coerceIn(0.1f, 5f)
                    item.scaleY = (item.scaleY * factor).coerceIn(0.1f, 5f)
                    item.scaleZ = (item.scaleZ * factor).coerceIn(0.1f, 5f)
                }
                "مقیاس X" -> item.scaleX = (item.scaleX + dx * 0.006f).coerceIn(0.1f, 5f)
                "مقیاس Y" -> item.scaleY = (item.scaleY - dy * 0.006f).coerceIn(0.1f, 5f)
                "مقیاس Z" -> item.scaleZ = (item.scaleZ + (dx - dy) * 0.004f).coerceIn(0.1f, 5f)
            }
        }
        if (!isTransformTool()) {
            angleY += dx * 0.45f
            angleX = (angleX + dy * 0.45f).coerceIn(-85f, 85f)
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
            uniform float uPointSize;
            void main() {
                gl_Position = uMvp * vec4(aPosition, 1.0);
                gl_PointSize = uPointSize;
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
        val texturedVertexShader = "attribute vec3 aPosition; attribute vec2 aTexCoord; uniform mat4 uMvp; varying vec2 vTexCoord; void main(){ gl_Position=uMvp*vec4(aPosition,1.0); vTexCoord=aTexCoord; }"
        val texturedFragmentShader = "precision mediump float; varying vec2 vTexCoord; uniform sampler2D uTexture; void main(){ gl_FragColor=texture2D(uTexture,vTexCoord); }"
        textureProgram = linkProgram(
            compileShader(GLES20.GL_VERTEX_SHADER, texturedVertexShader),
            compileShader(GLES20.GL_FRAGMENT_SHADER, texturedFragmentShader)
        )
        objects.forEach { item ->
            item.textureData?.let { encoded ->
                if (item.editableMesh.cornerUvs.isEmpty()) item.editableMesh = MeshOperations.generatePlanarUvs(item.editableMesh)
                rebuildRenderMesh(item)
                item.textureId = uploadTexture(encoded)
            }
        }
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

        drawGroundGrid(projectionView, position, color, matrix)
        objects.forEach { item ->
            Matrix.setIdentityM(model, 0)
            Matrix.translateM(model, 0, item.x, item.y, item.z)
            Matrix.rotateM(model, 0, item.rotationY, 0f, 1f, 0f)
            Matrix.rotateM(model, 0, item.rotationX, 1f, 0f, 0f)
            Matrix.rotateM(model, 0, item.rotationZ, 0f, 0f, 1f)
            Matrix.scaleM(model, 0, item.scaleX, item.scaleY, item.scaleZ)
            Matrix.multiplyMM(mvp, 0, projectionView, 0, model, 0)
            val uvBuffer = item.textureVertices
            if (item.textureId != 0 && uvBuffer != null && item.textureVertexCount > 0) {
                GLES20.glUseProgram(textureProgram)
                val p = GLES20.glGetAttribLocation(textureProgram, "aPosition")
                val uv = GLES20.glGetAttribLocation(textureProgram, "aTexCoord")
                uvBuffer.position(0)
                GLES20.glEnableVertexAttribArray(p)
                GLES20.glVertexAttribPointer(p, 3, GLES20.GL_FLOAT, false, 20, uvBuffer)
                uvBuffer.position(3)
                GLES20.glEnableVertexAttribArray(uv)
                GLES20.glVertexAttribPointer(uv, 2, GLES20.GL_FLOAT, false, 20, uvBuffer)
                GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(textureProgram, "uMvp"), 1, false, mvp, 0)
                GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, item.textureId)
                GLES20.glUniform1i(GLES20.glGetUniformLocation(textureProgram, "uTexture"), 0)
                GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, item.textureVertexCount)
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
                GLES20.glDisableVertexAttribArray(p)
                GLES20.glDisableVertexAttribArray(uv)
                GLES20.glUseProgram(program)
                return@forEach
            }

            item.vertices.position(0)
            GLES20.glEnableVertexAttribArray(position)
            GLES20.glVertexAttribPointer(position, 3, GLES20.GL_FLOAT, false, 24, item.vertices)
            item.vertices.position(3)
            GLES20.glEnableVertexAttribArray(color)
            GLES20.glVertexAttribPointer(color, 3, GLES20.GL_FLOAT, false, 24, item.vertices)
            GLES20.glUniformMatrix4fv(matrix, 1, false, mvp, 0)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, item.vertexCount)
        }
        drawWorldAxes(projectionView, position, color, matrix)
        drawSelectionOverlay(projectionView, position, color, matrix)
        if (activeTool.startsWith("جابجایی")) {
            drawTransformGizmo(position, color, matrix)
        } else if (activeTool.startsWith("چرخش")) {
            drawRotationGizmo(position, color, matrix)
        } else if (activeTool.startsWith("مقیاس")) {
            drawScaleGizmo(position, color, matrix)
        }
        GLES20.glDisableVertexAttribArray(position)
        GLES20.glDisableVertexAttribArray(color)
    }

    private fun drawGroundGrid(projectionView: FloatArray, position: Int, color: Int, matrix: Int) {
        val values = ArrayList<Float>(21 * 2 * 2 * 6)
        val floorY = -1.025f
        for (i in -10..10) {
            if (i == 0) continue
            val shade = if (i % 5 == 0) 0.34f else 0.19f
            val tint = floatArrayOf(shade, shade * 1.18f, shade * 1.35f)
            fun vertex(x: Float, z: Float) {
                values.add(x); values.add(floorY); values.add(z)
                values.add(tint[0]); values.add(tint[1]); values.add(tint[2])
            }
            vertex(-10f, i.toFloat()); vertex(10f, i.toFloat())
            vertex(i.toFloat(), -10f); vertex(i.toFloat(), 10f)
        }
        drawLineVertices(values, projectionView, position, color, matrix, 1f)
    }

    private fun drawWorldAxes(projectionView: FloatArray, position: Int, color: Int, matrix: Int) {
        val values = arrayListOf<Float>()
        fun line(ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float, r: Float, g: Float, b: Float) {
            repeat(2) { index ->
                values.add(if (index == 0) ax else bx)
                values.add(if (index == 0) ay else by)
                values.add(if (index == 0) az else bz)
                values.add(r); values.add(g); values.add(b)
            }
        }
        line(-10f, 0f, 0f, 10f, 0f, 0f, 1f, 0.22f, 0.18f)
        line(0f, -1.1f, 0f, 0f, 5f, 0f, 0.20f, 1f, 0.34f)
        line(0f, 0f, -10f, 0f, 0f, 10f, 0.22f, 0.55f, 1f)
        drawLineVertices(values, projectionView, position, color, matrix, 2.5f)
    }

    private fun drawLineVertices(
        values: List<Float>,
        projectionView: FloatArray,
        position: Int,
        color: Int,
        matrix: Int,
        lineWidth: Float
    ) {
        if (values.isEmpty()) return
        val data = FloatArray(values.size) { values[it] }
        val buffer = ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder())
            .asFloatBuffer().apply { put(data); position(0) }
        GLES20.glEnableVertexAttribArray(position)
        GLES20.glVertexAttribPointer(position, 3, GLES20.GL_FLOAT, false, 24, buffer)
        buffer.position(3)
        GLES20.glEnableVertexAttribArray(color)
        GLES20.glVertexAttribPointer(color, 3, GLES20.GL_FLOAT, false, 24, buffer)
        GLES20.glUniformMatrix4fv(matrix, 1, false, projectionView, 0)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uPointSize"), 1f)
        GLES20.glLineWidth(lineWidth)
        GLES20.glDrawArrays(GLES20.GL_LINES, 0, data.size / 6)
    }

    private fun drawSelectionOverlay(projectionView: FloatArray, position: Int, color: Int, matrix: Int) {
        val item = objects.getOrNull(selectedIndex) ?: return
        val mesh = item.editableMesh
        val byId = mesh.vertices.associateBy { it.id }
        val vertices = selectedVertexIds.mapNotNull { byId[it]?.position }
        val edges = selectedEdges.mapNotNull { edge ->
            val a = byId[edge.firstVertexId]?.position
            val b = byId[edge.secondVertexId]?.position
            if (a != null && b != null) listOf(a, b) else null
        }.flatten()
        val faces = selectedFaceIds.mapNotNull { id ->
            mesh.faces.firstOrNull { it.id == id }?.vertexIds?.mapNotNull { byId[it]?.position }
        }
        val data = mutableListOf<Float>()
        fun append(point: MeshVec3) {
            data += point.x; data += point.y; data += point.z
            data += 1f; data += 0.58f; data += 0.12f
        }
        vertices.forEach(::append)
        edges.forEach(::append)
        faces.flatten().forEach(::append)
        if (data.isEmpty()) return
        val buffer = ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder())
            .asFloatBuffer().apply { put(data.toFloatArray()); position(0) }

        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, item.x, item.y, item.z)
        Matrix.rotateM(model, 0, item.rotationY, 0f, 1f, 0f)
        Matrix.rotateM(model, 0, item.rotationX, 1f, 0f, 0f)
        Matrix.rotateM(model, 0, item.rotationZ, 0f, 0f, 1f)
        Matrix.scaleM(model, 0, item.scaleX, item.scaleY, item.scaleZ)
        val overlayMvp = FloatArray(16)
        Matrix.multiplyMM(overlayMvp, 0, projectionView, 0, model, 0)
        buffer.position(0)
        GLES20.glEnableVertexAttribArray(position)
        GLES20.glVertexAttribPointer(position, 3, GLES20.GL_FLOAT, false, 24, buffer)
        buffer.position(3)
        GLES20.glEnableVertexAttribArray(color)
        GLES20.glVertexAttribPointer(color, 3, GLES20.GL_FLOAT, false, 24, buffer)
        GLES20.glUniformMatrix4fv(matrix, 1, false, overlayMvp, 0)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uPointSize"), 18f)
        if (vertices.isNotEmpty()) GLES20.glDrawArrays(GLES20.GL_POINTS, 0, vertices.size)
        if (edges.isNotEmpty()) GLES20.glDrawArrays(GLES20.GL_LINES, vertices.size, edges.size)
        var offset = vertices.size + edges.size
        faces.forEach { facePoints ->
            GLES20.glDrawArrays(GLES20.GL_LINE_LOOP, offset, facePoints.size)
            offset += facePoints.size
        }
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uPointSize"), 1f)
    }

    private fun drawTransformGizmo(position: Int, color: Int, matrix: Int) {
        val item = objects.getOrNull(selectedIndex) ?: return
        val data = floatArrayOf(
            0f,0f,0f, 1f,0.18f,0.16f,  1.15f,0f,0f, 1f,0.18f,0.16f,
            0f,0f,0f, 0.20f,1f,0.34f,  0f,1.15f,0f, 0.20f,1f,0.34f,
            0f,0f,0f, 0.22f,0.55f,1f,  0f,0f,1.15f, 0.22f,0.55f,1f
        )
        val buffer = ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder())
            .asFloatBuffer().apply { put(data); position(0) }
        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, item.x, item.y, item.z)
        val gizmoMvp = FloatArray(16)
        Matrix.multiplyMM(gizmoMvp, 0, projection, 0, view, 0)
        val rotation = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
        Matrix.rotateM(rotation, 0, angleY, 0f, 1f, 0f)
        Matrix.rotateM(rotation, 0, angleX, 1f, 0f, 0f)
        val cameraView = FloatArray(16)
        Matrix.multiplyMM(cameraView, 0, view, 0, rotation, 0)
        val pv = FloatArray(16)
        Matrix.multiplyMM(pv, 0, projection, 0, cameraView, 0)
        Matrix.multiplyMM(gizmoMvp, 0, pv, 0, model, 0)

        buffer.position(0)
        GLES20.glEnableVertexAttribArray(position)
        GLES20.glVertexAttribPointer(position, 3, GLES20.GL_FLOAT, false, 24, buffer)
        buffer.position(3)
        GLES20.glEnableVertexAttribArray(color)
        GLES20.glVertexAttribPointer(color, 3, GLES20.GL_FLOAT, false, 24, buffer)
        GLES20.glUniformMatrix4fv(matrix, 1, false, gizmoMvp, 0)
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glLineWidth(3f)
        GLES20.glDrawArrays(GLES20.GL_LINES, 0, 6)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
    }

    private fun drawRotationGizmo(position: Int, color: Int, matrix: Int) {
        val item = objects.getOrNull(selectedIndex) ?: return
        val cameraRotation = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
        Matrix.rotateM(cameraRotation, 0, angleY, 0f, 1f, 0f)
        Matrix.rotateM(cameraRotation, 0, angleX, 1f, 0f, 0f)
        val cameraView = FloatArray(16)
        Matrix.multiplyMM(cameraView, 0, view, 0, cameraRotation, 0)
        val pv = FloatArray(16)
        Matrix.multiplyMM(pv, 0, projection, 0, cameraView, 0)
        val modelMatrix = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
        Matrix.translateM(modelMatrix, 0, item.x, item.y, item.z)
        val ringMvp = FloatArray(16)
        Matrix.multiplyMM(ringMvp, 0, pv, 0, modelMatrix, 0)

        val segments = 64
        val radius = 1.32f
        val rings = listOf(
            Triple(0, floatArrayOf(1f, 0.22f, 0.18f), "X"),
            Triple(1, floatArrayOf(0.20f, 1f, 0.34f), "Y"),
            Triple(2, floatArrayOf(0.22f, 0.55f, 1f), "Z")
        )
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glLineWidth(3f)
        rings.forEach { (axis, tint, _) ->
            val data = FloatArray(segments * 6)
            for (i in 0 until segments) {
                val angle = (2.0 * Math.PI * i / segments)
                val c = (kotlin.math.cos(angle) * radius).toFloat()
                val s = (kotlin.math.sin(angle) * radius).toFloat()
                val offset = i * 6
                when (axis) {
                    0 -> { data[offset] = 0f; data[offset + 1] = c; data[offset + 2] = s }
                    1 -> { data[offset] = c; data[offset + 1] = 0f; data[offset + 2] = s }
                    else -> { data[offset] = c; data[offset + 1] = s; data[offset + 2] = 0f }
                }
                data[offset + 3] = tint[0]
                data[offset + 4] = tint[1]
                data[offset + 5] = tint[2]
            }
            val buffer = ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder())
                .asFloatBuffer().apply { put(data); position(0) }
            GLES20.glEnableVertexAttribArray(position)
            GLES20.glVertexAttribPointer(position, 3, GLES20.GL_FLOAT, false, 24, buffer)
            buffer.position(3)
            GLES20.glEnableVertexAttribArray(color)
            GLES20.glVertexAttribPointer(color, 3, GLES20.GL_FLOAT, false, 24, buffer)
            GLES20.glUniformMatrix4fv(matrix, 1, false, ringMvp, 0)
            GLES20.glDrawArrays(GLES20.GL_LINE_LOOP, 0, segments)
        }
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
    }

    private fun drawScaleGizmo(position: Int, color: Int, matrix: Int) {
        val item = objects.getOrNull(selectedIndex) ?: return
        val data = floatArrayOf(
            0f,0f,0f, 1f,0.22f,0.18f,  1.15f,0f,0f, 1f,0.22f,0.18f,
            0f,0f,0f, 0.20f,1f,0.34f,  0f,1.15f,0f, 0.20f,1f,0.34f,
            0f,0f,0f, 0.22f,0.55f,1f,  0f,0f,1.15f, 0.22f,0.55f,1f
        )
        val buffer = ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder())
            .asFloatBuffer().apply { put(data); position(0) }
        val modelMatrix = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
        Matrix.translateM(modelMatrix, 0, item.x, item.y, item.z)
        val rotation = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
        Matrix.rotateM(rotation, 0, angleY, 0f, 1f, 0f)
        Matrix.rotateM(rotation, 0, angleX, 1f, 0f, 0f)
        val cameraView = FloatArray(16)
        Matrix.multiplyMM(cameraView, 0, view, 0, rotation, 0)
        val pv = FloatArray(16)
        Matrix.multiplyMM(pv, 0, projection, 0, cameraView, 0)
        val gizmoMvp = FloatArray(16)
        Matrix.multiplyMM(gizmoMvp, 0, pv, 0, modelMatrix, 0)
        buffer.position(0)
        GLES20.glEnableVertexAttribArray(position)
        GLES20.glVertexAttribPointer(position, 3, GLES20.GL_FLOAT, false, 24, buffer)
        buffer.position(3)
        GLES20.glEnableVertexAttribArray(color)
        GLES20.glVertexAttribPointer(color, 3, GLES20.GL_FLOAT, false, 24, buffer)
        GLES20.glUniformMatrix4fv(matrix, 1, false, gizmoMvp, 0)
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glLineWidth(3f)
        GLES20.glDrawArrays(GLES20.GL_LINES, 0, 6)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uPointSize"), 13f)
        GLES20.glDrawArrays(GLES20.GL_POINTS, 1, 1)
        GLES20.glDrawArrays(GLES20.GL_POINTS, 3, 1)
        GLES20.glDrawArrays(GLES20.GL_POINTS, 5, 1)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uPointSize"), 1f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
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
