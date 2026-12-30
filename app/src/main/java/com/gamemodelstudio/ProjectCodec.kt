package com.gamemodelstudio

import org.json.JSONArray
import org.json.JSONObject

/** Serializable, renderer-independent representation of a complete editable scene. */
data class ProjectObject(
    val name: String,
    val mesh: MeshData,
    val x: Float = 0f,
    val y: Float = 0f,
    val z: Float = 0f,
    val rotationX: Float = 0f,
    val rotationY: Float = 0f,
    val rotationZ: Float = 0f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val scaleZ: Float = 1f,
    val colorR: Float = 0.20f,
    val colorG: Float = 0.78f,
    val colorB: Float = 0.70f,
    val colorA: Float = 1f,
    val metallic: Float = 0f,
    val roughness: Float = 0.82f,
    val textureData: String? = null,
    val textureScale: Float = 1f,
    val textureFlipV: Boolean = false
)

data class ProjectDocument(
    val objects: List<ProjectObject>,
    val selectedObjectIndex: Int = 0
)

/** Versioned JSON codec. It deliberately contains no Android or renderer dependencies. */
object ProjectCodec {
    const val FORMAT = "gamemodelstudio"
    const val CURRENT_VERSION = 1

    fun encode(project: ProjectDocument): String {
        require(project.selectedObjectIndex in 0..project.objects.lastIndex || project.objects.isEmpty()) {
            "Selected object index is outside the scene"
        }
        val root = JSONObject()
            .put("format", FORMAT)
            .put("version", CURRENT_VERSION)
            .put("selectedObjectIndex", project.selectedObjectIndex)
        val objects = JSONArray()
        project.objects.forEach { item ->
            val vertices = JSONArray()
            item.mesh.vertices.forEach { vertex ->
                vertices.put(JSONObject()
                    .put("id", vertex.id)
                    .put("x", vertex.position.x)
                    .put("y", vertex.position.y)
                    .put("z", vertex.position.z))
            }
            val faces = JSONArray()
            item.mesh.faces.forEach { face ->
                val ids = JSONArray()
                face.vertexIds.forEach { ids.put(it) }
                faces.put(JSONObject().put("id", face.id).put("vertices", ids))
            }
            val cornerUvs = JSONArray()
            item.mesh.cornerUvs.forEach { uv ->
                cornerUvs.put(JSONObject().put("faceId", uv.faceId).put("vertexId", uv.vertexId)
                    .put("u", uv.u).put("v", uv.v))
            }
            val transform = JSONObject()
                .put("x", item.x).put("y", item.y).put("z", item.z)
                .put("rotationX", item.rotationX).put("rotationY", item.rotationY)
                .put("rotationZ", item.rotationZ)
                .put("scaleX", item.scaleX).put("scaleY", item.scaleY).put("scaleZ", item.scaleZ)
                .put("colorR", item.colorR).put("colorG", item.colorG)
                .put("colorB", item.colorB).put("colorA", item.colorA)
                .put("metallic", item.metallic).put("roughness", item.roughness)
                .put("textureData", item.textureData)
                .put("textureScale", item.textureScale)
                .put("textureFlipV", item.textureFlipV)
            objects.put(JSONObject()
                .put("name", item.name)
                .put("transform", transform)
                .put("vertices", vertices)
                .put("faces", faces)
                .put("cornerUvs", cornerUvs))
        }
        root.put("objects", objects)
        return root.toString(2)
    }

    fun decode(source: String): ProjectDocument {
        val root = JSONObject(source)
        require(root.getString("format") == FORMAT) { "Not a GameModel Studio project" }
        val version = root.getInt("version")
        require(version == CURRENT_VERSION) { "Unsupported project version: $version" }
        val array = root.getJSONArray("objects")
        val objects = ArrayList<ProjectObject>(array.length())
        for (i in 0 until array.length()) {
            val value = array.getJSONObject(i)
            val transform = value.getJSONObject("transform")
            val verticesJson = value.getJSONArray("vertices")
            val vertices = ArrayList<MeshVertex>(verticesJson.length())
            for (v in 0 until verticesJson.length()) {
                val vertex = verticesJson.getJSONObject(v)
                vertices.add(MeshVertex(
                    vertex.getInt("id"),
                    MeshVec3(
                        vertex.getFiniteFloat("x"),
                        vertex.getFiniteFloat("y"),
                        vertex.getFiniteFloat("z")
                    )
                ))
            }
            val facesJson = value.getJSONArray("faces")
            val faces = ArrayList<MeshFace>(facesJson.length())
            for (f in 0 until facesJson.length()) {
                val face = facesJson.getJSONObject(f)
                val idsJson = face.getJSONArray("vertices")
                val ids = ArrayList<Int>(idsJson.length())
                for (idIndex in 0 until idsJson.length()) ids.add(idsJson.getInt(idIndex))
                faces.add(MeshFace(face.getInt("id"), ids))
            }
            val cornerUvsJson = value.optJSONArray("cornerUvs")
            val cornerUvs = ArrayList<MeshCornerUv>(cornerUvsJson?.length() ?: 0)
            if (cornerUvsJson != null) {
                for (u in 0 until cornerUvsJson.length()) {
                    val uv = cornerUvsJson.getJSONObject(u)
                    cornerUvs.add(MeshCornerUv(
                        uv.getInt("faceId"), uv.getInt("vertexId"),
                        uv.getFiniteFloat("u"), uv.getFiniteFloat("v")
                    ))
                }
            }
            val mesh = MeshData(vertices, faces, cornerUvs)
            objects.add(ProjectObject(
                name = value.getString("name"),
                mesh = mesh,
                x = transform.getFiniteFloat("x"),
                y = transform.getFiniteFloat("y"),
                z = transform.getFiniteFloat("z"),
                rotationX = transform.getFiniteFloat("rotationX"),
                rotationY = transform.getFiniteFloat("rotationY"),
                rotationZ = transform.getFiniteFloat("rotationZ"),
                scaleX = transform.getFiniteFloat("scaleX"),
                scaleY = transform.getFiniteFloat("scaleY"),
                scaleZ = transform.getFiniteFloat("scaleZ"),
                colorR = transform.optFiniteFloat("colorR", 0.20f),
                colorG = transform.optFiniteFloat("colorG", 0.78f),
                colorB = transform.optFiniteFloat("colorB", 0.70f),
                colorA = transform.optFiniteFloat("colorA", 1f),
                metallic = transform.optFiniteFloat("metallic", 0f),
                roughness = transform.optFiniteFloat("roughness", 0.82f),
                textureData = transform.optString("textureData").takeIf { it.isNotBlank() },
                textureScale = transform.optFiniteFloat("textureScale", 1f).also { require(it in 0.1f..8f) { "Texture scale must be between 0.1 and 8" } },
                textureFlipV = transform.optBoolean("textureFlipV", false)
            ))
        }
        val selected = root.optInt("selectedObjectIndex", 0)
        require(selected in 0..objects.lastIndex || objects.isEmpty()) {
            "Selected object index is outside the scene"
        }
        return ProjectDocument(objects, if (objects.isEmpty()) 0 else selected)
    }

    private fun JSONObject.optFiniteFloat(key: String, fallback: Float): Float =
        if (has(key)) getFiniteFloat(key) else fallback

    private fun JSONObject.getFiniteFloat(key: String): Float {
        val value = getDouble(key)
        require(value.isFinite() && value in -Float.MAX_VALUE.toDouble()..Float.MAX_VALUE.toDouble()) {
            "Invalid numeric value for $key"
        }
        return value.toFloat()
    }
}
