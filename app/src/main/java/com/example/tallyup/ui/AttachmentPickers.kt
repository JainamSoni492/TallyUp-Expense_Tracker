@file:OptIn(ExperimentalMaterial3Api::class)

package com.example.tallyup.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.tallyup.util.LocationHelper
import com.example.tallyup.util.Place
import com.example.tallyup.util.ReceiptStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

// ---------------------------------------------------------------------------------------------
// Receipt photo
// ---------------------------------------------------------------------------------------------

/** Loads a stored receipt off the main thread. Null while loading or when the file is gone. */
@Composable
private fun rememberReceiptBitmap(name: String, maxEdge: Int): State<android.graphics.Bitmap?> {
    val context = LocalContext.current
    return produceState<android.graphics.Bitmap?>(null, name, maxEdge) {
        value = withContext(Dispatchers.IO) { ReceiptStore.load(context, name, maxEdge) }
    }
}

/** Read-only receipt thumbnail that opens full screen when tapped. */
@Composable
fun ReceiptPreview(name: String, modifier: Modifier = Modifier) {
    val bmp by rememberReceiptBitmap(name, 900)
    var full by remember { mutableStateOf(false) }
    val b = bmp
    if (b == null) {
        // Either still loading or the file is gone; keep this quiet and small.
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
            modifier = modifier.fillMaxWidth().height(72.dp)
        ) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.BrokenImage, contentDescription = null)
                Spacer(Modifier.width(12.dp))
                Text("Receipt image isn't available", style = MaterialTheme.typography.bodyMedium)
            }
        }
    } else {
        Image(
            bitmap = b.asImageBitmap(),
            contentDescription = "Receipt photo. Tap to enlarge",
            contentScale = ContentScale.Crop,
            modifier = modifier
                .fillMaxWidth()
                .height(200.dp)
                .clip(RoundedCornerShape(20.dp))
                .clickable { full = true }
        )
    }
    if (full) {
        val big by rememberReceiptBitmap(name, 2000)
        Dialog(onDismissRequest = { full = false }) {
            Surface(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    big?.let {
                        Image(
                            bitmap = it.asImageBitmap(),
                            contentDescription = "Receipt photo",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    } ?: CircularProgressIndicator()
                    IconButton(onClick = { full = false }, modifier = Modifier.align(Alignment.TopEnd)) {
                        Icon(Icons.Filled.Close, contentDescription = "Close")
                    }
                }
            }
        }
    }
}

/**
 * Attach, replace or remove a receipt photo. [onAttached] receives the stored file name after the image
 * was copied into private storage; the caller owns tracking/cleaning files. Nothing leaves the device.
 */
@Composable
fun ReceiptSection(
    vm: MainViewModel,
    receipt: String?,
    onAttached: (String) -> Unit,
    onRemove: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    // Camera target survives rotation / process death while the camera app is in front.
    var pendingCapture by rememberSaveable { mutableStateOf("") }

    fun attach(uri: Uri, cleanup: File? = null) {
        busy = true
        message = null
        scope.launch {
            val name = vm.importReceipt(uri)
            cleanup?.let { ReceiptStore.deleteCapture(it) }
            if (name == null) message = "Couldn't use that image. Try another one."
            else onAttached(name)
            busy = false
        }
    }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val f = if (pendingCapture.isNotEmpty()) File(pendingCapture) else null
        pendingCapture = ""
        if (ok && f != null && f.exists() && f.length() > 0) attach(Uri.fromFile(f), cleanup = f)
        else {
            ReceiptStore.deleteCapture(f)
            // Cancelling is not an error; stay silent.
        }
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) attach(uri)
    }

    fun takePhoto() {
        try {
            val (file, uri) = ReceiptStore.newCaptureTarget(context)
            pendingCapture = file.path
            camera.launch(uri)
        } catch (e: ActivityNotFoundException) {
            message = "No camera app found. Choose a photo from the gallery instead."
        } catch (e: Exception) {
            message = "Couldn't open the camera."
        }
    }
    fun pickPhoto() {
        try {
            gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        } catch (e: Exception) {
            message = "Couldn't open the photo picker."
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (receipt != null) ReceiptPreview(receipt)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Box(Modifier.weight(1f)) {
                OutlinedButton(
                    onClick = { menu = true },
                    enabled = !busy,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    else Icon(Icons.Filled.AddAPhoto, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (busy) "Saving…" else if (receipt == null) "Add photo" else "Replace", maxLines = 1)
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text("Take photo") },
                        leadingIcon = { Icon(Icons.Filled.AddAPhoto, contentDescription = null) },
                        onClick = { menu = false; takePhoto() }
                    )
                    DropdownMenuItem(
                        text = { Text("Choose from gallery") },
                        leadingIcon = { Icon(Icons.Filled.PhotoLibrary, contentDescription = null) },
                        onClick = { menu = false; pickPhoto() }
                    )
                }
            }
            if (receipt != null) {
                OutlinedButton(onClick = onRemove, enabled = !busy, shape = RoundedCornerShape(20.dp), modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(6.dp))
                    Text("Remove", color = MaterialTheme.colorScheme.error, maxLines = 1)
                }
            }
        }
        if (message != null) {
            Text(message!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
    }
}
