package com.example.gpsphotojournal

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.location.Location
import android.location.LocationManager
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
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
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.NoteAlt
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.exifinterface.media.ExifInterface
import com.google.android.gms.location.LocationServices
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class PhotoEntry(val file: File, val date: String, val coords: String, val note: String)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { GPSPhotoApp() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GPSPhotoApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(0) }
    var locationText by remember { mutableStateOf("Геолокация не получена") }
    var accuracyText by remember { mutableStateOf("Точность: —") }
    var lastLocation by remember { mutableStateOf<Location?>(null) }
    var note by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Готово к работе") }
    var photos by remember { mutableStateOf(loadPhotos(context)) }
    var preview by remember { mutableStateOf<Bitmap?>(null) }

    val locationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true) {
            scope.launch {
                val loc = getLocation(context)
                if (loc != null) {
                    lastLocation = loc
                    locationText = "%.6f, %.6f".format(Locale.US, loc.latitude, loc.longitude)
                    accuracyText = "Точность: ±${loc.accuracy.toInt()} м"
                } else status = "Не удалось получить GPS. Проверьте геолокацию."
            }
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicturePreview()
    ) { bitmap ->
        if (bitmap != null) {
            preview = bitmap
            scope.launch {
                val loc = lastLocation ?: getLocation(context)
                val file = savePhoto(context, bitmap, loc, note)
                if (file != null) {
                    photos = loadPhotos(context)
                    status = "Фото сохранено: ${file.name}"
                } else status = "Не удалось сохранить фотографию"
            }
        }
    }

    MaterialTheme(colorScheme = darkColorScheme(
        primary = androidx.compose.ui.graphics.Color(0xFF8AB4F8),
        background = androidx.compose.ui.graphics.Color(0xFF101318),
        surface = androidx.compose.ui.graphics.Color(0xFF1A2029)
    )) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Column {
                        Text("GPS Фотоархив", fontWeight = FontWeight.Bold)
                        Text("Локальное хранение · без аккаунта", style = MaterialTheme.typography.labelSmall)
                    } },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                )
            },
            bottomBar = {
                NavigationBar {
                    NavigationBarItem(selected = tab == 0, onClick = { tab = 0 },
                        icon = { Icon(Icons.Default.AddAPhoto, null) }, label = { Text("Камера") })
                    NavigationBarItem(selected = tab == 1, onClick = { tab = 1 },
                        icon = { Icon(Icons.Default.Collections, null) }, label = { Text("Архив") })
                    NavigationBarItem(selected = tab == 2, onClick = { tab = 2 },
                        icon = { Icon(Icons.Default.NoteAlt, null) }, label = { Text("Заметки") })
                }
            }
        ) { padding ->
            when (tab) {
                0 -> CameraScreen(
                    modifier = Modifier.padding(padding),
                    locationText = locationText,
                    accuracyText = accuracyText,
                    note = note,
                    onNoteChange = { note = it },
                    status = status,
                    onLocation = {
                        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                        if (fine || coarse) scope.launch {
                            val loc = getLocation(context)
                            if (loc != null) {
                                lastLocation = loc
                                locationText = "%.6f, %.6f".format(Locale.US, loc.latitude, loc.longitude)
                                accuracyText = "Точность: ±${loc.accuracy.toInt()} м"
                                status = "Координаты обновлены"
                            } else status = "GPS пока недоступен"
                        } else locationPermission.launch(arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION
                        ))
                    },
                    onCamera = {
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                            cameraLauncher.launch(null)
                        } else {
                            cameraPermissionRequest(context) { cameraLauncher.launch(null) }
                        }
                    }
                )
                1 -> ArchiveScreen(Modifier.padding(padding), photos)
                else -> NotesScreen(Modifier.padding(padding), note, { note = it }, photos.size)
            }
        }
    }
}

