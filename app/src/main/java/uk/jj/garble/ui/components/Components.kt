// SPDX-License-Identifier: GPL-3.0-only
// Garble – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.

package uk.jj.garble.ui.components

import uk.jj.garble.R
import uk.jj.garble.Str
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uk.jj.garble.ui.shownLocale
import uk.jj.garble.ui.theme.Manrope
import uk.jj.garble.ui.theme.P
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import java.util.Locale

val CardShape = RoundedCornerShape(22.dp)
val ButtonShape = RoundedCornerShape(18.dp)

/** Frosted glass card. */
@Composable
fun GlassCard(modifier: Modifier = Modifier, padding: Dp = 18.dp, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val p = P
    Column(
        modifier
            .clip(CardShape)
            .background(if (p.dark) p.surface else p.surfaceStrong)
            .border(1.dp, p.border, CardShape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(padding),
        content = content,
    )
}

/**
 * Words in a tight place: buttons, pills and the bottom bar. English is always drawn at its own size. A longer
 * translation is drawn up to a fifth smaller, so it stays on one line, or at least keeps its longest word whole.
 */
@Composable
fun FitText(text: String, style: TextStyle) {
    if (shownLocale() == Locale.UK) { Text(text, style = style); return }
    val measurer = rememberTextMeasurer()
    BoxWithConstraints {
        val width = constraints.maxWidth
        val scale = remember(text, style, width) {
            fun fits(s: Float, words: List<String>) = words.all { measurer.measure(it, style.copy(fontSize = style.fontSize * s), softWrap = false, maxLines = 1).size.width <= width }
            val sizes = listOf(1f, 0.95f, 0.9f, 0.85f, 0.79f)
            sizes.firstOrNull { fits(it, listOf(text)) } ?: sizes.firstOrNull { fits(it, text.split(' ')) } ?: 0.79f
        }
        Text(text, style = style.copy(fontSize = style.fontSize * scale), textAlign = TextAlign.Center)
    }
}

/** Teal-to-cyan gradient button with a gentle press. */
@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, busy: Boolean = false, icon: ImageVector? = null, onClick: () -> Unit) {
    val p = P
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, tween(120), label = "press")
    val alpha by animateFloatAsState(if (enabled) 1f else 0.4f, tween(200), label = "enabled")
    Box(
        modifier
            .scale(scale)
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(ButtonShape)
            .background(Brush.linearGradient(listOf(p.teal.copy(alpha = alpha), p.cyan.copy(alpha = alpha))))
            .clickable(interactionSource = source, indication = null, enabled = enabled && !busy, role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (busy) CircularProgressIndicator(Modifier.size(22.dp), color = p.onAccent, strokeWidth = 2.5.dp)
        else Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) { Icon(icon, null, tint = p.onAccent, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(10.dp)) }
            FitText(text, MaterialTheme.typography.labelLarge.copy(color = p.onAccent))
        }
    }
}

/** Quiet glass button. */
@Composable
fun SecondaryButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, icon: ImageVector? = null, tint: Color? = null, onClick: () -> Unit) {
    val p = P
    val c = tint ?: p.teal
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .clip(ButtonShape)
            .background(if (p.dark) p.surface else p.surfaceStrong)
            .border(1.dp, c.copy(alpha = if (enabled) 0.35f else 0.12f), ButtonShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) { Icon(icon, null, tint = c.copy(alpha = if (enabled) 1f else 0.4f), modifier = Modifier.size(20.dp)); Spacer(Modifier.width(10.dp)) }
            FitText(text, MaterialTheme.typography.labelLarge.copy(color = c.copy(alpha = if (enabled) 1f else 0.4f)))
        }
    }
}

/** Password box: dots by default, eye to show, never autocorrected or remembered by the keyboard. */
@Composable
fun PasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    imeAction: ImeAction = ImeAction.Done,
    onAction: (() -> Unit)? = null,
    focusRequester: FocusRequester? = null,
    isError: Boolean = false,
    enabled: Boolean = true,
) {
    val p = P
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    var shown by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = { if (it.length <= 256) onValueChange(it) },
        modifier = modifier.fillMaxWidth().then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier),
        label = { Text(label, fontFamily = Manrope) },
        singleLine = true,
        enabled = enabled,
        isError = isError,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = p.text),
        visualTransformation = if (shown) VisualTransformation.None else PasswordVisualTransformation('●'),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = imeAction, autoCorrectEnabled = false),
        keyboardActions = KeyboardActions(
            onDone = { onAction?.invoke() ?: focus.clearFocus() },
            onNext = { if (onAction != null) onAction() else focus.moveFocus(androidx.compose.ui.focus.FocusDirection.Next) },
            onGo = { onAction?.invoke() ?: focus.clearFocus() }
        ),
        trailingIcon = {
            IconButton(onClick = { shown = !shown }, modifier = Modifier.semantics { contentDescription = if (shown) Str.t(R.string.hide_password) else Str.t(R.string.show_password) }) {
                Icon(if (shown) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, null, tint = p.muted)
            }
        },
        shape = RoundedCornerShape(16.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = p.teal, unfocusedBorderColor = p.border, errorBorderColor = p.danger,
            focusedLabelColor = p.teal, unfocusedLabelColor = p.muted, cursorColor = p.teal,
            focusedContainerColor = if (p.dark) p.surface else p.surfaceStrong, unfocusedContainerColor = if (p.dark) p.surface else p.surfaceStrong,
            disabledContainerColor = if (p.dark) p.surface else p.surfaceStrong,
        ),
    )
}

