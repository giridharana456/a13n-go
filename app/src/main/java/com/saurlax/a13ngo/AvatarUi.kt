package com.saurlax.a13ngo

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.isActive

internal enum class AvatarViewMode(@param:StringRes val label: Int) {
    VoiceOnly(R.string.avatar_view_voice),
    AboveChat(R.string.avatar_view_above),
    Compact(R.string.avatar_view_compact),
    Fullscreen(R.string.avatar_view_fullscreen),
}

internal enum class AvatarPersona(
    @param:StringRes val label: Int,
    @param:StringRes val greeting: Int,
    val style: AvatarStyle,
) {
    Muse(R.string.avatar_persona_muse, R.string.avatar_greeting_muse, AvatarStyle.Muse),
    Companion(R.string.avatar_persona_companion, R.string.avatar_greeting_companion, AvatarStyle.Stardust),
    Coach(R.string.avatar_persona_coach, R.string.avatar_greeting_coach, AvatarStyle.Fox),
    Spark(R.string.avatar_persona_spark, R.string.avatar_greeting_spark, AvatarStyle.Robot),
}

internal data class AvatarSettings(
    val style: AvatarStyle = AvatarStyle.Muse,
    val viewMode: AvatarViewMode = AvatarViewMode.AboveChat,
    val persona: AvatarPersona = AvatarPersona.Muse,
    val intensity: Float = 0.8f,
    val idleAnimation: Boolean = true,
    val reduceMotion: Boolean = false,
    val floating: Boolean = false,
    val chatScale: Float = 1f,
    val speakReplies: Boolean = false,
    val avatarSize: Float = 1f,
    val quiet: Boolean = false,
    val ghost: Boolean = false,
    val breakReminders: Boolean = true,
    val stopOnLock: Boolean = true,
) {
    val motion get() = AvatarMotion(intensity, idleAnimation, reduceMotion)
}

internal object AvatarPrefs {
    const val FILE = "live_mobile"
    private const val STYLE = "avatar_style"
    private const val VIEW_MODE = "avatar_view_mode"
    private const val PERSONA = "avatar_persona"
    private const val INTENSITY = "avatar_intensity"
    private const val IDLE = "avatar_idle_animation"
    private const val REDUCE_MOTION = "avatar_reduce_motion"
    private const val FLOATING = "avatar_floating"
    private const val CHAT_SCALE = "chat_text_scale"
    private const val SPEAK = "chat_speak_replies"
    private const val SIZE = "avatar_size"
    private const val QUIET = "avatar_quiet"
    private const val GHOST = "avatar_ghost"
    private const val REMINDERS = "avatar_break_reminders"
    private const val STOP_LOCK = "avatar_stop_on_lock"
    private const val HIDDEN_UNTIL = "avatar_hidden_until"

    fun load(context: Context): AvatarSettings {
        val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val style = AvatarStyle.entries.firstOrNull { it.name == prefs.getString(STYLE, null) } ?: AvatarStyle.Muse
        val viewMode = AvatarViewMode.entries.firstOrNull { it.name == prefs.getString(VIEW_MODE, null) }
            ?: AvatarViewMode.AboveChat
        val persona = AvatarPersona.entries.firstOrNull { it.name == prefs.getString(PERSONA, null) }
            ?: AvatarPersona.Muse
        return AvatarSettings(
            style = style,
            viewMode = viewMode,
            persona = persona,
            intensity = prefs.getFloat(INTENSITY, 0.8f).coerceIn(0f, 1f),
            idleAnimation = prefs.getBoolean(IDLE, true),
            reduceMotion = prefs.getBoolean(REDUCE_MOTION, false),
            floating = prefs.getBoolean(FLOATING, false),
            chatScale = prefs.getFloat(CHAT_SCALE, 1f).coerceIn(0.75f, 1.5f),
            speakReplies = prefs.getBoolean(SPEAK, false),
            avatarSize = prefs.getFloat(SIZE, 1f).coerceIn(0.7f, 1.6f),
            quiet = prefs.getBoolean(QUIET, false),
            ghost = prefs.getBoolean(GHOST, false),
            breakReminders = prefs.getBoolean(REMINDERS, true),
            stopOnLock = prefs.getBoolean(STOP_LOCK, true),
        )
    }

