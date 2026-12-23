@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package com.example.filemanager.ui

import android.content.Intent
import android.os.Environment
import android.os.StatFs
import android.speech.RecognizerIntent
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import java.io.File
import kotlinx.coroutines.*

private val R16 = RoundedCornerShape(16.dp)

private data class Scan(val used: Long = 0, val total: Long = 1,
    val sizes: Map<Category, Long> = emptyMap(), val recent: List<File> = emptyList())

private fun scan(root: File): Scan {
    val stat = StatFs(root.path)
    val files = root.walkTopDown().onEnter { it.name != "Android" }.filter { it.isFile }.toList()
    val sizes = files.mapNotNull { f -> categoryOf(f)?.let { it to f.length() } }
        .groupBy({ it.first }, { it.second }).mapValues { it.value.sum() }
    val recent = (root.listFiles()?.filter { it.isDirectory && !it.isHidden }.orEmpty() + files)
        .sortedByDescending { it.lastModified() }.take(20)
    return Scan(stat.totalBytes - stat.availableBytes, stat.totalBytes, sizes, recent)
}

@Composable
fun HomeScreen() {
    val context = LocalContext.current
    val root = remember { Environment.getExternalStorageDirectory() }
    var data by remember { mutableStateOf(Scan()) }
    var version by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var grid by remember { mutableStateOf(false) }
    var newFolder by remember { mutableStateOf<String?>(null) }
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { version++ }
    LaunchedEffect(version) { data = withContext(Dispatchers.IO) { scan(root) } }
    val voice = rememberLauncherForActivityResult(StartActivityForResult()) {
        it.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { s -> query = s }
    }
    val shown = data.recent.filter { it.name.contains(query, ignoreCase = true) }

    ModalNavigationDrawer(drawerState = drawer, drawerContent = {
        ModalDrawerSheet {
            Text("الأدوات", Modifier.padding(24.dp), style = MaterialTheme.typography.titleLarge)
            listOf("محلل التخزين", "الملفات المكررة", "مدير التطبيقات", "خادم FTP").forEach {
                NavigationDrawerItem(label = { Text("$it (قريباً)") }, selected = false, onClick = {})
            }
        }
    }) {
        Scaffold(
            topBar = {
                CenterAlignedTopAppBar(
                    title = { Text("إدارة الملفات") },
                    navigationIcon = { Btn(Icons.Outlined.Menu, "القائمة") { scope.launch { drawer.open() } } },
                    actions = {
                        Btn(Icons.Outlined.AccountCircle, "الحساب") {}
                        Btn(Icons.Outlined.Settings, "الإعدادات") {}
                    })
            },
            floatingActionButtonPosition = FabPosition.End, // end = left in RTL
            floatingActionButton = {
                FloatingActionButton({ newFolder = "" }, shape = R16,
                    containerColor = Color(0xFF2D5A9E), contentColor = Color.White) {
                    Icon(Icons.Outlined.CreateNewFolder, "مجلد جديد")
                }
            },
            bottomBar = {
                NavigationBar(containerColor = Card1) {
                    listOf("الرئيسية" to Icons.Outlined.Home, "التخزين" to Icons.Outlined.Storage,
                        "المفضلة" to Icons.Outlined.StarBorder, "الإعدادات" to Icons.Outlined.Settings)
                        .forEachIndexed { i, (label, icon) ->
                            NavigationBarItem(selected = i == 1, onClick = {},
                                icon = { Icon(icon, null) }, label = { Text(label) })
                        }
                }
            }
        ) { pad ->
            LazyColumn(Modifier.padding(pad).padding(horizontal = 16.dp),
                contentPadding = PaddingValues(bottom = 88.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextField(query, { query = it }, Modifier.weight(1f), singleLine = true,
                            shape = CircleShape,
                            placeholder = { Text("ابحث في الملفات والمجلدات", maxLines = 1, fontSize = 13.sp) },
                            leadingIcon = { Icon(Icons.Outlined.Search, null) },
                            trailingIcon = { Btn(Icons.Outlined.Mic, "بحث صوتي") {
                                runCatching { voice.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar")) }
                            } },
                            colors = TextFieldDefaults.colors(focusedContainerColor = Card1, unfocusedContainerColor = Card1,
                                focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent))
                        Row(Modifier.background(Card1, CircleShape)) {
                            Btn(Icons.Outlined.GridView, "شبكة", if (grid) Blue else Muted) { grid = true }
                            Btn(Icons.Outlined.ViewList, "قائمة", if (!grid) Blue else Muted) { grid = false }
                        }
                    }
                }
                item { StorageCard(data) }
                items(Category.entries.chunked(3)) { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { c -> Tile(c.label, c.icon, c.color, Modifier.weight(1f)) }
                    }
                }
                item { Text("المجلدات والملفات الأخيرة", style = MaterialTheme.typography.titleMedium) }
                if (grid) items(shown.chunked(3)) { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { Tile(it.name, iconFor(it), colorFor(it), Modifier.weight(1f)) }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                } else items(shown, key = { it.path }) { FileRow(it) }
            }
        }
    }
    newFolder?.let { name ->
        AlertDialog(onDismissRequest = { newFolder = null },
            title = { Text("مجلد جديد") },
            text = { OutlinedTextField(name, { newFolder = it }, singleLine = true) },
            confirmButton = {
                TextButton(enabled = name.isNotBlank() && '/' !in name, onClick = {
                    val ok = File(root, name).mkdir()
                    if (!ok) android.widget.Toast.makeText(context, "تعذر إنشاء المجلد", 0).show()
                    newFolder = null; version++
                }) { Text("إنشاء") }
            })
    }
}

