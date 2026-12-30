package com.gamemodelstudio

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Minimal glTF 2.0 binary exporter with per-face normals and preserved node transforms. */
object GlbExporter {
    private const val GLB_MAGIC = 0x46546C67
    private const val JSON_CHUNK = 0x4E4F534A
    private const val BIN_CHUNK = 0x004E4942

    private data class Geometry(
        val positions: List<Float>,
        val normals: List<Float>,
        val indices: List<Int>,
        val min: List<Float>,
        val max: List<Float>,
        val uvs: List<Float>
    )

    fun export(project: ProjectDocument): ByteArray {
        val binary = ByteArrayOutputStream()
        val bufferViews = JSONArray()
        val accessors = JSONArray()
        val meshes = JSONArray()
        val materials = JSONArray()
        val images = JSONArray()
        val textures = JSONArray()
        val samplers = JSONArray()
        val nodes = JSONArray()
        val sceneNodes = JSONArray()

        project.objects.forEach { item ->
            validateObject(item)
            val textureBytes = item.textureData?.let { encoded ->
                runCatching { Base64.getDecoder().decode(encoded) }
                    .getOrElse { throw IllegalArgumentException("Invalid embedded texture data", it) }
                    .also { require(it.isNotEmpty() && it.size <= 2 * 1024 * 1024) { "Embedded texture must be between 1 byte and 2 MB" } }
            }
            val exportMesh = if (textureBytes != null && item.mesh.cornerUvs.isEmpty())
                MeshOperations.generatePlanarUvs(item.mesh) else item.mesh
            val geometry = buildGeometry(exportMesh, textureBytes != null, item.textureScale, item.textureFlipV)
            if (geometry.indices.isEmpty()) return@forEach

            val positionOffset = appendFloats(binary, geometry.positions)
            val positionLength = geometry.positions.size * 4
            val positionView = bufferViews.length()
            bufferViews.put(JSONObject()
                .put("buffer", 0).put("byteOffset", positionOffset)
                .put("byteLength", positionLength).put("target", 34962))
            val positionAccessor = accessors.length()
            accessors.put(JSONObject()
                .put("bufferView", positionView).put("componentType", 5126)
                .put("count", geometry.positions.size / 3).put("type", "VEC3")
                .put("min", JSONArray(geometry.min)).put("max", JSONArray(geometry.max)))

            val normalOffset = appendFloats(binary, geometry.normals)
            val normalView = bufferViews.length()
            bufferViews.put(JSONObject()
                .put("buffer", 0).put("byteOffset", normalOffset)
                .put("byteLength", geometry.normals.size * 4).put("target", 34962))
            val normalAccessor = accessors.length()
            accessors.put(JSONObject()
                .put("bufferView", normalView).put("componentType", 5126)
                .put("count", geometry.normals.size / 3).put("type", "VEC3"))


            var uvAccessor: Int? = null
            if (textureBytes != null) {
                val uvOffset = appendFloats(binary, geometry.uvs)
                val uvView = bufferViews.length()
                bufferViews.put(JSONObject()
                    .put("buffer", 0).put("byteOffset", uvOffset)
                    .put("byteLength", geometry.uvs.size * 4).put("target", 34962))
                uvAccessor = accessors.length()
                accessors.put(JSONObject()
                    .put("bufferView", uvView).put("componentType", 5126)
                    .put("count", geometry.uvs.size / 2).put("type", "VEC2"))

                pad(binary)
                val imageOffset = binary.size()
                binary.write(textureBytes)
                val imageView = bufferViews.length()
                bufferViews.put(JSONObject()
                    .put("buffer", 0).put("byteOffset", imageOffset)
                    .put("byteLength", textureBytes.size))
                val imageIndex = images.length()
                images.put(JSONObject().put("name", "${item.name} Texture")
                    .put("bufferView", imageView).put("mimeType", "image/jpeg"))
                textures.put(JSONObject().put("source", imageIndex).put("sampler", 0))
                if (samplers.length() == 0) {
                    samplers.put(JSONObject()
                        .put("magFilter", 9729).put("minFilter", 9729)
                        .put("wrapS", 33071).put("wrapT", 33071))
                }
            }

            val indexOffset = appendInts(binary, geometry.indices)
            val indexView = bufferViews.length()
            bufferViews.put(JSONObject()
                .put("buffer", 0).put("byteOffset", indexOffset)
                .put("byteLength", geometry.indices.size * 4).put("target", 34963))
            val indexAccessor = accessors.length()
            accessors.put(JSONObject()
                .put("bufferView", indexView).put("componentType", 5125)
                .put("count", geometry.indices.size).put("type", "SCALAR")
                .put("min", JSONArray(listOf(0))).put("max", JSONArray(listOf(geometry.indices.maxOrNull() ?: 0))))

            val pbr = JSONObject()
                .put("baseColorFactor", JSONArray(listOf(item.colorR, item.colorG, item.colorB, item.colorA)))
                .put("metallicFactor", item.metallic)
                .put("roughnessFactor", item.roughness)
            if (textureBytes != null) {
                pbr.put("baseColorTexture", JSONObject().put("index", textures.length() - 1))
            }
            val materialIndex = materials.length()
            materials.put(JSONObject().put("name", "${item.name} Material")
                .put("pbrMetallicRoughness", pbr))
            val meshIndex = meshes.length()
            val primitive = JSONObject()
                .put("attributes", JSONObject()
                    .put("POSITION", positionAccessor)
                    .put("NORMAL", normalAccessor).apply {
                        if (uvAccessor != null) put("TEXCOORD_0", uvAccessor)
                    })
                .put("indices", indexAccessor)
                .put("material", materialIndex)
                .put("mode", 4)
            meshes.put(JSONObject()
                .put("name", item.name)
                .put("primitives", JSONArray().put(primitive)))

            val nodeIndex = nodes.length()
            nodes.put(JSONObject()
                .put("name", item.name)
                .put("mesh", meshIndex)
                .put("translation", JSONArray(listOf(item.x, item.y, item.z)))
                .put("rotation", JSONArray(rotationQuaternion(item.rotationX, item.rotationY, item.rotationZ)))
                .put("scale", JSONArray(listOf(item.scaleX, item.scaleY, item.scaleZ))))
            sceneNodes.put(nodeIndex)
        }
        require(meshes.length() > 0) { "There are no renderable faces to export" }

        val binaryBytes = binary.toByteArray()
        val root = JSONObject()
            .put("asset", JSONObject().put("version", "2.0").put("generator", "GameModel Studio"))
            .put("scene", 0)
            .put("scenes", JSONArray().put(JSONObject().put("nodes", sceneNodes)))
            .put("nodes", nodes)
            .put("meshes", meshes)
            .put("materials", materials)
            .put("accessors", accessors)
            .put("bufferViews", bufferViews)
            .put("buffers", JSONArray().put(JSONObject().put("byteLength", binaryBytes.size)))
        if (images.length() > 0) {
            root.put("images", images)
            root.put("textures", textures)
            root.put("samplers", samplers)
        }

        val jsonBytes = root.toString().toByteArray(Charsets.UTF_8)
        val paddedJsonLength = align4(jsonBytes.size)
        val paddedBinLength = align4(binaryBytes.size)
        val totalLength = 12 + 8 + paddedJsonLength + 8 + paddedBinLength
        val output = ByteBuffer.allocate(totalLength).order(ByteOrder.LITTLE_ENDIAN)
        output.putInt(GLB_MAGIC)
        output.putInt(2)
        output.putInt(totalLength)
        output.putInt(paddedJsonLength)
        output.putInt(JSON_CHUNK)
        output.put(jsonBytes)
        repeat(paddedJsonLength - jsonBytes.size) { output.put(0x20.toByte()) }
        output.putInt(paddedBinLength)
        output.putInt(BIN_CHUNK)
        output.put(binaryBytes)
        repeat(paddedBinLength - binaryBytes.size) { output.put(0) }
        return output.array()
    }