    fun save(context: Context, settings: AvatarSettings) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putString(STYLE, settings.style.name)
            .putString(VIEW_MODE, settings.viewMode.name)
            .putString(PERSONA, settings.persona.name)
            .putFloat(INTENSITY, settings.intensity)
            .putBoolean(IDLE, settings.idleAnimation)
            .putBoolean(REDUCE_MOTION, settings.reduceMotion)
            .putBoolean(FLOATING, settings.floating)
            .putFloat(CHAT_SCALE, settings.chatScale)
            .putBoolean(SPEAK, settings.speakReplies)
            .putFloat(SIZE, settings.avatarSize)
            .putBoolean(QUIET, settings.quiet)
            .putBoolean(GHOST, settings.ghost)
            .putBoolean(REMINDERS, settings.breakReminders)
            .putBoolean(STOP_LOCK, settings.stopOnLock)
            .apply()
    }

    fun isGhost(context: Context): Boolean =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getBoolean(GHOST, false)

    fun setGhost(context: Context, value: Boolean) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putBoolean(GHOST, value).apply()
    }

    fun hiddenUntil(context: Context): Long =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getLong(HIDDEN_UNTIL, 0L)

    fun hideFor(context: Context, millis: Long) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putLong(HIDDEN_UNTIL, System.currentTimeMillis() + millis).apply()
    }

    fun showNow(context: Context) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().remove(HIDDEN_UNTIL).apply()
    }
}

@Composable
internal fun LiveAvatarCanvas(
    style: AvatarStyle,
    state: AvatarState,
    tone: AvatarTone,
    motion: AvatarMotion,
    modifier: Modifier = Modifier,
    animate: Boolean = true,
) {
    val time = remember { mutableLongStateOf(1_000L) }
    LaunchedEffect(animate, style, state, motion) {
        if (!animate || motion.reduceMotion || (!motion.idleAnimation && state == AvatarState.Idle)) {
            time.longValue = 1_000L
            return@LaunchedEffect
        }
        while (isActive) {
            withFrameNanos { frame -> time.longValue = frame / 1_000_000L }
        }
    }
    Canvas(modifier) {
        val ms = time.longValue
        drawIntoCanvas { canvas ->
            AvatarRenderer.draw(
                canvas.nativeCanvas, size.width, size.height, style, state, tone, ms, motion,
            )
        }
    }
}

@Composable
internal fun AvatarSpeechBubble(text: String, modifier: Modifier = Modifier, emphasized: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = if (emphasized) colors.surfaceVariant else colors.surface,
    ) {
        Box(Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(
                text,
                style = MaterialTheme.typography.bodyLarge,
                color = if (emphasized) colors.onSurface else colors.onSurfaceVariant,
                textAlign = TextAlign.Start,
            )
        }
    }
}

