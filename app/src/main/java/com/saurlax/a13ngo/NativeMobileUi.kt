package com.saurlax.a13ngo

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@Composable
internal fun NativeMobilePage(api: ChatApi, openModels: () -> Unit) {
    val session = remember(api) { NativeMobileSession(api) }
    val context = LocalContext.current
    val preferences = remember(context) { context.getSharedPreferences("live_mobile", Context.MODE_PRIVATE) }
    val locale = LocalConfiguration.current.locales[0]
    val language = when {
        locale.language == "zh" && locale.country in setOf("", "CN", "SG") -> "zh-CN"
        locale.language == "pt" && locale.country == "BR" -> "pt-BR"
        else -> locale.language
    }
    var models by remember(api) { mutableStateOf<List<MobileModel>?>(null) }
    var preferredModelId by remember(preferences) { mutableStateOf(preferences.getString("model_id", null)) }
    var playback by remember { mutableStateOf(false) }
    var modelMenu by remember { mutableStateOf(false) }
    var loading by remember(api) { mutableStateOf(true) }
    var refresh by remember(api) { mutableIntStateOf(0) }
    var issue by remember(api) { mutableStateOf<ChatIssue?>(null) }
    var avatar by remember(context) { mutableStateOf(AvatarPrefs.load(context)) }
    var draft by remember { mutableStateOf("") }
    var setupOpen by remember { mutableStateOf(false) }
    var settingsOpen by remember { mutableStateOf(false) }
    val selected = models?.firstOrNull { it.id == preferredModelId } ?: models?.firstOrNull()
    val idle = session.phase == MobilePhase.Idle
    val live = session.phase == MobilePhase.Live
    val canEdit = idle && !loading
    val avatarState = if (live || session.phase == MobilePhase.Closing) LiveAvatarState.state else AvatarState.Idle
    val avatarTone = LiveAvatarState.tone
    val wakeReply = stringResource(R.string.nix_wake_reply)
    val overlayPermission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (Settings.canDrawOverlays(context)) {
            val next = avatar.copy(floating = true)
            avatar = next
            AvatarPrefs.save(context, next)
        }
    }
    val setAvatar: (AvatarSettings) -> Unit = { next ->
        avatar = next
        AvatarPrefs.save(context, next)
    }
    val toggleFloating: (Boolean) -> Unit = { enabled ->
        if (!enabled) {
            setAvatar(avatar.copy(floating = false))
        } else if (Settings.canDrawOverlays(context)) {
            setAvatar(avatar.copy(floating = true))
        } else {
            try {
                overlayPermission.launch(
                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")),
                )
            } catch (_: android.content.ActivityNotFoundException) {
                // Overlay settings are unavailable on this device.
            }
        }
    }

    LaunchedEffect(session.phase, avatar.floating) {
        if (avatar.floating && session.phase != MobilePhase.Idle) FloatingAvatarService.start(context)
        else FloatingAvatarService.stop(context)
    }

    LaunchedEffect(api, refresh) {
        loading = true
        issue = null
        try {
            chatRequest({ issue = it }) {
                models = api.mobileModels()
            }
        } finally {
            loading = false
        }
    }
    DisposableEffect(session) { onDispose { session.dispose() } }

    RefreshPanel(
        refreshing = refresh != 0 && loading,
        onRefresh = { if (canEdit) refresh++ },
        modifier = Modifier.fillMaxSize(),
    ) {
        val colors = MaterialTheme.colorScheme
        Column(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            colors.primaryContainer.copy(alpha = 0.85f),
                            colors.surfaceVariant.copy(alpha = 0.35f),
                            colors.surface,
                        ),
                    ),
                )
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Hero stage: glowing avatar, Nix name and status line.
            Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (avatar.viewMode == AvatarViewMode.VoiceOnly) {
                    Surface(shape = CircleShape, color = colors.surface, modifier = Modifier.size(128.dp)) {
                        Box(contentAlignment = Alignment.Center) {
                            if (loading || session.phase == MobilePhase.Connecting || session.phase == MobilePhase.Closing) {
                                AnimatedGoLogo(Modifier.size(72.dp))
                            } else {
                                Image(painterResource(R.drawable.a13n_logo), contentDescription = null, modifier = Modifier.size(72.dp))
                            }
                        }
                    }
                } else {
                    val compact = avatar.viewMode == AvatarViewMode.Compact || !idle
                    Box(contentAlignment = Alignment.Center) {
                        Box(
                            Modifier
                                .size((if (compact) 150.dp else 240.dp) * avatar.avatarSize)
                                .clip(CircleShape)
                                .background(
                                    Brush.radialGradient(
                                        listOf(
                                            colors.primary.copy(alpha = 0.28f),
                                            colors.primaryContainer.copy(alpha = 0.15f),
                                            Color.Transparent,
                                        ),
                                    ),
                                ),
                        ) {
                            LiveAvatarCanvas(
                                style = avatar.style,
                                state = avatarState,
                                tone = avatarTone,
                                motion = avatar.motion,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
                Text(
                    stringResource(R.string.live_avatar),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface,
                )
                val status = when {
                    !idle && session.phase != MobilePhase.Live && session.phase != MobilePhase.Closing -> stringResource(session.phase.label)
                    live && session.paused -> stringResource(R.string.mobile_paused)
                    live -> stringResource(avatarState.label)
                    else -> stringResource(R.string.avatar_state_idle)
                }
                Text(
                    status,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
            }

            // Control dock: primary pill button plus live quick controls.
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = colors.surface,
                tonalElevation = 2.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (selected != null) {
                        Button(
                            enabled = !loading && session.phase != MobilePhase.Closing,
                            shape = RoundedCornerShape(50),
                            colors = if (!idle) {
                                ButtonDefaults.buttonColors(
                                    containerColor = colors.error,
                                    contentColor = colors.onError,
                                )
                            } else {
                                ButtonDefaults.buttonColors()
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
                            onClick = {
                                if (!idle) session.stop()
                                else {
                                    issue = null
                                    session.start(selected.id, playback, language)
                                }
                            },
                        ) {
                            val label = when {
                                idle -> R.string.live_start
                                live || session.phase == MobilePhase.Closing -> R.string.live_end
                                else -> android.R.string.cancel
                            }
                            Text(stringResource(label), style = MaterialTheme.typography.titleMedium)
                        }
                    } else if (loading) {
                        Text(
                            stringResource(R.string.live_checking),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                        )
                    } else if (models?.isEmpty() == true) {
                        Text(
                            stringResource(R.string.live_models_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (live) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            FilledTonalButton(
                                onClick = { session.setControlPaused(!session.paused) },
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(stringResource(if (session.paused) R.string.mobile_resume else R.string.mobile_pause))
                            }
                            FilledTonalButton(
                                enabled = !session.paused,
                                onClick = { session.toggleMute() },
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(stringResource(if (LiveAvatarState.muted) R.string.mobile_unmute else R.string.mobile_mute))
                            }
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth()
                            .toggleable(avatar.floating, role = Role.Switch) { toggleFloating(it) }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            stringResource(if (avatar.floating) R.string.mobile_floating_on else R.string.mobile_floating_off),
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Switch(checked = avatar.floating, onCheckedChange = null)
                    }
                }
            }

            // Setup card (model and playback) while idle.
            if (canEdit && selected != null) {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = colors.surface,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
                        TextButton(onClick = { setupOpen = !setupOpen }, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.mobile_setup) + if (setupOpen) "  ▴" else "  ▾")
                        }
                        if (setupOpen) {
                            Column(
                                Modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(bottom = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box {
                                    FilledTonalButton(
                                        onClick = { modelMenu = true },
                                        shape = RoundedCornerShape(50),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) { Text(selected.name) }
                                    DropdownMenu(expanded = modelMenu, onDismissRequest = { modelMenu = false }) {
                                        models.orEmpty().forEach { model ->
                                            DropdownMenuItem(text = { Text(model.name) }, onClick = {
                                                preferredModelId = model.id
                                                preferences.edit().putString("model_id", model.id).apply()
                                                modelMenu = false
                                            })
                                        }
                                    }
                                }
                                Row(
                                    Modifier.fillMaxWidth()
                                        .toggleable(playback, enabled = canEdit, role = Role.Switch) { playback = it }
                                        .padding(vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Text(
                                        stringResource(R.string.live_playback),
                                        Modifier.weight(1f),
                                        style = MaterialTheme.typography.bodyLarge,
                                    )
                                    Switch(checked = playback, onCheckedChange = null, enabled = canEdit)
                                }
                            }
                        }
                    }
                }
                if (models != null) TextButton(onClick = openModels) { Text(stringResource(R.string.live_add)) }
            }

            issue?.let {
                ChatIssueText(it)
                if (models == null) TextButton(onClick = { refresh++ }) { Text(stringResource(R.string.retry)) }
            }

            // Avatar and app settings sheet.
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = colors.surface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
                    TextButton(onClick = { settingsOpen = !settingsOpen }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(if (settingsOpen) R.string.mobile_settings_hide else R.string.mobile_settings_toggle))
                    }
                    if (settingsOpen) {
                        AvatarSettingsPanel(avatar, onChange = { setAvatar(it) })
                    }
                }
            }

            if (live) {
                if (session.bubbles.isNotEmpty() || LiveAvatarState.errorText != null) {
                    LiveChatBubbles(session.bubbles, LiveAvatarState.errorText)
                }
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = colors.surface,
                    tonalElevation = 3.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = draft,
                            onValueChange = { if (it.length <= 4096) draft = it },
                            modifier = Modifier.weight(1f),
                            placeholder = { Text(stringResource(R.string.avatar_chat_hint)) },
                            shape = RoundedCornerShape(50),
                            maxLines = 4,
                        )
                        Button(
                            enabled = draft.isNotBlank(),
                            shape = CircleShape,
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                            onClick = {
                                val text = draft.trim()
                                if (text.isEmpty()) return@Button
                                if (NixWake.isWake(text)) {
                                    session.localReply(wakeReply)
                                    draft = ""
                                } else if (session.sendText(text)) {
                                    draft = ""
                                }
                            },
                        ) { Text(stringResource(R.string.avatar_send)) }
                    }
                }
            } else {
                Spacer(Modifier.size(8.dp))
            }
            session.issue?.let { ChatIssueText(ChatIssue(it)) }
        }
    }
}