    private fun validateObject(item: ProjectObject) {
        val transform = listOf(
            item.x, item.y, item.z,
            item.rotationX, item.rotationY, item.rotationZ,
            item.scaleX, item.scaleY, item.scaleZ
        )
        require(transform.all { it.isFinite() }) {
            "Object transform contains a non-finite value"
        }
        val material = listOf(item.colorR, item.colorG, item.colorB, item.colorA, item.metallic, item.roughness)
        require(material.all { it.isFinite() } &&
            listOf(item.colorR, item.colorG, item.colorB, item.colorA, item.metallic, item.roughness).all { it in 0f..1f }) {
            "Object material values must be finite and between 0 and 1"
        }
        require(item.textureScale.isFinite() && item.textureScale in 0.1f..8f) {
            "Texture scale must be finite and between 0.1 and 8"
        }
        require(item.mesh.vertices.all { vertex ->
            vertex.position.x.isFinite() && vertex.position.y.isFinite() && vertex.position.z.isFinite()
        }) {
            "Mesh contains a non-finite vertex position"
        }
    }

    private fun buildGeometry(mesh: MeshData, includeUvs: Boolean, textureScale: Float, textureFlipV: Boolean): Geometry {
        val byId = mesh.vertices.associateBy { it.id }
        val positions = ArrayList<Float>()
        val normals = ArrayList<Float>()
        val indices = ArrayList<Int>()
        val uvs = ArrayList<Float>()
        mesh.faces.forEach { face ->
            val faceUvs = mesh.cornerUvs.filter { it.faceId == face.id }.associate { it.vertexId to (it.u to it.v) }
            val faceVertexIdsByPosition = face.vertexIds.mapNotNull { id ->
                byId[id]?.position?.let { Triple(it, id, faceUvs[id]) }
            }
            MeshTriangulator.triangulate(face, byId).forEach triangleLoop@ { triangle ->
                val abx = triangle.b.x - triangle.a.x
                val aby = triangle.b.y - triangle.a.y
                val abz = triangle.b.z - triangle.a.z
                val acx = triangle.c.x - triangle.a.x
                val acy = triangle.c.y - triangle.a.y
                val acz = triangle.c.z - triangle.a.z
                var nx = aby * acz - abz * acy
                var ny = abz * acx - abx * acz
                var nz = abx * acy - aby * acx
                val length = sqrt(nx * nx + ny * ny + nz * nz)
                if (length <= 0.000001f) return@triangleLoop
                nx /= length; ny /= length; nz /= length
                val points = listOf(triangle.a, triangle.b, triangle.c)
                points.forEach { point ->
                    positions.add(point.x); positions.add(point.y); positions.add(point.z)
                    normals.add(nx); normals.add(ny); normals.add(nz)
                    if (includeUvs) {
                        val uv = faceVertexIdsByPosition.firstOrNull { it.first == point }?.third
                        val rawU = uv?.first ?: 0f
                        val rawV = uv?.second ?: 0f
                        uvs.add(0.5f + (rawU - 0.5f) * textureScale)
                        uvs.add(if (textureFlipV) 1f - rawV else rawV)
                    }
                }
                val first = positions.size / 3 - 3
                indices.add(first); indices.add(first + 1); indices.add(first + 2)
            }
        }
        val min = MutableList(3) { Float.POSITIVE_INFINITY }
        val max = MutableList(3) { Float.NEGATIVE_INFINITY }
        for (i in positions.indices step 3) {
            for (axis in 0..2) {
                min[axis] = minOf(min[axis], positions[i + axis])
                max[axis] = maxOf(max[axis], positions[i + axis])
            }
        }
        return Geometry(positions, normals, indices, min, max, uvs)
    }

