package com.example.imagecapturefromcamera

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import coil.compose.rememberAsyncImagePainter
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : ComponentActivity() {

    // NDK Agent Bridge: Logic Layer
    external fun recognizeHandwritingFromNative(imagePath: String): String

    companion object {
        init {
            // Keep commented until C++ files are ready to prevent crashes
            // System.loadLibrary("imagecapturefromcamera")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MindHandApp()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MindHandApp() {
    var selectedTab by remember { mutableIntStateOf(0) }

    // Global state for images
    var singleCaptureUri by remember { mutableStateOf<Uri>(Uri.EMPTY) }
    var batchUris by remember { mutableStateOf<List<Uri>>(emptyList()) }

    Scaffold(
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(painterResource(id = android.R.drawable.ic_menu_camera), "Capture") },
                    label = { Text("Capture") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.AddCircle, "Batch") },
                    label = { Text("Batch") }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Default.List, "Archive") },
                    label = { Text("Archive") }
                )
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding)) {
            // Navigation Router
            when (selectedTab) {
                0 -> CaptureScreen(singleCaptureUri) { singleCaptureUri = it }
                1 -> BatchScreen(batchUris) { batchUris = it }
                2 -> ArchiveScreen()
            }
        }
    }
}

@Composable
fun CaptureScreen(uri: Uri, onUpdate: (Uri) -> Unit) {
    val context = LocalContext.current

    // File setup for Camera
    val file = remember { context.createImageFile() }
    val cameraUri = FileProvider.getUriForFile(context, "${context.packageName}.provider", file)

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        if (success) onUpdate(cameraUri)
    }

    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) {
        onUpdate(it ?: Uri.EMPTY)
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
        if (isGranted) cameraLauncher.launch(cameraUri)
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("Capture Handwriting", style = MaterialTheme.typography.titleLarge)

        Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 12.dp).background(Color.DarkGray), contentAlignment = Alignment.Center) {
            if (uri != Uri.EMPTY) Image(rememberAsyncImagePainter(uri), null, Modifier.fillMaxSize())
            else Text("Capture or Select an Image", color = Color.White)
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                val permission = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA)
                if (permission == PackageManager.PERMISSION_GRANTED) cameraLauncher.launch(cameraUri)
                else permissionLauncher.launch(Manifest.permission.CAMERA)
            }, Modifier.weight(1f)) { Text("Camera") }

            OutlinedButton(onClick = { galleryLauncher.launch("image/*") }, Modifier.weight(1f)) { Text("Gallery") }
        }

        Button(
            onClick = { /* Call NDK Bridge: recognizeHandwritingFromNative(uri.path!!) */ },
            Modifier.fillMaxWidth().padding(top = 8.dp),
            enabled = uri != Uri.EMPTY
        ) {
            Text("Recognize")
        }
    }
}

@Composable
fun BatchScreen(uris: List<Uri>, onUpdate: (List<Uri>) -> Unit) {
    val pickLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { onUpdate(it) }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("Batch Processing", style = MaterialTheme.typography.titleLarge)

        LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(vertical = 8.dp)) {
            items(uris) { uri ->
                Card(Modifier.fillMaxWidth().height(100.dp).padding(vertical = 4.dp)) {
                    Image(rememberAsyncImagePainter(uri), null, Modifier.fillMaxSize())
                }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { pickLauncher.launch("image/*") }, Modifier.weight(1f)) { Text("Select Images") }
            Button(onClick = { /* NDK Batch Call */ }, Modifier.weight(1f), enabled = uris.isNotEmpty()) { Text("Recognize All") }
        }
    }
}

@Composable
fun ArchiveScreen() {
    val mockHistory = listOf("Meeting_Notes.txt", "Lab_Results.pdf", "Homework.txt")

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("History Archive", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(12.dp))

        LazyColumn {
            items(mockHistory) { item ->
                Card(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    // This Row replaces the broken ListItem component
                    Row(
                        modifier = Modifier.padding(16.dp).fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Search, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(16.dp))
                        Column {
                            Text(text = item, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                text = "Processed on: March 10, 2026",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.Gray
                            )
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