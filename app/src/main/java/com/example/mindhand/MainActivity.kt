package com.example.mindhand

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import coil.compose.rememberAsyncImagePainter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : ComponentActivity() {

    external fun loadModel(modelPath: String, vocabPath: String): Boolean
    external fun recognizeHandwritingFromNative(pixelData: FloatArray): String

    lateinit var dbHelper: DatabaseHelper

    companion object {
        init {
            try {
                System.loadLibrary("fbjni")
                System.loadLibrary("pytorch_jni_lite")
                System.loadLibrary("imagecapturefromcamera") // Keep the library name same as CMakeLists
            } catch (e: UnsatisfiedLinkError) {
                Log.e("MindHandNDK", "Load Error: ${e.message}")
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        dbHelper = DatabaseHelper(this)

        val modelPath = getAssetFilePath(this, "handwriting_model.ptl")
        val vocabPath = getAssetFilePath(this, "vocab.txt")
        loadModel(modelPath, vocabPath)

        setContent {
            MindHandApp(dbHelper, this)
        }
    }

    private fun getAssetFilePath(context: Context, assetName: String): String {
        val file = File(context.filesDir, assetName)
        if (file.exists() && file.length() > 0) return file.absolutePath
        try {
            context.assets.open(assetName).use { input ->
                FileOutputStream(file).use { output -> input.copyTo(output) }
            }
        } catch (e: Exception) { Log.e("MindHand", "Asset error") }
        return file.absolutePath
    }
}

// --- SQL ARCHIVE ---
data class ArchiveItem(val id: Int, val path: String, val result: String, val date: String)

class DatabaseHelper(context: Context) : SQLiteOpenHelper(context, "MindHandDB", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE history (id INTEGER PRIMARY KEY AUTOINCREMENT, image_path TEXT, result_text TEXT, created_at DATETIME DEFAULT CURRENT_TIMESTAMP)")
    }
    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) {}

    fun insertResult(path: String, text: String) {
        val db = writableDatabase
        val values = ContentValues().apply {
            put("image_path", path)
            put("result_text", text)
        }
        db.insert("history", null, values)
    }

    fun deleteItem(id: Int) {
        writableDatabase.delete("history", "id=?", arrayOf(id.toString()))
    }

    fun getHistory(): List<ArchiveItem> {
        val list = mutableListOf<ArchiveItem>()
        val cursor = readableDatabase.rawQuery("SELECT * FROM history ORDER BY id DESC", null)
        if (cursor.moveToFirst()) {
            do {
                list.add(ArchiveItem(cursor.getInt(0), cursor.getString(1), cursor.getString(2), cursor.getString(3)))
            } while (cursor.moveToNext())
        }
        cursor.close()
        return list
    }
}

// --- UI SCREENS ---

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MindHandApp(dbHelper: DatabaseHelper, activity: MainActivity) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var singleUri by remember { mutableStateOf<Uri>(Uri.EMPTY) }
    var batchUris by remember { mutableStateOf<List<Uri>>(emptyList()) }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Edit, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("MindHand", fontWeight = FontWeight.Black)
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(selected = selectedTab == 0, onClick = { selectedTab = 0 }, icon = { Icon(Icons.Default.Build, "Capture") }, label = { Text("Capture") })
                NavigationBarItem(selected = selectedTab == 1, onClick = { selectedTab = 1 }, icon = { Icon(Icons.Default.AddCircle, "Batch") }, label = { Text("Batch") })
                NavigationBarItem(selected = selectedTab == 2, onClick = { selectedTab = 2 }, icon = { Icon(Icons.Default.List, "Archive") }, label = { Text("Archive") })
            }
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding)) {
            when (selectedTab) {
                0 -> CaptureScreen(singleUri, dbHelper, activity) { singleUri = it }
                1 -> BatchScreen(batchUris, dbHelper, activity) { batchUris = it }
                2 -> ArchiveScreen(dbHelper)
            }
        }
    }
}

