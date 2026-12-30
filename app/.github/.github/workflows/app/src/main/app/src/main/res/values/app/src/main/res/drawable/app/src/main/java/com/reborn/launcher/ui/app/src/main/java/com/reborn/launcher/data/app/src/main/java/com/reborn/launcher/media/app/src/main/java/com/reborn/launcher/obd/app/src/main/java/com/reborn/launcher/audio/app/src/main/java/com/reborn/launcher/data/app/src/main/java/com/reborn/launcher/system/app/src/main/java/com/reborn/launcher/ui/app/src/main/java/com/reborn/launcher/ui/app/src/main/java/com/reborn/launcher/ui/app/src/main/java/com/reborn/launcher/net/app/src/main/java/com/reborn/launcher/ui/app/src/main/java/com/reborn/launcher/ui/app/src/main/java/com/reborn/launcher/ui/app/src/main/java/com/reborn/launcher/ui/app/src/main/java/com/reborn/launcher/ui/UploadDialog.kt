package com.reborn.launcher.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.reborn.launcher.net.UploadServer
import com.reborn.launcher.net.qrBitmap

@Composable
fun UploadDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val server = remember { UploadServer(context.applicationContext) }
    var url by remember { mutableStateOf<String?>(null) }

    DisposableEffect(server) {
        url = runCatching { server.start() }.getOrNull()
        onDispose { server.stop() }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Upload from phone") },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val address = url
                if (address == null) {
                    Text("No network. Connect the stereo to your phone's hotspot, then reopen this.")
                } else {
                    val qr = remember(address) { qrBitmap(address).asImageBitmap() }
                    Image(qr, contentDescription = "Upload QR code", modifier = Modifier.size(200.dp))
                    Text(address)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } }
    )
}
