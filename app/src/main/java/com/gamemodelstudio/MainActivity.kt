package com.gamemodelstudio

import android.os.Bundle
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import java.io.ByteArrayOutputStream
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView


private fun findUvFaceAtPoint(
    corners: List<MeshCornerUv>,
    x: Float,
    y: Float,
    left: Float,
    top: Float,
    mapSize: Float
): Int? {
    if (mapSize <= 0f) return null
    return corners.groupBy { it.faceId }.entries.firstOrNull { (_, faceCorners) ->
        if (faceCorners.size < 3) return@firstOrNull false
        val points = faceCorners.map { Offset(left + it.u * mapSize, top + (1f - it.v) * mapSize) }
        var inside = false
        var j = points.lastIndex
        for (i in points.indices) {
            val a = points[i]
            val b = points[j]
            if ((a.y > y) != (b.y > y) &&
                x < (b.x - a.x) * (y - a.y) / (b.y - a.y) + a.x) inside = !inside
            j = i
        }
        inside
    }?.key
}

private val StudioBg = Color(0xFF10141D)
private val Panel = Color(0xFF1A2230)
private val Accent = Color(0xFF62D6C8)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { GameModelStudioApp() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GameModelStudioApp() {
    var selectedTool by remember { mutableStateOf("انتخاب") }
    var selectedMaterial by remember { mutableStateOf("فیروزه‌ای") }
    var objectCount by remember { mutableIntStateOf(1) }
    var selectedObject by remember { mutableStateOf("Cube") }
    val previewView = remember { arrayOfNulls<ModelPreviewView>(1) }
    val sceneItems = remember { mutableStateListOf("Cube") }
    var selectedIndex by remember { mutableIntStateOf(0) }
    var selectionMode by remember { mutableStateOf("Object") }
    var pickedElement by remember { mutableStateOf("هنوز عنصری انتخاب نشده است") }
    var meshOperationStatus by remember { mutableStateOf("یک رأس، یال یا وجه را انتخاب کنید.") }
    var extrudeDistance by remember { mutableFloatStateOf(0.35f) }
    var insetAmount by remember { mutableFloatStateOf(0.18f) }
    var bevelAmount by remember { mutableFloatStateOf(0.15f) }
    var multiSelectEnabled by remember { mutableStateOf(false) }
    var multiElementSelectEnabled by remember { mutableStateOf(false) }
    var selectedObjectCount by remember { mutableIntStateOf(1) }
    var selectedObjectIndices by remember { mutableStateOf(setOf(0)) }
    var projectStatus by remember { mutableStateOf("هنوز پروژه‌ای ذخیره یا بارگذاری نشده است.") }
    var textureStatus by remember { mutableStateOf("برای شیء انتخاب‌شده تصویر بافتی تعیین نشده است.") }
    var textureScale by remember { mutableFloatStateOf(1f) }
    var textureFlipV by remember { mutableStateOf(false) }
    var uvFaceScale by remember { mutableFloatStateOf(1f) }
    var uvOffsetU by remember { mutableFloatStateOf(0f) }
    var uvOffsetV by remember { mutableFloatStateOf(0f) }
    var uvRotationDegrees by remember { mutableFloatStateOf(0f) }
    var uvPackingPadding by remember { mutableFloatStateOf(0.004f) }
    var uvSelectedFaceId by remember { mutableStateOf<Int?>(null) }
    var uvCorners by remember { mutableStateOf(emptyList<MeshCornerUv>()) }
    var uvDraggedVertexId by remember { mutableStateOf<Int?>(null) }
    var uvMoveIslandMode by remember { mutableStateOf(false) }
    var uvGroupSelectMode by remember { mutableStateOf(false) }
    var uvSelectedFaceIds by remember { mutableStateOf(setOf<Int>()) }
    var uvLockedFaceIds by remember { mutableStateOf(setOf<Int>()) }
    val context = LocalContext.current

    val saveProjectLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            previewView[0]?.exportProject { document ->
                val result = runCatching {
                    val output = context.contentResolver.openOutputStream(uri)
                        ?: error("امکان ایجاد فایل وجود ندارد")
                    output.bufferedWriter(Charsets.UTF_8).use { it.write(ProjectCodec.encode(document)) }
                }
                projectStatus = result.fold(
                    onSuccess = { "پروژه با موفقیت ذخیره شد." },
                    onFailure = { "ذخیره پروژه ناموفق بود: ${it.message ?: "خطای ناشناخته"}" }
                )
            } ?: run { projectStatus = "نمای سه‌بعدی هنوز آماده نیست." }
        }
    }
    val openProjectLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val result = runCatching {
                val input = context.contentResolver.openInputStream(uri)
                    ?: error("امکان خواندن فایل وجود ندارد")
                input.bufferedReader(Charsets.UTF_8).use { ProjectCodec.decode(it.readText()) }
            }
            result.onSuccess { document ->
                previewView[0]?.loadProject(document) { names, index ->
                    sceneItems.clear()
                    sceneItems.addAll(names)
                    objectCount = names.size
                    selectedIndex = index
                    selectedObject = names.getOrNull(index) ?: "بدون شیء"
                    selectedObjectCount = if (names.isEmpty()) 0 else 1
                    selectedObjectIndices = if (names.isEmpty()) emptySet() else setOf(index)
                    textureScale = document.objects.getOrNull(index)?.textureScale ?: 1f
                    textureFlipV = document.objects.getOrNull(index)?.textureFlipV ?: false
                    previewView[0]?.setTextureMapping(textureScale, textureFlipV)
                    projectStatus = "پروژه بارگذاری شد؛ ${names.size} شیء بازیابی شد."
                } ?: run { projectStatus = "نمای سه‌بعدی هنوز آماده نیست." }
            }.onFailure { error ->
                projectStatus = "بارگذاری پروژه ناموفق بود: ${error.message ?: "فایل نامعتبر"}"
            }
        }
    }


    val textureLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val result = runCatching {
                val source = context.contentResolver.openInputStream(uri) ?: error("تصویر قابل خواندن نیست")
                val bitmap = source.use { BitmapFactory.decodeStream(it) } ?: error("فایل تصویر معتبر نیست")
                val scale = minOf(1f, 1024f / maxOf(bitmap.width, bitmap.height).toFloat())
                val resized = if (scale < 1f) Bitmap.createScaledBitmap(
                    bitmap, (bitmap.width * scale).toInt().coerceAtLeast(1),
                    (bitmap.height * scale).toInt().coerceAtLeast(1), true
                ) else bitmap
                val bytes = ByteArrayOutputStream().use { output ->
                    check(resized.compress(Bitmap.CompressFormat.JPEG, 82, output)) { "فشرده‌سازی تصویر ناموفق بود" }
                    output.toByteArray()
                }
                require(bytes.size <= 2 * 1024 * 1024) { "حجم تصویر فشرده‌شده بیش از ۲ مگابایت است" }
                Base64.encodeToString(bytes, Base64.NO_WRAP)
            }
            result.onSuccess { encoded ->
                previewView[0]?.setSelectedTexture(encoded) { result ->
                    textureStatus = result
                } ?: run { textureStatus = "نمای سه‌بعدی هنوز آماده نیست." }
            }.onFailure { error ->
                textureStatus = "واردکردن تصویر ناموفق بود: ${error.message ?: "خطای نامشخص"}"
            }
        }
    }

    val exportGlbLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("model/gltf-binary")
    ) { uri ->
        if (uri != null) {
            previewView[0]?.exportProject { document ->
                val result = runCatching {
                    val bytes = GlbExporter.export(document)
                    val output = context.contentResolver.openOutputStream(uri)
                        ?: error("امکان ایجاد فایل GLB وجود ندارد")
                    output.use { it.write(bytes) }
                }
                projectStatus = result.fold(
                    onSuccess = { "خروجی GLB با موفقیت ذخیره شد؛ آماده ورود به Godot است." },
                    onFailure = { "ساخت GLB ناموفق بود: ${it.message ?: "خطای ناشناخته"}" }
                )
            } ?: run { projectStatus = "نمای سه‌بعدی هنوز آماده نیست." }
        }
    }

    MaterialTheme(colorScheme = darkColorScheme(primary = Accent, background = StudioBg, surface = Panel)) {
        Scaffold(
            containerColor = StudioBg,
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text("GameModel Studio", fontSize = 18.sp)
                            Text("ویرایشگر سه‌بعدی بازی", fontSize = 11.sp, color = Color.LightGray)
                        }
                    },
                    actions = {
                        IconButton(onClick = { exportGlbLauncher.launch("GameModelStudio.glb") }) {
                            Icon(Icons.Default.FileDownload, contentDescription = "Export")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Panel)
                )
            }
        ) { padding ->
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Text("نمای سه‌بعدی", color = Color.White, style = MaterialTheme.typography.titleMedium)
                    AndroidView(
                        factory = { context ->
                            ModelPreviewView(context).also { view ->
                                previewView[0] = view
                                view.onElementPicked = { pickedElement = it }
                                view.onMeshOperationResult = { meshOperationStatus = it }
                                view.onUvSnapshotChanged = { faceId, corners ->
                                    uvSelectedFaceId = faceId
                                    uvCorners = corners
                                }
                                view.onSelectionCountChanged = { selectedObjectCount = it }
                                view.onSelectedObjectsChanged = { selectedObjectIndices = it.toSet() }
                                view.onTextureMappingChanged = { scale, flipV ->
                                    textureScale = scale
                                    textureFlipV = flipV
                                }
                                view.setSelectionMode(selectionMode)
                                view.setMultiSelectEnabled(multiSelectEnabled)
                                view.setMultiElementSelectEnabled(multiElementSelectEnabled)
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(270.dp)
                    )
                }
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("مدیریت پروژه", color = Color.White)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { saveProjectLauncher.launch("GameModelStudio.gmscene.json") },
                                    modifier = Modifier.weight(1f)
                                ) { Text("ذخیره پروژه") }
                                Button(
                                    onClick = { openProjectLauncher.launch(arrayOf("application/json", "text/json", "application/octet-stream")) },
                                    modifier = Modifier.weight(1f)
                                ) { Text("بازکردن پروژه") }
                            }
                            Text(projectStatus, color = Accent, fontSize = 11.sp)
                            Text("فایل پروژه شامل هندسه قابل ویرایش، شناسه رأس‌ها و وجه‌ها و تبدیل مکانی اشیاء است.", color = Color.LightGray, fontSize = 11.sp)
                        }
                    }
                }
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("نماهای آماده دوربین", color = Color.White)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("Isometric", "Front", "Back", "Left", "Right", "Top").forEach { preset ->
                                    OutlinedButton(
                                        onClick = { previewView[0]?.setCameraPreset(preset) },
                                        contentPadding = PaddingValues(horizontal = 9.dp, vertical = 4.dp)
                                    ) {
                                        Text(when (preset) {
                                            "Isometric" -> "سه‌رخ"
                                            "Front" -> "جلو"
                                            "Back" -> "پشت"
                                            "Left" -> "چپ"
                                            "Right" -> "راست"
                                            else -> "بالا"
                                        }, fontSize = 11.sp)
                                    }
                                }
                            }
                            Text("شبکه کف و محورهای X قرمز، Y سبز و Z آبی در نمای سه‌بعدی فعال هستند.", color = Color.LightGray, fontSize = 11.sp)
                        }
                    }
                }
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("تاریخچه تغییر شکل", color = Color.White)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { previewView[0]?.undoTransform() }, modifier = Modifier.weight(1f)) {
                                    Text("↶ بازگشت")
                                }
                                OutlinedButton(onClick = { previewView[0]?.redoTransform() }, modifier = Modifier.weight(1f)) {
                                    Text("↷ تکرار")
                                }
                            }
                            Text("بازگشت و تکرار برای جابه‌جایی، چرخش و مقیاس‌دهی؛ حداکثر ۵۰ مرحله.", color = Color.LightGray, fontSize = 11.sp)
                        }
                    }
                }
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("حالت انتخاب هندسه", color = Color.White)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("Object", "Vertex", "Edge", "Face").forEach { mode ->
                                    FilterChip(
                                        selected = selectionMode == mode,
                                        onClick = {
                                            selectionMode = mode
                                            previewView[0]?.setSelectionMode(mode)
                                            pickedElement = "حالت انتخاب: $mode — روی مدل لمس کنید"
                                        },
                                        label = { Text(when (mode) {
                                            "Object" -> "شیء"
                                            "Vertex" -> "رأس"
                                            "Edge" -> "یال"
                                            else -> "وجه"
                                        }) }
                                    )
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                FilterChip(
                                    selected = multiSelectEnabled,
                                    onClick = {
                                        multiSelectEnabled = !multiSelectEnabled
                                        previewView[0]?.setMultiSelectEnabled(multiSelectEnabled)
                                        pickedElement = if (multiSelectEnabled) "انتخاب چندگانه فعال شد" else "انتخاب تکی فعال شد"
                                    },
                                    label = { Text("انتخاب چندگانه") }
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("$selectedObjectCount شیء انتخاب‌شده", color = Accent, fontSize = 11.sp)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                FilterChip(
                                    selected = multiElementSelectEnabled,
                                    onClick = {
                                        multiElementSelectEnabled = !multiElementSelectEnabled
                                        previewView[0]?.setMultiElementSelectEnabled(multiElementSelectEnabled)
                                        meshOperationStatus = if (multiElementSelectEnabled) "انتخاب چندگانه عناصر فعال شد" else "انتخاب تکی عناصر فعال شد"
                                    },
                                    label = { Text("انتخاب چندگانه رأس/یال/وجه") }
                                )
                            }
                            Text("انتخاب فعلی: $pickedElement", color = Accent, fontSize = 12.sp)
                            Text(
                                if (multiSelectEnabled) "در حالت انتخاب چندگانه، روی اشیای صحنه ضربه بزنید تا به مجموعه اضافه یا از آن حذف شوند؛ ابزارهای تبدیل روی همه اعمال می‌شوند."
                                else "برای انتخاب، یک بار روی مدل ضربه بزنید؛ برای چرخش دوربین انگشت را بکشید.",
                                color = Color.LightGray,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("ویرایش مستقیم هندسه", color = Color.White)
                            Text("فاصله Extrude: ${"%.2f".format(extrudeDistance)}", color = Color.LightGray, fontSize = 12.sp)
                            Slider(
                                value = extrudeDistance,
                                onValueChange = { extrudeDistance = it },
                                valueRange = -1f..1f
                            )
                            Text("مقدار Inset: ${"%.2f".format(insetAmount)}", color = Color.LightGray, fontSize = 12.sp)
                            Slider(
                                value = insetAmount,
                                onValueChange = { insetAmount = it },
                                valueRange = 0.02f..0.45f
                            )
                            Text("مقدار Bevel: ${"%.2f".format(bevelAmount)}", color = Color.LightGray, fontSize = 12.sp)
                            Slider(
                                value = bevelAmount,
                                onValueChange = { bevelAmount = it },
                                valueRange = 0.02f..0.45f
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        val distance = if (extrudeDistance >= 0f) maxOf(0.02f, extrudeDistance) else minOf(-0.02f, extrudeDistance)
                                        previewView[0]?.extrudeSelectedFace(distance)
                                    },
                                    modifier = Modifier.weight(1f)
                                ) { Text("Extrude وجه") }
                                OutlinedButton(
                                    onClick = { previewView[0]?.insetSelectedFace(insetAmount) },
                                    modifier = Modifier.weight(1f)
                                ) { Text("Inset وجه") }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(
                                    onClick = { previewView[0]?.bevelSelectedEdge(bevelAmount) },
                                    modifier = Modifier.weight(1f)
                                ) { Text("Bevel یال") }
                                OutlinedButton(
                                    onClick = { previewView[0]?.mergeSelectedVertexWithNearest() },
                                    modifier = Modifier.weight(1f)
                                ) { Text("Merge رأس با همسایه") }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(
                                    onClick = { previewView[0]?.deleteSelectedVertices() },
                                    modifier = Modifier.weight(1f)
                                ) { Text("حذف رأس‌های انتخابی") }
                                OutlinedButton(
                                    onClick = { previewView[0]?.mergeSelectedVertices() },
                                    modifier = Modifier.weight(1f)
                                ) { Text("Merge رأس‌های انتخابی") }
                                OutlinedButton(
                                    onClick = { previewView[0]?.deleteSelectedFaces() },
                                    modifier = Modifier.weight(1f)
                                ) { Text("حذف وجه‌های انتخابی") }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(onClick = { previewView[0]?.undoGeometry() }, modifier = Modifier.weight(1f)) {
                                    Text("↶ بازگشت هندسه")
                                }
                                OutlinedButton(onClick = { previewView[0]?.redoGeometry() }, modifier = Modifier.weight(1f)) {
                                    Text("↷ تکرار هندسه")
                                }
                            }
                            Text(
                                "برای انتخاب چندگانه، گزینه مربوطه را روشن و چند رأس/یال/وجه را لمس کنید. Merge چند رأس به حداقل دو رأس متصل نیاز دارد؛ حذف وجه‌ها رأس‌های بدون استفاده را نیز پاک می‌کند.",
                                color = Color.LightGray,
                                fontSize = 11.sp
                            )
                            Text(meshOperationStatus, color = Accent, fontSize = 12.sp)
                        }
                    }
                }
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("ابزارهای سریع", color = Color.White, modifier = Modifier.weight(1f))
                        Text("$objectCount شیء", color = Accent, fontSize = 12.sp)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("انتخاب", "جابجایی", "چرخش", "مقیاس").forEach { tool ->
                            FilterChip(selected = selectedTool == tool, onClick = { selectedTool = tool; previewView[0]?.setTool(tool) }, label = { Text(tool) })
                        }
                    }
                    Text("حرکت محدود به محور", color = Color.LightGray, fontSize = 11.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("X", "Y", "Z").forEach { axis ->
                            val axisTool = "جابجایی $axis"
                            FilterChip(
                                selected = selectedTool == axisTool,
                                onClick = { selectedTool = axisTool; previewView[0]?.setTool(axisTool) },
                                label = { Text(axis) }
                            )
                        }
                    }
                    Text("چرخش محدود به محور", color = Color.LightGray, fontSize = 11.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("X", "Y", "Z").forEach { axis ->
                            val axisTool = "چرخش $axis"
                            FilterChip(
                                selected = selectedTool == axisTool,
                                onClick = { selectedTool = axisTool; previewView[0]?.setTool(axisTool) },
                                label = { Text(axis) }
                            )
                        }
                    }
                    Text("مقیاس‌دهی محدود به محور", color = Color.LightGray, fontSize = 11.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("X", "Y", "Z").forEach { axis ->
                            val axisTool = "مقیاس $axis"
                            FilterChip(
                                selected = selectedTool == axisTool,
                                onClick = { selectedTool = axisTool; previewView[0]?.setTool(axisTool) },
                                label = { Text(axis) }
                            )
                        }
                    }
                }
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("فهرست اشیای صحنه", color = Color.White)
                            sceneItems.forEachIndexed { index, name ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    FilterChip(
                                        selected = if (multiSelectEnabled) index in selectedObjectIndices else selectedIndex == index,
                                        onClick = {
                                            selectedIndex = index
                                            selectedObject = name
                                            if (multiSelectEnabled) previewView[0]?.toggleObjectSelection(index)
                                            else previewView[0]?.selectObject(index)
                                        },
                                        label = { Text("${index + 1}. $name") }
                                    )
                                }
                            }
                            Text("شیء فعال: ${selectedIndex + 1} - $selectedObject", color = Accent, fontSize = 12.sp)
                            if (multiSelectEnabled) {
                                Text("تبدیل گروهی حول مبدأ هر شیء انجام می‌شود؛ برای تغییر مجموعه، انتخاب چندگانه را روشن نگه دارید.", color = Color.LightGray, fontSize = 11.sp)
                            }
                        }
                    }
                }
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("افزودن شکل پایه", color = Color.White)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("Cube", "Sphere", "Cylinder").forEach { shape ->
                                    OutlinedButton(onClick = { selectedObject = shape; objectCount++; sceneItems.add(shape); selectedIndex = sceneItems.lastIndex; previewView[0]?.addPrimitive(shape) }) { Text(shape) }
                                }
                            }
                            Text("انتخاب فعلی: $selectedObject", color = Accent, fontSize = 12.sp)
                        }
                    }
                }
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("هوش مصنوعی", color = Color.White)
                            Text("تولید مدل سه‌بعدی از توضیح متنی؛ اتصال به سرویس تولید مدل در مرحله یکپارچه‌سازی انجام می‌شود.", color = Color.LightGray, fontSize = 12.sp)
                            OutlinedButton(onClick = { selectedTool = "تولید با هوش مصنوعی" }) {
                                Icon(Icons.Default.Add, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("ساخت مدل با متن")
                            }
                        }
                    }
                }
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("نقشه UV مدل", color = Color.White)
                            Text("برای هر وجه یک جزیره UV مستقل و مسطح در محدوده ۰ تا ۱ ساخته می‌شود. این عملیات از بازگشت/تکرار هندسه نیز پشتیبانی می‌کند.", color = Color.LightGray, fontSize = 11.sp)
                            Button(onClick = { previewView[0]?.generatePlanarUvs() }, modifier = Modifier.fillMaxWidth()) {
                                Text("ساخت UV خودکار برای شیء انتخاب‌شده")
                            }
                            Text(meshOperationStatus, color = Accent, fontSize = 12.sp)
                        }
                    }
                }
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("ویرایش UV وجه انتخاب‌شده", color = Color.White)
                            Text(if (uvMoveIslandMode) "حالت جابه‌جایی جزیره: وجه انتخاب‌شده را بکشید" else "نقشه دوبعدی UV — برای جابه‌جایی گوشه‌ها آن‌ها را لمس و بکشید", color = Color.White)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = uvMoveIslandMode,
                                    onClick = { uvMoveIslandMode = !uvMoveIslandMode; uvDraggedVertexId = null },
                                    label = { Text(if (uvMoveIslandMode) "جابه‌جایی جزیره: روشن" else "جابه‌جایی جزیره: خاموش") }
                                )
                                FilterChip(
                                    selected = uvGroupSelectMode,
                                    onClick = {
                                        uvGroupSelectMode = !uvGroupSelectMode
                                        uvSelectedFaceIds = uvSelectedFaceIds.ifEmpty { setOfNotNull(uvSelectedFaceId) }
                                    },
                                    label = { Text(if (uvGroupSelectMode) "انتخاب گروهی: روشن" else "انتخاب گروهی: خاموش") }
                                )
                            }
                            if (uvGroupSelectMode) {
                                Text("برای افزودن یا برداشتن جزیره‌ها، روی آن‌ها ضربه بزنید؛ سپس حالت جابه‌جایی را روشن و یکی از آن‌ها را بکشید.",
                                    color = Color.LightGray, fontSize = 11.sp)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        val targets = uvSelectedFaceIds.ifEmpty { setOfNotNull(uvSelectedFaceId) }
                                        uvLockedFaceIds = uvLockedFaceIds + targets
                                    },
                                    enabled = uvSelectedFaceIds.isNotEmpty() || uvSelectedFaceId != null,
                                    modifier = Modifier.weight(1f)
                                ) { Text("قفل جزیره‌های انتخابی") }
                                OutlinedButton(
                                    onClick = {
                                        val targets = uvSelectedFaceIds.ifEmpty { setOfNotNull(uvSelectedFaceId) }
                                        uvLockedFaceIds = uvLockedFaceIds - targets
                                    },
                                    enabled = uvSelectedFaceIds.any { it in uvLockedFaceIds } || uvSelectedFaceId in uvLockedFaceIds,
                                    modifier = Modifier.weight(1f)
                                ) { Text("بازکردن قفل") }
                            }
                            Text(
                                "قفل‌ها فقط در همین نشست فعال‌اند. جزیره‌های قفل‌شده قابل انتخاب‌اند اما ویرایش و جابه‌جایی روی آن‌ها انجام نمی‌شود.",
                                color = Color.LightGray, fontSize = 10.sp
                            )
                            Canvas(
                                modifier = Modifier.fillMaxWidth().height(190.dp)
                                    .background(Color(0xFF101722), RoundedCornerShape(8.dp))
                                    .pointerInput(uvCorners, uvGroupSelectMode) {
                                        detectTapGestures { touch ->
                                            val left = 12f
                                            val top = 10f
                                            val mapSize = minOf(size.width - 24f, size.height - 20f)
                                            val faceId = findUvFaceAtPoint(uvCorners, touch.x, touch.y, left, top, mapSize)
                                            if (faceId != null) {
                                                uvSelectedFaceId = faceId
                                                uvSelectedFaceIds = if (uvGroupSelectMode) {
                                                    if (faceId in uvSelectedFaceIds) uvSelectedFaceIds - faceId
                                                    else uvSelectedFaceIds + faceId
                                                } else setOf(faceId)
                                            }
                                        }
                                    }
                                    .pointerInput(uvSelectedFaceId, uvMoveIslandMode, uvSelectedFaceIds) {
                                        detectDragGestures(
                                            onDragStart = { touch ->
                                                val faceId = uvSelectedFaceId
                                                val movingIds = uvSelectedFaceIds.ifEmpty { setOfNotNull(faceId) }
                                                if (uvMoveIslandMode && movingIds.isNotEmpty() && movingIds.none { it in uvLockedFaceIds }) {
                                                    uvDraggedVertexId = -1
                                                    previewView[0]?.beginUvCornerDrag()
                                                } else if (faceId != null && faceId !in uvLockedFaceIds) {
                                                    val left = 12f
                                                    val top = 10f
                                                    val mapSize = minOf(size.width - 24f, size.height - 20f)
                                                    val nearest = uvCorners.filter { it.faceId == faceId }.minByOrNull { uv ->
                                                        val x = left + uv.u * mapSize
                                                        val y = top + (1f - uv.v) * mapSize
                                                        (x - touch.x) * (x - touch.x) + (y - touch.y) * (y - touch.y)
                                                    }
                                                    if (nearest != null) {
                                                        val x = left + nearest.u * mapSize
                                                        val y = top + (1f - nearest.v) * mapSize
                                                        val distance = kotlin.math.hypot(x - touch.x, y - touch.y)
                                                        uvDraggedVertexId = if (distance <= 26f) nearest.vertexId else null
                                                        if (uvDraggedVertexId != null) previewView[0]?.beginUvCornerDrag()
                                                    }
                                                }
                                            },
                                            onDragEnd = {
                                                if (uvDraggedVertexId != null) previewView[0]?.endUvCornerDrag()
                                                uvDraggedVertexId = null
                                            },
                                            onDragCancel = {
                                                if (uvDraggedVertexId != null) previewView[0]?.endUvCornerDrag()
                                                uvDraggedVertexId = null
                                            },
                                            onDrag = { change, dragAmount ->
                                                val faceId = uvSelectedFaceId
                                                val movingIds = uvSelectedFaceIds.ifEmpty { setOfNotNull(faceId) }
                                                val vertexId = uvDraggedVertexId
                                                if (vertexId != null && ((uvMoveIslandMode && movingIds.isNotEmpty() && movingIds.none { it in uvLockedFaceIds }) || (faceId != null && faceId !in uvLockedFaceIds))) {
                                                    change.consume()
                                                    val mapSize = minOf(size.width - 24f, size.height - 20f).coerceAtLeast(1f)
                                                    if (uvMoveIslandMode && vertexId == -1) {
                                                        previewView[0]?.translateSelectedUvIslands(movingIds, dragAmount.x / mapSize, -dragAmount.y / mapSize)
                                                    } else if (faceId != null) {
                                                        val left = 12f
                                                        val top = 10f
                                                        val u = ((change.position.x - left) / mapSize).coerceIn(0f, 1f)
                                                        val v = (1f - (change.position.y - top) / mapSize).coerceIn(0f, 1f)
                                                        previewView[0]?.setSelectedFaceCornerUv(faceId, vertexId, u, v)
                                                    }
                                                }
                                            }
                                        )
                                    }
                            ) {
                                val left = 12f
                                val top = 10f
                                val mapSize = minOf(this.size.width - 24f, this.size.height - 20f)
                                for (step in 0..4) {
                                    val x = left + mapSize * step / 4f
                                    val y = top + mapSize * step / 4f
                                    drawLine(Color(0xFF334155), Offset(x, top), Offset(x, top + mapSize), 1f)
                                    drawLine(Color(0xFF334155), Offset(left, y), Offset(left + mapSize, y), 1f)
                                }
                                drawRect(
                                    color = Color(0xFF64748B),
                                    topLeft = Offset(left, top),
                                    size = androidx.compose.ui.geometry.Size(mapSize, mapSize),
                                    style = Stroke(width = 1.5f)
                                )
                                uvCorners.groupBy { it.faceId }.forEach { (faceId, corners) ->
                                    if (corners.size >= 3) {
                                        val path = Path()
                                        corners.forEachIndexed { index, uv ->
                                            val point = Offset(left + uv.u * mapSize, top + (1f - uv.v) * mapSize)
                                            if (index == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
                                        }
                                        path.close()
                                        drawPath(
                                            path = path,
                                            color = if (faceId in uvLockedFaceIds) Color(0xFFE5A04B) else if (faceId in uvSelectedFaceIds || faceId == uvSelectedFaceId) Accent else Color(0xFF8A9AAF),
                                            style = Stroke(width = if (faceId in uvLockedFaceIds || faceId in uvSelectedFaceIds || faceId == uvSelectedFaceId) 3f else 1.4f)
                                        )
                                        if (faceId in uvSelectedFaceIds || faceId == uvSelectedFaceId) corners.forEach { uv ->
                                            val point = Offset(left + uv.u * mapSize, top + (1f - uv.v) * mapSize)
                                            drawCircle(
                                                color = if (uv.vertexId == uvDraggedVertexId) Color.Yellow else Color.White,
                                                radius = if (uv.vertexId == uvDraggedVertexId) 6f else 4f,
                                                center = point
                                            )
                                        }
                                    }
                                }
                            }
                            Text(
                                if (uvSelectedFaceId == null) "برای دیدن جزیره فعال، حالت Face را انتخاب و یک وجه را لمس کنید."
                                else "وجه انتخاب‌شده: $uvSelectedFaceId  •  تعداد گوشه‌های UV: ${uvCorners.count { it.faceId == uvSelectedFaceId }}",
                                color = Accent,
                                fontSize = 11.sp
                            )

                            Text("ابتدا حالت انتخاب را روی Face بگذارید و یک وجه را لمس کنید. سپس مقیاس و جابه‌جایی مختصات همان جزیره UV را تنظیم و اعمال کنید.", color = Color.LightGray, fontSize = 11.sp)
                            Text("مقیاس جزیره: ${"%.2f".format(uvFaceScale)}×", color = Color.LightGray, fontSize = 11.sp)
                            Slider(value = uvFaceScale, onValueChange = { uvFaceScale = it }, valueRange = 0.1f..3f)
                            Text("جابجایی U: ${"%.2f".format(uvOffsetU)}", color = Color.LightGray, fontSize = 11.sp)
                            Slider(value = uvOffsetU, onValueChange = { uvOffsetU = it }, valueRange = -1f..1f)
                            Text("جابجایی V: ${"%.2f".format(uvOffsetV)}", color = Color.LightGray, fontSize = 11.sp)
                            Slider(value = uvOffsetV, onValueChange = { uvOffsetV = it }, valueRange = -1f..1f)
                            Text("چرخش جزیره: ${"%.0f".format(uvRotationDegrees)}°", color = Color.LightGray, fontSize = 11.sp)
                            Slider(
                                value = uvRotationDegrees,
                                onValueChange = { uvRotationDegrees = it },
                                valueRange = -180f..180f
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { previewView[0]?.rotateSelectedFaceUvs(uvRotationDegrees) },
                                    enabled = uvSelectedFaceId != null && uvSelectedFaceId !in uvLockedFaceIds,
                                    modifier = Modifier.weight(1f)
                                ) { Text("چرخاندن UV") }
                                OutlinedButton(
                                    onClick = { uvRotationDegrees = 0f },
                                    modifier = Modifier.weight(1f)
                                ) { Text("صفرکردن زاویه") }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = {
                                    previewView[0]?.transformSelectedFaceUvs(uvFaceScale, uvOffsetU, uvOffsetV)
                                }, enabled = uvSelectedFaceId != null && uvSelectedFaceId !in uvLockedFaceIds, modifier = Modifier.weight(1f)) { Text("اعمال روی وجه") }
                                OutlinedButton(onClick = {
                                    uvFaceScale = 1f; uvOffsetU = 0f; uvOffsetV = 0f
                                }, modifier = Modifier.weight(1f)) { Text("بازنشانی تنظیمات") }
                            }
                            Text("فاصله بین جزیره‌ها: ${"%.3f".format(uvPackingPadding)}", color = Color.LightGray, fontSize = 11.sp)
                            Slider(
                                value = uvPackingPadding,
                                onValueChange = { uvPackingPadding = it },
                                valueRange = 0.001f..0.03f
                            )
                            Button(
                                onClick = { previewView[0]?.packSelectedObjectUvs(uvPackingPadding) },
                                enabled = uvLockedFaceIds.isEmpty(),
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("چیدمان خودکار جزیره‌های UV") }
                            Text("چیدمان خودکار همه جزیره‌های شیء را داخل محدوده ۰ تا ۱ مرتب می‌کند. ویرایش‌ها در تاریخچه بازگشت/تکرار ثبت می‌شوند.", color = Color.LightGray, fontSize = 10.sp)
                        }
                    }
                }
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("بافت تصویری", color = Color.White)
                            Text("تصویر PNG یا JPG انتخاب کنید. تصویر به JPEG فشرده و داخل فایل پروژه ذخیره می‌شود؛ محدودیت اندازه ۱۰۲۴ پیکسل و ۲ مگابایت.", color = Color.LightGray, fontSize = 11.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { textureLauncher.launch(arrayOf("image/png", "image/jpeg", "image/webp")) }, modifier = Modifier.weight(1f)) {
                                    Text("واردکردن تصویر")
                                }
                                OutlinedButton(onClick = {
                                    previewView[0]?.setSelectedTexture(null) { result -> textureStatus = result }
                                }, modifier = Modifier.weight(1f)) { Text("حذف بافت") }
                            }
                            Text("مقیاس بافت: ${"%.2f".format(textureScale)}×", color = Color.LightGray, fontSize = 11.sp)
                            Slider(
                                value = textureScale,
                                onValueChange = { value ->
                                    textureScale = value
                                    previewView[0]?.setTextureMapping(textureScale, textureFlipV)
                                },
                                valueRange = 0.25f..4f
                            )
                            FilterChip(
                                selected = textureFlipV,
                                onClick = {
                                    textureFlipV = !textureFlipV
                                    previewView[0]?.setTextureMapping(textureScale, textureFlipV)
                                },
                                label = { Text("وارون‌کردن عمودی بافت") }
                            )
                            Text("این تنظیمات در پروژه ذخیره و همراه خروجی GLB صادر می‌شوند.", color = Color.LightGray, fontSize = 10.sp)
                            Text(textureStatus, color = Accent, fontSize = 11.sp)
                        }
                    }
                }
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("مواد و ظاهر شیء انتخاب‌شده", color = Color.White)
                            Text("رنگ و ویژگی‌های PBR برای هر شیء جداگانه ذخیره و در خروجی GLB صادر می‌شوند.", color = Color.LightGray, fontSize = 11.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("فیروزه‌ای", "قرمز", "آبی").forEach { preset ->
                                    FilterChip(
                                        selected = selectedMaterial == preset,
                                        onClick = { selectedMaterial = preset; previewView[0]?.setSelectedMaterial(preset) },
                                        label = { Text(preset) }
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("سبز", "طلایی", "فلزی").forEach { preset ->
                                    FilterChip(
                                        selected = selectedMaterial == preset,
                                        onClick = { selectedMaterial = preset; previewView[0]?.setSelectedMaterial(preset) },
                                        label = { Text(preset) }
                                    )
                                }
                            }
                        }
                    }
                }
                item {
                    Button(onClick = { exportGlbLauncher.launch("GameModelStudio.glb") }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.FileDownload, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("خروجی واقعی GLB برای Godot")
                    }
                    Text("بخش انتخاب‌شده: $selectedTool", color = Color.Gray, fontSize = 11.sp)
                }
            }
        }
    }
}
