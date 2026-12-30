package com.saurlax.a13ngo

import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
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
    val selected = models?.firstOrNull { it.id == preferredModelId } ?: models?.firstOrNull()
    val idle = session.phase == MobilePhase.Idle
    val canEdit = idle && !loading
    val avatarState = LiveAvatarState.state
    val avatarTone = LiveAvatarState.tone

    LaunchedEffect(session.phase, avatar.floating) {
        if (avatar.floating && session.phase != MobilePhase.Idle) FloatingAvatarService.start(context)
        else if (session.phase == MobilePhase.Idle) FloatingAvatarService.stop(context)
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
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (avatar.viewMode == AvatarViewMode.VoiceOnly) {
                if (loading || session.phase == MobilePhase.Connecting || session.phase == MobilePhase.Closing) {
                    AnimatedGoLogo(Modifier.size(72.dp))
                } else {
                    Image(painterResource(R.drawable.a13n_logo), contentDescription = null, modifier = Modifier.size(72.dp))
                }
            } else {
                val compact = avatar.viewMode == AvatarViewMode.Compact
                Box(contentAlignment = Alignment.Center) {
                    LiveAvatarCanvas(
                        style = avatar.style,
                        state = if (session.phase == MobilePhase.Live || session.phase == MobilePhase.Closing) avatarState else AvatarState.Idle,
                        tone = avatarTone,
                        motion = avatar.motion,
                        modifier = Modifier.size((if (compact) 120.dp else 240.dp) * avatar.avatarSize),
                    )
                    AvatarStatusChip(
                        state = if (session.phase == MobilePhase.Live || session.phase == MobilePhase.Closing) avatarState else AvatarState.Idle,
                        modifier = Modifier.align(Alignment.BottomEnd),
                    )
                }
            }
            Text(
                stringResource(when {
                    idle -> R.string.chat_live_mobile
                    session.phase == MobilePhase.Live && session.paused -> R.string.mobile_paused
                    else -> session.phase.label
                }),
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
            )
            if (selected != null) {
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(stringResource(R.string.live_model), style = MaterialTheme.typography.titleSmall)
                        Box {
                            OutlinedButton(onClick = { modelMenu = true }, enabled = canEdit, modifier = Modifier.fillMaxWidth()) {
                                Text(selected.name)
                            }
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
                            Modifier.fillMaxWidth().toggleable(playback, enabled = canEdit, role = Role.Switch) { playback = it }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(stringResource(R.string.live_playback), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                            Switch(checked = playback, onCheckedChange = null, enabled = canEdit)
                        }
                    }
                }
                Button(
                    enabled = !loading && session.phase != MobilePhase.Closing,
                    modifier = Modifier.fillMaxWidth(),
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
                        session.phase == MobilePhase.Live || session.phase == MobilePhase.Closing -> R.string.live_end
                        else -> android.R.string.cancel
                    }
                    Text(stringResource(label))
                }
            } else if (!loading && models?.isEmpty() == true) {
                Text(stringResource(R.string.live_models_empty), textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (canEdit && models != null) {
                TextButton(onClick = openModels) { Text(stringResource(R.string.live_add)) }
            }
            issue?.let {
                ChatIssueText(it)
                if (models == null) TextButton(onClick = { refresh++ }) { Text(stringResource(R.string.retry)) }
            }
            if (session.phase == MobilePhase.Live) {
                val paused = session.paused
                OutlinedButton(onClick = { session.setControlPaused(!paused) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(if (paused) R.string.mobile_resume else R.string.mobile_pause))
                }
            }
            if (session.bubbles.isNotEmpty() || LiveAvatarState.errorText != null) {
                LiveChatBubbles(session.bubbles, LiveAvatarState.errorText)
            }
            if (session.phase == MobilePhase.Live) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { if (it.length <= 4096) draft = it },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text(stringResource(R.string.avatar_chat_hint)) },
                        maxLines = 4,
                    )
                    Button(
                        enabled = draft.isNotBlank(),
                        onClick = { if (session.sendText(draft)) draft = "" },
                    ) { Text(stringResource(R.string.avatar_send)) }
                }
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
        enter = fadeIn() + slideInVertically { it / 3 } + scaleIn(initialScale = 0.88f, transformOrigin = androidx.compose.ui.graphics.TransformOrigin(if (fromUser) 1f else 0f, 1f)),
    ) {
        val colors = MaterialTheme.colorScheme
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = if (fromUser) Arrangement.End else Arrangement.Start,
        ) {
            Surface(
                shape = if (fromUser) RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp)
                else RoundedCornerShape(18.dp, 18.dp, 18.dp, 4.dp),
                color = when {
                    fromUser -> colors.primary
                    error -> colors.errorContainer
                    else -> colors.surface
                },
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
