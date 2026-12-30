package com.reborn.launcher.ui

import android.Manifest
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.reborn.launcher.data.IntroMode
import com.reborn.launcher.data.LauncherSettings
import com.reborn.launcher.data.MediaFiles
import com.reborn.launcher.data.ObdMode
import com.reborn.launcher.data.TripTracker
import com.reborn.launcher.net.MediaImport
import com.reborn.launcher.obd.ObdManager
import com.reborn.launcher.system.AppActions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
private fun <T> Choices(options: List<T>, selected: T, label: (T) -> String, onPick: (T) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            if (option == selected) Button(onClick = {}) { Text(label(option)) }
            else OutlinedButton(onClick = { onPick(option) }) { Text(label(option)) }
        }
    }
}

@Composable
private fun Field(label: String, initial: String, onChange: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(initial) }
    OutlinedTextField(
        value = text,
        onValueChange = {
            text = it
            onChange(it)
        },
        label = { Text(label) },
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun Level(
    label: (Float) -> String,
    initial: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    onDone: (Float) -> Unit
) {
    var value by remember { mutableStateOf(initial) }
    Text(label(value))
    Slider(
        value = value,
        onValueChange = { value = it },
        onValueChangeFinished = { onDone(value) },
        valueRange = range,
        steps = steps
    )
}

@Composable
private fun Heading(text: String) {
    Text(text, color = LocalAccent.current, fontSize = 18.sp, modifier = Modifier.padding(top = 10.dp))
}

@Composable
fun SettingsScreen(
    settings: LauncherSettings,
    update: ((LauncherSettings) -> LauncherSettings) -> Unit,
    onTest: () -> Unit,
    onDone: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var target by rememberSaveable { mutableStateOf(MediaFiles.CAR) }
    var version by remember { mutableStateOf(0) }
    var upload by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use {
                            MediaImport.save(context, target, it)
                        }
                    }.getOrNull() ?: "Could not open the file"
                }
                Toast.makeText(context, result, Toast.LENGTH_SHORT).show()
                version++
            }
        }
    }
    val permissions = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        TripTracker.start(context)
        version++
    }

    fun pick(name: String, type: String) {
        target = name
        runCatching { picker.launch(type) }.onFailure {
            Toast.makeText(context, "No file picker. Use QR upload.", Toast.LENGTH_LONG).show()
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (settings.setupDone) "Settings" else "First-run setup", fontSize = 24.sp)
            Button(onClick = onDone, modifier = Modifier.padding(start = 16.dp)) {
                Text(if (settings.setupDone) "Back" else "Finish setup")
            }
        }

        Heading("Driver and greeting")
        Field("Driver name", settings.driverName) { v -> update { it.copy(driverName = v) } }
        Field("Greeting text (blank = default)", settings.greetingText) { v -> update { it.copy(greetingText = v) } }
        Choices(IntroMode.values().toList(), settings.introMode, {
            if (it == IntroMode.EVERY_START) "Every start" else "After 15+ min off"
        }) { v -> update { it.copy(introMode = v) } }
        Level({ "Sound delay: ${it.toInt()} s" }, settings.soundDelaySec.toFloat(), 0f..5f, 4) { v ->
            update { it.copy(soundDelaySec = v.toInt()) }
        }
        Level({ "Background volume: ${(it * 100).toInt()}%" }, settings.backgroundVolume, 0f..1f, 0) { v ->
            update { it.copy(backgroundVolume = v) }
        }
        Level({ "Voice volume: ${(it * 100).toInt()}%" }, settings.voiceVolume, 0f..1f, 0) { v ->
            update { it.copy(voiceVolume = v) }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(settings.goodbyeEnabled, { v -> update { it.copy(goodbyeEnabled = v) } })
            Text("  Goodbye screen on screen off")
        }
        Button(onClick = onTest) { Text("Test welcome") }

        Heading("Theme")
        Choices(AccentTheme.values().toList(), settings.theme, { it.label }) { v -> update { it.copy(theme = v) } }

        Heading("Car image and audio")
        Button(onClick = { upload = true }) { Text("Upload from phone (QR)") }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { pick(MediaFiles.CAR, "image/*") }) { Text("Car image") }
            OutlinedButton(onClick = { pick(MediaFiles.BACKGROUND, "audio/*") }) { Text("Background") }
            OutlinedButton(onClick = { pick(MediaFiles.VOICE, "audio/*") }) { Text("Voice") }
            OutlinedButton(onClick = {
                MediaFiles.file(context, MediaFiles.BACKGROUND).delete()
                MediaFiles.file(context, MediaFiles.VOICE).delete()
                Toast.makeText(context, "Audio removed", Toast.LENGTH_SHORT).show()
            }) { Text("Remove audio") }
        }
        Text("Tap the image twice to place the headlights (a third tap starts again).")
        key(version) {
            CarHero(settings, 0.8f, Modifier.fillMaxWidth().height(220.dp)) { point ->
                update {
                    if (it.headlightLeft == null || it.headlightRight != null) {
                        it.copy(headlightLeft = point, headlightRight = null)
                    } else {
                        it.copy(headlightRight = point)
                    }
                }
            }
        }

        Heading("OBD2")
        Choices(ObdMode.values().toList(), settings.obdMode, {
            when (it) {
                ObdMode.NONE -> "None"
                ObdMode.BLUETOOTH -> "Bluetooth"
                ObdMode.WIFI -> "Wi-Fi"
            }
        }) { v -> update { it.copy(obdMode = v) } }
        if (settings.obdMode == ObdMode.BLUETOOTH) {
            val devices = remember(version) { ObdManager.pairedDevices(context) }
            if (devices.isEmpty()) Text("No paired devices. Grant permissions and pair the adapter.")
            devices.forEach { (name, address) ->
                OutlinedButton(onClick = { update { it.copy(btAddress = address) } }) {
                    Text(if (address == settings.btAddress) "✓ $name" else name)
                }
            }
            OutlinedButton(onClick = { AppActions.openBluetoothSettings(context) }) { Text("Bluetooth settings") }
        }
        if (settings.obdMode == ObdMode.WIFI) {
            Field("Adapter IP", settings.wifiHost) { v -> update { it.copy(wifiHost = v.trim()) } }
            Field("Adapter port", settings.wifiPort.toString()) { v ->
                v.toIntOrNull()?.takeIf { it in 1..65535 }?.let { port -> update { it.copy(wifiPort = port) } }
            }
        }

        Heading("Apps and permissions")
        Field("CarPlay package (blank = find DiPlay)", settings.carPlayPackage) { v ->
            update { it.copy(carPlayPackage = v.trim()) }
        }
        Button(onClick = {
            val wanted = mutableListOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
            if (Build.VERSION.SDK_INT >= 31) {
                wanted += Manifest.permission.BLUETOOTH_CONNECT
                wanted += Manifest.permission.BLUETOOTH_SCAN
            }
            permissions.launch(wanted.toTypedArray())
        }) { Text("Grant location and Bluetooth") }
        OutlinedButton(onClick = { AppActions.openNotificationAccess(context) }) { Text("Notification access") }

        Heading("Never get locked out")
        OutlinedButton(onClick = { AppActions.openHomePicker(context) }) { Text("Choose default Home app") }
        OutlinedButton(onClick = { AppActions.openStockLauncher(context) }) { Text("Open stock launcher") }
        OutlinedButton(onClick = { AppActions.openSystemSettings(context) }) { Text("Android settings") }
    }

    if (upload) {
        UploadDialog {
            upload = false
            version++
        }
    }
}