@Composable
fun CameraScreen(
    modifier: Modifier, locationText: String, accuracyText: String, note: String,
    onNoteChange: (String) -> Unit, status: String, onLocation: () -> Unit, onCamera: () -> Unit
) {
    Column(modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Card(shape = RoundedCornerShape(22.dp)) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.LocationOn, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Text("Текущая геопозиция", fontWeight = FontWeight.SemiBold)
                }
                Text(locationText, style = MaterialTheme.typography.titleMedium)
                Text(accuracyText, color = MaterialTheme.colorScheme.secondary)
                OutlinedButton(onClick = onLocation, modifier = Modifier.fillMaxWidth()) {
                    Text("Обновить координаты")
                }
            }
        }
        Text("Подпись к снимку", fontWeight = FontWeight.SemiBold)
        OutlinedTextField(
            value = note, onValueChange = onNoteChange,
            modifier = Modifier.fillMaxWidth(), minLines = 2,
            placeholder = { Text("Например: осмотр объекта, заметки…") }
        )
        Button(onClick = onCamera, modifier = Modifier.fillMaxWidth().height(56.dp)) {
            Icon(Icons.Default.AddAPhoto, null)
            Spacer(Modifier.width(10.dp))
            Text("Сделать фото")
        }
        Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
        Text("Фотографии и заметки остаются на устройстве.", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun ArchiveScreen(modifier: Modifier, photos: List<PhotoEntry>) {
    if (photos.isEmpty()) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Пока нет сохранённых фотографий")
        }
    } else {
        LazyColumn(modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(photos) { item ->
                Card {
                    Column(Modifier.fillMaxWidth().padding(14.dp)) {
                        Text(item.file.name, fontWeight = FontWeight.SemiBold)
                        Text(item.date, style = MaterialTheme.typography.bodySmall)
                        Text("GPS: ${item.coords}")
                        if (item.note.isNotBlank()) Text(item.note)
                    }
                }
            }
        }
    }
}

@Composable
fun NotesScreen(modifier: Modifier, note: String, onNoteChange: (String) -> Unit, count: Int) {
    Column(modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Черновик заметки", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("Текст автоматически добавится к следующему снимку.")
        OutlinedTextField(value = note, onValueChange = onNoteChange, modifier = Modifier.fillMaxWidth(), minLines = 5)
        Text("Снимков в архиве: $count")
    }
}

private suspend fun getLocation(context: android.content.Context): Location? {
    return try {
        val client = LocationServices.getFusedLocationProviderClient(context)
        kotlinx.coroutines.suspendCancellableCoroutine { cont ->
            client.lastLocation
                .addOnSuccessListener { if (cont.isActive) cont.resume(it) {} }
                .addOnFailureListener { if (cont.isActive) cont.resume(null) {} }
        }
    } catch (_: SecurityException) { null } catch (_: Exception) { null }
}

private fun savePhoto(context: android.content.Context, bitmap: Bitmap, location: Location?, note: String): File? {
    return try {
        val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "GPSPhotoJournal")
        if (!dir.exists()) dir.mkdirs()
        val name = "GPS_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.jpg"
        val file = File(dir, name)
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 94, it) }
        if (location != null) {
            ExifInterface(file.absolutePath).apply {
                setLatLong(location.latitude, location.longitude)
                setAttribute(ExifInterface.TAG_DATETIME,
                    SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).format(Date()))
                saveAttributes()
            }
        }
        File(file.parentFile, file.nameWithoutExtension + ".txt").writeText(
            "Дата: ${Date()}\nКоординаты: ${location?.let { "${it.latitude}, ${it.longitude}" } ?: "нет данных"}\nТочность: ${location?.accuracy?.toInt()?.let { "$it м" } ?: "—"}\nЗаметка: $note",
            Charsets.UTF_8
        )
        file
    } catch (_: Exception) { null }
}

private fun loadPhotos(context: android.content.Context): List<PhotoEntry> {
    val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "GPSPhotoJournal")
    return dir.listFiles { f -> f.extension.equals("jpg", true) }
        ?.sortedByDescending { it.lastModified() }?.map { file ->
            val txt = File(file.parentFile, file.nameWithoutExtension + ".txt")
            val content = if (txt.exists()) txt.readText() else ""
            val coords = content.lines().firstOrNull { it.startsWith("Координаты:") }?.substringAfter(":")?.trim() ?: "—"
            val note = content.lines().firstOrNull { it.startsWith("Заметка:") }?.substringAfter(":")?.trim() ?: ""
            PhotoEntry(file, SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(file.lastModified())), coords, note)
        } ?: emptyList()
}

private fun cameraPermissionRequest(context: android.content.Context, onGranted: () -> Unit) {
    // The camera app is launched through the system camera intent; permission is requested by that app if needed.
    onGranted()
}