/** Four-segment strength bar with a label and a plain-English crack time. */
@Composable
fun StrengthMeter(score: Int, label: String, detail: String, modifier: Modifier = Modifier) {
    val p = P
    val colour by animateColorAsState(
        when (score) { -1 -> p.muted; 0 -> p.danger; 1 -> p.warn; 2 -> Color(0xFFE8D44D); 3 -> p.teal; else -> p.success }, tween(250), label = "strength",
    )
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (i in 0 until 4) {
                val on = score >= 1 && i < score || (score == 0 && i == 0)
                val a by animateFloatAsState(if (on) 1f else 0f, tween(250), label = "seg$i")
                Box(Modifier.weight(1f).height(6.dp).clip(CircleShape).background(p.border)) {
                    Box(Modifier.fillMaxWidth(a).height(6.dp).clip(CircleShape).background(colour))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = colour)
            Spacer(Modifier.width(8.dp))
            Text(detail, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Small capitalised section label. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(text.uppercase(shownLocale()), style = MaterialTheme.typography.labelSmall, color = P.faint, modifier = modifier.padding(start = 6.dp, bottom = 8.dp, top = 22.dp))
}

/** Settings row with icon tile, title, subtitle and optional trailing content. */
@Composable
fun SettingRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    tint: Color? = null,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = P.faint) },
) {
    val p = P
    val c = tint ?: p.teal
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .then(if (onClick != null) Modifier.clickable(enabled = enabled, onClick = onClick) else Modifier)
            .padding(horizontal = 10.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(c.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = c, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = if (enabled) (if (tint == p.danger) p.danger else p.text) else p.faint)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 2.dp))
        }
        if (trailing != null) { Spacer(Modifier.width(10.dp)); trailing() }
    }
}

@Composable
fun GarbleSwitch(checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true) {
    val p = P
    Switch(
        checked = checked, onCheckedChange = onChange, enabled = enabled,
        colors = SwitchDefaults.colors(
            checkedThumbColor = p.onAccent, checkedTrackColor = p.teal, checkedBorderColor = p.teal,
            uncheckedThumbColor = p.muted, uncheckedTrackColor = Color.Transparent, uncheckedBorderColor = p.border,
        ),
    )
}

/** Big centred empty state with a glowing illustrated icon. */
@Composable
fun EmptyState(icon: ImageVector, title: String, body: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    val p = P
    Column(modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(132.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(132.dp)) {
                drawCircle(Brush.radialGradient(listOf(p.teal.copy(alpha = 0.22f), Color.Transparent)), radius = size.minDimension / 2)
                drawCircle(p.teal.copy(alpha = 0.18f), radius = size.minDimension * 0.33f, style = Stroke(1.dp.toPx()))
                drawCircle(p.violet.copy(alpha = 0.12f), radius = size.minDimension * 0.46f, style = Stroke(1.dp.toPx()))
                drawArc(Brush.sweepGradient(listOf(Color.Transparent, p.teal, Color.Transparent)), -90f, 120f, false,
                    topLeft = Offset(size.width * 0.17f, size.height * 0.17f), size = Size(size.width * 0.66f, size.height * 0.66f), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
            }
            Box(Modifier.size(64.dp).clip(RoundedCornerShape(20.dp)).background(Brush.linearGradient(listOf(p.teal.copy(alpha = 0.22f), p.cyan.copy(alpha = 0.12f)))).border(1.dp, p.teal.copy(alpha = 0.35f), RoundedCornerShape(20.dp)), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = p.teal, modifier = Modifier.size(30.dp))
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 8.dp))
        if (action != null) { Spacer(Modifier.height(22.dp)); action() }
    }
}

/** Little rounded pill, e.g. "No internet permission". */
@Composable
fun Pill(text: String, icon: ImageVector? = null, colour: Color? = null, modifier: Modifier = Modifier) {
    val p = P
    val c = colour ?: p.teal
    Row(
        modifier.clip(CircleShape).background(c.copy(alpha = 0.12f)).border(BorderStroke(1.dp, c.copy(alpha = 0.28f)), CircleShape).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, null, tint = c, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(6.dp)) }
        FitText(text, LocalTextStyle.current.copy(fontFamily = Manrope, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = c))
    }
}

/** Screen title block used at the top of each tab. */
@Composable
fun ScreenTitle(title: String, subtitle: String? = null, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(top = 18.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineMedium)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp))
        }
        if (trailing != null) trailing()
    }
}

/** Shaped divider line inside cards. */
@Composable
fun Hairline(modifier: Modifier = Modifier) { Box(modifier.fillMaxWidth().padding(horizontal = 10.dp).height(1.dp).background(P.border)) }

/** Simple rounded rect drawn behind content (used for code previews). */
fun androidx.compose.ui.graphics.drawscope.DrawScope.roundRect(colour: Color, radius: Float) = drawRoundRect(colour, cornerRadius = CornerRadius(radius, radius))