@Composable
internal fun AvatarStatusChip(state: AvatarState, modifier: Modifier = Modifier) {
    Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f), modifier = modifier) {
        Text(
            stringResource(state.label),
            Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Shared avatar, motion, chat-text and accessibility settings shown on the Mobile page and in Settings. */
@Composable
internal fun AvatarSettingsPanel(
    settings: AvatarSettings,
    onChange: (AvatarSettings) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val currentSettings by rememberUpdatedState(settings)
    val currentOnChange by rememberUpdatedState(onChange)
    val overlayPermission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (Settings.canDrawOverlays(context)) currentOnChange(currentSettings.copy(floating = true))
    }
    Column(modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SettingsCaption(R.string.avatar_view_mode)
        ChipRow {
            AvatarViewMode.entries.forEach { mode ->
                ChoiceChip(stringResource(mode.label), mode == settings.viewMode) {
                    onChange(settings.copy(viewMode = mode))
                }
            }
        }

        SettingsCaption(R.string.avatar_choose)
        ChipRow {
            AvatarStyle.entries.forEach { style ->
                Column(
                    Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .border(
                            width = if (style == settings.style) 2.dp else 1.dp,
                            color = if (style == settings.style) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outlineVariant,
                            shape = RoundedCornerShape(14.dp),
                        )
                        .clickable {
                            val matching = AvatarPersona.entries.firstOrNull { it.style == style }
                            onChange(settings.copy(style = style, persona = matching ?: settings.persona))
                        }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    LiveAvatarCanvas(
                        style = style,
                        state = AvatarState.Idle,
                        tone = AvatarTone.Calm,
                        motion = settings.motion,
                        modifier = Modifier.size(44.dp),
                        animate = false,
                    )
                    Text(stringResource(style.label), style = MaterialTheme.typography.labelSmall)
                }
            }
        }

        SettingsCaption(R.string.avatar_persona)
        ChipRow {
            AvatarPersona.entries.forEach { persona ->
                ChoiceChip(stringResource(persona.label), persona == settings.persona) {
                    onChange(settings.copy(persona = persona, style = persona.style))
                }
            }
        }
        Text(
            stringResource(settings.persona.greeting),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 2.dp),
        )

        SettingsCaption(R.string.avatar_motion)
        Text(
            stringResource(R.string.avatar_motion_intensity) + " " + "${(settings.intensity * 100).toInt()}%",
            style = MaterialTheme.typography.bodyMedium,
        )
        Slider(
            value = settings.intensity,
            onValueChange = { onChange(settings.copy(intensity = it)) },
            enabled = !settings.reduceMotion,
            valueRange = 0f..1f,
        )
        ToggleRow(stringResource(R.string.avatar_idle_animation), settings.idleAnimation, !settings.reduceMotion) {
            onChange(settings.copy(idleAnimation = it))
        }
        ToggleRow(stringResource(R.string.avatar_reduce_motion), settings.reduceMotion) {
            onChange(settings.copy(reduceMotion = it))
        }
        ToggleRow(stringResource(R.string.avatar_floating), settings.floating) { checked ->
            if (!checked) {
                onChange(settings.copy(floating = false))
            } else if (Settings.canDrawOverlays(context)) {
                onChange(settings.copy(floating = true))
            } else {
                try {
                    overlayPermission.launch(
                        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")),
                    )
                } catch (_: android.content.ActivityNotFoundException) {
                    onChange(settings.copy(floating = false))
                }
            }
        }
        Text(
            stringResource(R.string.avatar_floating_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        var hiddenUntil by remember { mutableLongStateOf(AvatarPrefs.hiddenUntil(context)) }
        if (settings.floating) {
            if (hiddenUntil > System.currentTimeMillis()) {
                Text(
                    stringResource(
                        R.string.avatar_hidden_left,
                        ((hiddenUntil - System.currentTimeMillis()) / 60000L).toInt().coerceAtLeast(0),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = {
                    AvatarPrefs.showNow(context)
                    FloatingAvatarService.showNow(context)
                    hiddenUntil = 0L
                }) { Text(stringResource(R.string.avatar_show_now)) }
            } else {
                TextButton(onClick = {
                    val until = System.currentTimeMillis() + FloatingAvatarService.SNOOZE_MS
                    AvatarPrefs.hideFor(context, FloatingAvatarService.SNOOZE_MS)
                    FloatingAvatarService.snooze(context)
                    hiddenUntil = until
                }) { Text(stringResource(R.string.avatar_hide_hour)) }
            }
        }

        Text(
            stringResource(R.string.avatar_size) + " " + "${(settings.avatarSize * 100).toInt()}%",
            style = MaterialTheme.typography.bodyMedium,
        )
        Slider(
            value = settings.avatarSize,
            onValueChange = { onChange(settings.copy(avatarSize = it)) },
            valueRange = 0.7f..1.6f,
        )
        ToggleRow(stringResource(R.string.avatar_quiet), settings.quiet) {
            onChange(settings.copy(quiet = it))
        }
        Text(
            stringResource(R.string.avatar_quiet_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ToggleRow(stringResource(R.string.avatar_ghost), settings.ghost) {
            onChange(settings.copy(ghost = it))
            FloatingAvatarService.syncGhost(context)
        }
        Text(
            stringResource(R.string.avatar_ghost_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ToggleRow(stringResource(R.string.avatar_reminders), settings.breakReminders) {
            onChange(settings.copy(breakReminders = it))
        }
        Text(
            stringResource(R.string.avatar_reminders_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ToggleRow(stringResource(R.string.avatar_stop_lock), settings.stopOnLock) {
            onChange(settings.copy(stopOnLock = it))
        }
        Text(
            stringResource(R.string.avatar_stop_lock_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        SettingsCaption(R.string.chat_settings)
        Text(
            stringResource(R.string.chat_text_size) + " " + "${(settings.chatScale * 100).toInt()}%",
            style = MaterialTheme.typography.bodyMedium,
        )
        Slider(
            value = settings.chatScale,
            onValueChange = { onChange(settings.copy(chatScale = it)) },
            valueRange = 0.8f..1.4f,
        )
        ToggleRow(stringResource(R.string.chat_speak_aloud), settings.speakReplies) {
            onChange(settings.copy(speakReplies = it))
        }

        VoiceSettingsPanel()
    }
}

@Composable
private fun SettingsCaption(@StringRes label: Int) {
    Text(
        stringResource(label),
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun ChipRow(content: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

@Composable
private fun ChoiceChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) colors.primary else colors.surfaceVariant)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) colors.onPrimary else colors.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .toggleable(checked, enabled = enabled, role = Role.Switch) { onChange(it) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            label,
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}