    private fun appendFloats(output: ByteArrayOutputStream, values: List<Float>): Int {
        pad(output)
        val offset = output.size()
        val buffer = ByteBuffer.allocate(values.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (value in values) buffer.putFloat(value)
        output.write(buffer.array())
        return offset
    }

    private fun appendInts(output: ByteArrayOutputStream, values: List<Int>): Int {
        pad(output)
        val offset = output.size()
        val buffer = ByteBuffer.allocate(values.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (value in values) buffer.putInt(value)
        output.write(buffer.array())
        return offset
    }

    private fun pad(output: ByteArrayOutputStream) {
        while (output.size() % 4 != 0) output.write(0)
    }

    private fun align4(value: Int): Int = (value + 3) and -4

    private data class Quaternion(val x: Float, val y: Float, val z: Float, val w: Float)

    private fun rotationQuaternion(xDegrees: Float, yDegrees: Float, zDegrees: Float): List<Float> {
        fun axis(degrees: Float, axis: Char): Quaternion {
            val half = Math.toRadians(degrees.toDouble()) * 0.5
            val s = sin(half).toFloat()
            val c = cos(half).toFloat()
            return when (axis) {
                'x' -> Quaternion(s, 0f, 0f, c)
                'y' -> Quaternion(0f, s, 0f, c)
                else -> Quaternion(0f, 0f, s, c)
            }
        }
        fun multiply(a: Quaternion, b: Quaternion) = Quaternion(
            a.w * b.x + a.x * b.w + a.y * b.z - a.z * b.y,
            a.w * b.y - a.x * b.z + a.y * b.w + a.z * b.x,
            a.w * b.z + a.x * b.y - a.y * b.x + a.z * b.w,
            a.w * b.w - a.x * b.x - a.y * b.y - a.z * b.z
        )
        val combined = multiply(multiply(axis(yDegrees, 'y'), axis(xDegrees, 'x')), axis(zDegrees, 'z'))
        val length = sqrt(combined.x * combined.x + combined.y * combined.y +
            combined.z * combined.z + combined.w * combined.w)
        return listOf(combined.x / length, combined.y / length, combined.z / length, combined.w / length)
    }
}
