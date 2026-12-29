package com.saurlax.a13ngo.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import com.saurlax.a13ngo.ui.A13nGoTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import com.saurlax.a13ngo.hui.HuiEndpoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

fun main() = application {
    var open by remember { mutableStateOf(true) }
    val runtime = remember { DesktopRuntime() }
    var endpoint by remember { mutableStateOf<HuiEndpoint?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        onDispose { runtime.close() }
    }

    LaunchedEffect(runtime) {
        runCatching { withContext(Dispatchers.IO) { runtime.start() } }
            .onSuccess { endpoint = it }
            .onFailure { error = it.message ?: it::class.simpleName }
    }

    if (!open) return@application

    Window(
        onCloseRequest = { open = false },
        title = "a13n Go — Local Workspace",
    ) {
        A13nGoTheme {
            Surface(Modifier.fillMaxSize()) {
                when {
                    endpoint != null -> NativeWorkspace(endpoint!!)
                    error != null -> StartupError(error!!)
                    else -> StartingWorkspace()
                }
            }
        }
    }
}

@androidx.compose.runtime.Composable
private fun NativeWorkspace(endpoint: HuiEndpoint) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.width(248.dp).fillMaxHeight().background(colors.surfaceVariant).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Text("a13n Go", style = MaterialTheme.typography.headlineSmall, color = colors.primary)
            Text("Local Workspace", style = MaterialTheme.typography.labelLarge)
            SidebarItem("Conversations", selected = true)
            SidebarItem("Inbox", selected = false)
            SidebarItem("Plans", selected = false)
            Spacer(Modifier.weight(1f))
            Text("Desktop", style = MaterialTheme.typography.labelMedium, color = Color.Gray)
        }
        Column(
            modifier = Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            Text("Conversations", style = MaterialTheme.typography.headlineMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).background(colors.primary, RoundedCornerShape(50)))
                Text("Local HUI connected", color = colors.primary)
            }
            Column(
                modifier = Modifier.fillMaxWidth().border(1.dp, Color(0xFFE4E4EC), RoundedCornerShape(16.dp)).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Harness UI workspace", style = MaterialTheme.typography.titleLarge)
                Text("Native Compose Desktop is active. The local HUI runtime is ready for the shared conversation UI.")
                Text(endpoint.origin, style = MaterialTheme.typography.bodySmall, color = Color.Gray)
            }
        }
    }
}

@androidx.compose.runtime.Composable
private fun SidebarItem(label: String, selected: Boolean) {
    val colors = MaterialTheme.colorScheme
    val color = if (selected) colors.primary else colors.onSurfaceVariant
    Text(label, color = color, style = MaterialTheme.typography.bodyLarge)
}

@androidx.compose.runtime.Composable
private fun StartingWorkspace() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text("Starting local workspace…")
    }
}

@androidx.compose.runtime.Composable
private fun StartupError(message: String) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Failed to start local workspace", style = MaterialTheme.typography.headlineSmall)
            Text(message, color = MaterialTheme.colorScheme.error)
        }
    }
}
