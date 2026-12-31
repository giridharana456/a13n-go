// Copyright 2026 Nix AI contributors. SPDX-License-Identifier: Apache-2.0

package com.saurlax.a13ngo

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/**
 * Design tokens borrowed from the open UI libraries — shadcn/ui's hairline-bordered cards and muted captions,
 * Radix's accessible roles, Ionic and React Native Paper's list rows — drawn in Nix AI's own palette.
 * No code is copied from them.
 */
internal object Shad {
    val radius = 16.dp
    val radiusSmall = 12.dp
    val border = 1.dp
}

/** A bordered card: surface fill, one hairline, readable inside padding (shadcn/ui Card). */
@Composable
internal fun ShadCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(Shad.radius)
    Column(
        modifier
            .fillMaxWidth()
            .background(colors.surface, shape)
            .border(Shad.border, colors.outlineVariant, shape)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        content = content,
    )
}

/** A bordered suggestion chip: short text, whole chip tappable, announced as a button. */
@Composable
internal fun ShadChip(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(Shad.radiusSmall)
    Text(
        text,
        modifier = modifier
            .background(colors.surface, shape)
            .border(Shad.border, colors.outlineVariant, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        style = MaterialTheme.typography.bodyMedium,
        color = colors.onSurface,
    )
}