@Composable
fun CaptureScreen(uri: Uri, dbHelper: DatabaseHelper, activity: MainActivity, onUpdate: (Uri) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var resultText by remember { mutableStateOf("") }
    var isProcessing by remember { mutableStateOf(false) }

    val tempFile = remember { context.createImageFile() }
    val cameraUri = remember { FileProvider.getUriForFile(context, "com.example.mindhand.provider", tempFile) }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        if (success) onUpdate(cameraUri)
    }
    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) {
        if (it != null) onUpdate(it)
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("Handwriting Input", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

        Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 12.dp).clip(RoundedCornerShape(12.dp)).background(ComposeColor.DarkGray), contentAlignment = Alignment.Center) {
            if (uri != Uri.EMPTY) {
                Image(painter = rememberAsyncImagePainter(uri), contentDescription = null, modifier = Modifier.fillMaxSize())
            } else {
                Text("No Image Selected", color = ComposeColor.White)
            }
        }

        if (resultText.isNotEmpty()) {
            Card(Modifier.fillMaxWidth().padding(bottom = 8.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Text(resultText, Modifier.padding(16.dp), fontWeight = FontWeight.Bold)
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { cameraLauncher.launch(cameraUri) }, Modifier.weight(1f)) { Text("Camera") }
            OutlinedButton(onClick = { galleryLauncher.launch("image/*") }, Modifier.weight(1f)) { Text("Gallery") }
        }

        Button(
            onClick = {
                isProcessing = true
                scope.launch {
                    val result = withContext(Dispatchers.Default) { activity.recognizeHandwritingFromNative(FloatArray(0)) }
                    dbHelper.insertResult(uri.toString(), result)
                    resultText = result
                    isProcessing = false
                }
            },
            Modifier.fillMaxWidth().padding(top = 8.dp),
            enabled = uri != Uri.EMPTY && !isProcessing
        ) {
            if (isProcessing) CircularProgressIndicator(modifier = Modifier.size(24.dp), color = ComposeColor.White)
            else Text("Analyze Handwriting")
        }
    }
}

@Composable
fun BatchScreen(uris: List<Uri>, dbHelper: DatabaseHelper, activity: MainActivity, onUpdate: (List<Uri>) -> Unit) {
    val scope = rememberCoroutineScope()
    var batchResult by remember { mutableStateOf("") }
    val pickLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { onUpdate(it) }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("Batch Processing", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(vertical = 8.dp)) {
            items(uris) { uri ->
                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        AsyncImage(model = uri, contentDescription = null, modifier = Modifier.size(60.dp).clip(RoundedCornerShape(4.dp)))
                        Text("Ready for analysis", Modifier.padding(start = 12.dp))
                    }
                }
            }
        }

        if (batchResult.isNotEmpty()) {
            Card(Modifier.fillMaxWidth().padding(bottom = 8.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                Text(batchResult, Modifier.padding(16.dp), fontWeight = FontWeight.Bold)
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { pickLauncher.launch("image/*") }, Modifier.weight(1f)) { Text("Select") }
            Button(onClick = {
                scope.launch {
                    val sb = StringBuilder()
                    uris.forEach { uri ->
                        val res = activity.recognizeHandwritingFromNative(FloatArray(0))
                        dbHelper.insertResult(uri.toString(), res)
                        sb.append(res).append("\n")
                    }
                    batchResult = sb.toString().trim()
                }
            }, Modifier.weight(1f), enabled = uris.isNotEmpty()) { Text("Analyze All") }
        }
    }
}

@Composable
fun ArchiveScreen(dbHelper: DatabaseHelper) {
    var history by remember { mutableStateOf(dbHelper.getHistory()) }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("Local History", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        LazyColumn {
            items(history) { item ->
                Card(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        AsyncImage(model = item.path, contentDescription = null, modifier = Modifier.size(60.dp).clip(RoundedCornerShape(8.dp)))
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(text = item.result, fontWeight = FontWeight.Bold)
                            Text(text = item.date, style = MaterialTheme.typography.bodySmall, color = ComposeColor.Gray)
                        }
                        IconButton(onClick = { dbHelper.deleteItem(item.id); history = dbHelper.getHistory() }) {
                            Icon(Icons.Default.Delete, "Delete", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }
}

fun Context.createImageFile(): File {
    val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
    return File.createTempFile("JPEG_${timeStamp}_", ".jpg", externalCacheDir)
}