@Composable
private fun LiveChatBubbles(bubbles: List<LiveChatBubble>, error: String?) {
    val scroll = rememberScrollState()
    LaunchedEffect(bubbles.size, error) {
        if (bubbles.isNotEmpty() || error != null) scroll.animateScrollTo(scroll.maxValue)
    }
    Column(
        Modifier.fillMaxWidth().heightIn(max = 300.dp).verticalScroll(scroll),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        bubbles.forEach { bubble ->
            key(bubble.key) {
                LiveBubbleRow(fromUser = bubble.fromUser, text = bubble.text)
            }
        }
        if (!error.isNullOrBlank()) {
            LiveBubbleRow(fromUser = false, text = error, error = true)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LiveBubbleRow(fromUser: Boolean, text: String, error: Boolean = false) {
    val visibleState = remember { MutableTransitionState(false).apply { targetState = true } }
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val copied = stringResource(R.string.chat_copied)
    AnimatedVisibility(
        visibleState = visibleState,
        enter = fadeIn() + slideInVertically { it / 3 } + scaleIn(
            initialScale = 0.88f,
            transformOrigin = TransformOrigin(if (fromUser) 1f else 0f, 1f),
        ),
    ) {
        val colors = MaterialTheme.colorScheme
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = if (fromUser) Arrangement.End else Arrangement.Start,
        ) {
            Surface(
                shape = if (fromUser) RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp)
                else RoundedCornerShape(20.dp, 20.dp, 20.dp, 6.dp),
                color = when {
                    fromUser -> colors.primary
                    error -> colors.errorContainer
                    else -> colors.surface
                },
                tonalElevation = if (fromUser) 0.dp else 1.dp,
                modifier = Modifier
                    .widthIn(max = 290.dp)
                    .combinedClickable(onClick = {}, onLongClick = {
                        clipboard.setText(AnnotatedString(text))
                        Toast.makeText(context, copied, Toast.LENGTH_SHORT).show()
                    }),
            ) {
                Text(
                    text,
                    Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    style = MaterialTheme.typography.bodyLarge,
                    color = when {
                        fromUser -> colors.onPrimary
                        error -> colors.onErrorContainer
                        else -> colors.onSurface
                    },
                )
            }
        }
    }
}
