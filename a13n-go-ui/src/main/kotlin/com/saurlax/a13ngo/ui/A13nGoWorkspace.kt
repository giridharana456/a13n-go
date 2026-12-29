package com.saurlax.a13ngo.ui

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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.saurlax.a13ngo.hui.HuiEndpoint

@Composable
fun A13nGoWorkspace(endpoint: HuiEndpoint) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.width(248.dp).fillMaxHeight()
                .background(colors.surfaceVariant).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Text("a13n Go", style = MaterialTheme.typography.headlineSmall, color = colors.primary)
            Text("Local Workspace", style = MaterialTheme.typography.labelLarge)
            NavigationItem("Conversations", selected = true)
            NavigationItem("Inbox", selected = false)
            NavigationItem("Plans", selected = false)
            Spacer(Modifier.weight(1f))
            Text("Desktop", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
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
                modifier = Modifier.fillMaxWidth().border(1.dp, colors.outlineVariant, RoundedCornerShape(16.dp)).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Harness UI workspace", style = MaterialTheme.typography.titleLarge)
                Text("Native Compose Desktop is active. The local HUI runtime is ready for the shared conversation UI.")
                Text(endpoint.origin, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun NavigationItem(label: String, selected: Boolean) {
    val colors = MaterialTheme.colorScheme
    Text(
        label,
        color = if (selected) colors.primary else colors.onSurfaceVariant,
        style = MaterialTheme.typography.bodyLarge,
    )
}

@Composable
fun A13nGoStarting() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text("Starting local workspace…")
    }
}

@Composable
fun A13nGoStartupError(message: String) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Failed to start local workspace", style = MaterialTheme.typography.headlineSmall)
            Text(message, color = MaterialTheme.colorScheme.error)
        }
    }
}
