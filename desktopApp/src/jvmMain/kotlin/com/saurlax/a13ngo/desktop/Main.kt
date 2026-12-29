package com.saurlax.a13ngo.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import com.saurlax.a13ngo.hui.HuiEndpoint
import com.saurlax.a13ngo.ui.A13nGoStartupError
import com.saurlax.a13ngo.ui.A13nGoStarting
import com.saurlax.a13ngo.ui.A13nGoTheme
import com.saurlax.a13ngo.ui.A13nGoWorkspace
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
                    endpoint != null -> A13nGoWorkspace(endpoint!!)
                    error != null -> A13nGoStartupError(error!!)
                    else -> A13nGoStarting()
                }
            }
        }
    }
}
