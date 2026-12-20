// SPDX-License-Identifier: GPL-3.0-only
// Garble – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.

package uk.jj.garble.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Contact colours: two-tone gradients, readable in every theme. */
val AvatarColours = listOf(
    Color(0xFF1DE9C8) to Color(0xFF0FA3B1),
    Color(0xFF8B6CFF) to Color(0xFF5B3FD9),
    Color(0xFFFF7A9C) to Color(0xFFD9466C),
    Color(0xFFFFB547) to Color(0xFFE0782A),
    Color(0xFF4FC3FF) to Color(0xFF2479E0),
    Color(0xFF7BE36A) to Color(0xFF2FA84F),
    Color(0xFFFF8F5A) to Color(0xFFD9502A),
    Color(0xFFB7C4D9) to Color(0xFF6B7B95),
)

@Composable
fun Avatar(emoji: String, colour: Int, size: Dp = 48.dp, ring: Boolean = false, modifier: Modifier = Modifier) {
    val (a, b) = AvatarColours[colour.mod(AvatarColours.size)]
    Box(
        modifier.size(size).clip(CircleShape)
            .background(Brush.linearGradient(listOf(a.copy(alpha = 0.95f), b)))
            .then(if (ring) Modifier.border(2.dp, Color.White.copy(alpha = 0.6f), CircleShape) else Modifier),
        contentAlignment = Alignment.Center,
    ) { Text(emoji, fontSize = (size.value * 0.46f).sp) }
}
