
package com.example.gpsphotojournal

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.location.Location
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume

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
    var tab by remember { mutableIntStateOf(0) }
    var location by remember { mutableStateOf<Location?>(null) }
    var note by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Готово к работе") }
    var photos by remember { mutableStateOf(loadPhotos(context)) }

    suspend fun refreshLocation() {
        location = getLocation(context)
        status = if (location != null) "Координаты обновлены" else
            "GPS пока недоступен"
    }

    val locationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        if (it.values.any { granted -> granted }) {
            status = "Разрешение получено. Нажми обновить GPS."
        } else {
            status = "Нет разрешения на геолокацию"
        }
    }

    val camera = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicturePreview()
    ) { bitmap ->
        if (bitmap != null) {
            val file = savePhoto(context, bitmap, location, note)
            if (file != null) {
                photos = loadPhotos(context)
                status = "Фотография сохранена"
            } else {
                status = "Ошибка сохранения фотографии"
            }
        }
    }

    MaterialTheme(colorScheme = darkColorScheme()) {
        Scaffold(
            topBar = {
                TopAppBar(title = { Text("GPS Фотоархив") })
            },
            bottomBar = {
                NavigationBar {
                    NavigationBarItem(
                        selected = tab == 0,
                        onClick = { tab = 0 },
                        icon = { Icon(Icons.Default.CameraAlt, null) },
                        label = { Text("Камера") }
                    )
                    NavigationBarItem(
                        selected = tab == 1,
                        onClick = { tab = 1 },
                        icon = { Icon(Icons.Default.PhotoLibrary, null) },
                        label = { Text("Архив") }
                    )
                }
            }
        ) { padding ->
            if (tab == 0) {
                Column(
                    Modifier.fillMaxSize().padding(padding).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(18.dp)) {
                            Icon(Icons.Default.LocationOn, null)
                            Text("Текущие координаты")
                            Text(
                                location?.let {
                                    "%.6f, %.6f".format(
                                        Locale.US,
                                        it.latitude,
                                        it.longitude
                                    )
                                } ?: "Координаты не получены"
                            )
                            Text(
                                location?.let {
                                    "Точность: ±${it.accuracy.toInt()} м"
                                } ?: "Точность: —"
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            val fine = ContextCompat.checkSelfPermission(
                                context, Manifest.permission.ACCESS_FINE_LOCATION
                            ) == PackageManager.PERMISSION_GRANTED

                            val coarse = ContextCompat.checkSelfPermission(
                                context, Manifest.permission.ACCESS_COARSE_LOCATION
                            ) == PackageManager.PERMISSION_GRANTED

                            if (fine || coarse) {
                                status = "Получение координат..."
                                locationPermission.launch(arrayOf())
                            } else {
                                locationPermission.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                    )
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Обновить GPS")
                    }

                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text("Заметка к фотографии") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2
                    )

                    Button(
                        onClick = { camera.launch(null) },
                        modifier = Modifier.fillMaxWidth().height(56.dp)
                    ) {
                        Icon(Icons.Default.CameraAlt, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Сделать фотографию")
                    }

                    Text(status)
                    Text("Фотографии сохраняются локально на устройстве.")
                }
            } else {
                if (photos.isEmpty()) {
                    Box(
                        Modifier.fillMaxSize().padding(padding),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Фотографий пока нет")
                    }
                } else {
                    LazyColumn(
                        Modifier.fillMaxSize().padding(padding).padding(16.dp)
                    ) {
                        items(photos) { photo ->
                            Card(
                                Modifier.fillMaxWidth().padding(bottom = 10.dp)
                            ) {
                                Column(Modifier.padding(16.dp)) {
                                    Text(photo.name)
                                    Text(photo.details)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private suspend fun getLocation(context: Context): Location? {
    return try {
        val client = LocationServices.getFusedLocationProviderClient(context)
        suspendCancellableCoroutine { continuation ->
            client.lastLocation
                .addOnSuccessListener {
                    if (continuation.isActive) continuation.resume(it)
                }
                .addOnFailureListener {
                    if (continuation.isActive) continuation.resume(null)
                }
        }
    } catch (_: Exception) {
        null
    }
}

private fun savePhoto(
    context: Context,
    bitmap: Bitmap,
    location: Location?,
    note: String
): File? {
    return try {
        val directory = File(context.filesDir, "photos")
        directory.mkdirs()

        val name = "GPS_${
            SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
                .format(Date())
        }.jpg"

        val file = File(directory, name)

        FileOutputStream(file).use {
            bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it)
        }

        val details = """
            Дата: ${Date()}
            Координаты: ${
                location?.let {
                    "${it.latitude}, ${it.longitude}"
                } ?: "нет данных"
            }
            Точность: ${location?.accuracy?.toInt() ?: 0} м
            Заметка: $note
        """.trimIndent()

        File(directory, "$name.txt").writeText(details)
        file
    } catch (_: Exception) {
        null
    }
}

private data class PhotoItem(
    val name: String,
    val details: String
)

private fun loadPhotos(context: Context): List<PhotoItem> {
    val directory = File(context.filesDir, "photos")

    return directory.listFiles()
        ?.filter { it.extension == "jpg" }
        ?.sortedByDescending { it.lastModified() }
        ?.map {
            val txt = File(directory, "${it.name}.txt")
            PhotoItem(
                it.name,
                if (txt.exists()) txt.readText() else "Нет заметки"
            )
        } ?: emptyList()
}