@Composable
private fun Btn(icon: ImageVector, label: String, tint: Color = Muted, onClick: () -> Unit) =
    IconButton(onClick) { Icon(icon, label, tint = tint) }

@Composable
private fun Badge(icon: ImageVector, color: Color, shape: androidx.compose.ui.graphics.Shape) =
    Box(Modifier.size(44.dp).background(color.copy(alpha = .16f), shape), Alignment.Center) {
        Icon(icon, null, tint = color)
    }

@Composable
private fun Tile(label: String, icon: ImageVector, color: Color, modifier: Modifier) =
    Column(modifier.background(Card1, R16).border(1.dp, Line, R16).padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Badge(icon, color, CircleShape)
        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp)
    }

@Composable
private fun StorageCard(data: Scan) {
    val context = LocalContext.current
    fun size(b: Long) = Formatter.formatShortFileSize(context, b)
    val legend = listOf(
        Triple("المستندات", Category.DOCS.color, data.sizes[Category.DOCS] ?: 0L),
        Triple("الصور", Category.IMAGE.color, data.sizes[Category.IMAGE] ?: 0L),
        Triple("الفيديوهات", Category.VIDEO.color, data.sizes[Category.VIDEO] ?: 0L),
        Triple("الموسيقى", Category.MUSIC.color, data.sizes[Category.MUSIC] ?: 0L))
    Column(Modifier.fillMaxWidth().background(Card1, R16).border(1.dp, Line, R16).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            CircularProgressIndicator(progress = { data.used.toFloat() / data.total },
                modifier = Modifier.size(56.dp), strokeWidth = 6.dp, trackColor = Line)
            Column {
                Text("التخزين الداخلي", style = MaterialTheme.typography.titleMedium)
                Text("${size(data.used)} / ${size(data.total)}", color = Muted)
            }
        }
        Row(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(Line)) {
            legend.forEach { (_, color, bytes) ->
                val part = bytes.toFloat() / data.total
                if (part > 0) Box(Modifier.weight(part).fillMaxHeight().background(color))
            }
            val rest = 1f - legend.sumOf { it.third }.toFloat() / data.total
            if (rest > 0) Spacer(Modifier.weight(rest))
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            legend.forEach { (label, color, _) -> Text("● $label", color = color, fontSize = 11.sp) }
        }
    }
}

@Composable
private fun FileRow(file: File) {
    val context = LocalContext.current
    val detail = remember(file.path, file.lastModified()) {
        val info = if (file.isDirectory) "${file.list()?.size ?: 0} عنصر"
            else Formatter.formatShortFileSize(context, file.length())
        "$info • ${DateUtils.getRelativeTimeSpanString(file.lastModified())}"
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Badge(iconFor(file), colorFor(file), RoundedCornerShape(10.dp))
        Column(Modifier.weight(1f)) {
            Text(file.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, color = Muted, fontSize = 12.sp)
        }
        Btn(Icons.Outlined.MoreVert, "خيارات") {}
    }
}
