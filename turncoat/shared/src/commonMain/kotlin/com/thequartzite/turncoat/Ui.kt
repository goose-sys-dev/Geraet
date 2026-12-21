package com.thequartzite.turncoat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

@Composable
fun Heading(text: String, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Text(p.heading(text), modifier = modifier.padding(top = 6.dp, bottom = 2.dp),
        style = MaterialTheme.typography.titleSmall, color = p.text)
}

@Composable
fun Dim(text: String, modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE) {
    Text(text, modifier = modifier, style = MaterialTheme.typography.bodySmall, color = LocalPalette.current.dim,
        maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}

/** A titled box: dashed-look border on retro themes ("[ SIZE ]"), card on modern ones. */
@Composable
fun Section(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPalette.current
    Column(
        modifier.fillMaxWidth()
            .border(BorderStroke(1.dp, if (p.retro) p.dim else p.faint), if (p.square) RoundedCornerShape(0) else RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(p.group(title), style = MaterialTheme.typography.titleSmall, color = p.text)
        content()
    }
}

@Composable
fun fieldColors() = LocalPalette.current.let { p ->
    OutlinedTextFieldDefaults.colors(
        focusedTextColor = p.text, unfocusedTextColor = p.text, cursorColor = p.text,
        focusedBorderColor = p.text, unfocusedBorderColor = p.faint,
        focusedContainerColor = p.field, unfocusedContainerColor = p.field,
        focusedLabelColor = p.text, unfocusedLabelColor = p.dim,
        focusedPlaceholderColor = p.dim, unfocusedPlaceholderColor = p.dim,
    )
}

@Composable
fun Field(value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, label: String? = null,
          placeholder: String? = null, singleLine: Boolean = true, minLines: Int = 1, password: Boolean = false,
          keyboard: KeyboardType = KeyboardType.Text) {
    OutlinedTextField(
        value = value, onValueChange = onChange, modifier = modifier.fillMaxWidth(),
        label = label?.let { { Text(it) } }, placeholder = placeholder?.let { { Text(it) } },
        singleLine = singleLine, minLines = minLines, colors = fieldColors(),
        textStyle = MaterialTheme.typography.bodyMedium,
        visualTransformation = if (password) androidx.compose.ui.text.input.PasswordVisualTransformation()
                               else androidx.compose.ui.text.input.VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
    )
}

@Composable
fun FieldTFV(value: TextFieldValue, onChange: (TextFieldValue) -> Unit, modifier: Modifier = Modifier,
             placeholder: String? = null, singleLine: Boolean = false, minLines: Int = 1) {
    OutlinedTextField(
        value = value, onValueChange = onChange, modifier = modifier.fillMaxWidth(),
        placeholder = placeholder?.let { { Text(it) } }, singleLine = singleLine, minLines = minLines,
        colors = fieldColors(), textStyle = MaterialTheme.typography.bodyMedium,
    )
}

/** Primary action: filled phosphor block on retro themes. */
@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
                  danger: Boolean = false) {
    val p = LocalPalette.current
    Button(
        onClick = onClick, enabled = enabled, modifier = modifier.heightIn(min = 48.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (danger) p.bad else if (p.retro) p.text else p.accent,
            contentColor = if (p.retro || danger) p.bg else Color.White,
            disabledContainerColor = p.faint, disabledContentColor = p.dim,
        ),
        shape = if (p.square) RoundedCornerShape(0) else RoundedCornerShape(10.dp),
    ) { Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis) }
}

@Composable
fun GhostButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val p = LocalPalette.current
    OutlinedButton(
        onClick = onClick, enabled = enabled, modifier = modifier.heightIn(min = 44.dp),
        border = BorderStroke(1.dp, if (enabled) p.dim else p.faint),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = p.text, disabledContentColor = p.faint),
        shape = if (p.square) RoundedCornerShape(0) else RoundedCornerShape(10.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
    ) { Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1) }
}

@Composable
fun CheckRow(text: String, checked: Boolean, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) {
    val p = LocalPalette.current
    Row(modifier.fillMaxWidth().heightIn(min = 44.dp).clickable { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked, onChange, colors = CheckboxDefaults.colors(
            checkedColor = if (p.retro) p.text else p.accent, uncheckedColor = p.dim, checkmarkColor = p.bg))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = p.text)
    }
}

/** A label + a dropdown of (label, value) pairs. */
@Composable
fun <T> Chooser(label: String?, options: List<Pair<String, T>>, value: T, onChange: (T) -> Unit,
                modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    var open by remember { mutableStateOf(false) }
    val current = options.firstOrNull { it.second == value }?.first ?: value.toString()
    Column(modifier) {
        if (label != null) Dim(label)
        Box {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 44.dp)
                    .background(p.field).border(1.dp, p.faint, if (p.square) RoundedCornerShape(0) else RoundedCornerShape(8.dp))
                    .clickable { open = true }.padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(current, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = p.text,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("▾", color = p.text, fontSize = 16.sp)
            }
            DropdownMenu(open, { open = false }, Modifier.background(p.panel)) {
                options.forEach { (name, v) ->
                    DropdownMenuItem(text = { Text(name, color = if (v == value) p.bright else p.text,
                        style = MaterialTheme.typography.bodyMedium) },
                        onClick = { onChange(v); open = false })
                }
            }
        }
    }
}

/** Slider with a live value read-out. */
@Composable
fun SliderRow(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit,
              decimals: Int = 2, steps: Int = 0, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val p = LocalPalette.current
    Column(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Dim(label, Modifier.weight(1f))
            Text(if (decimals == 0) value.roundToInt().toString() else fmt(value, decimals),
                color = if (enabled) p.text else p.dim, style = MaterialTheme.typography.bodyMedium)
        }
        Slider(value, onChange, valueRange = range, steps = steps, enabled = enabled,
            colors = SliderDefaults.colors(thumbColor = if (p.retro) p.text else p.accent,
                activeTrackColor = if (p.retro) p.dim else p.accent, inactiveTrackColor = p.faint))
    }
}

@Composable
fun ButtonRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically, content = content)
}

/** The app-wide message box, with the goose. */
@Composable
fun GooseDialog(d: Dialog, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onDismiss) { Text("OK", color = p.text) } },
        icon = { Goose(d.goose, 72.dp, p.panel) },
        title = { Text(d.title, style = MaterialTheme.typography.titleMedium, color = p.text) },
        text = { Text(d.message, style = MaterialTheme.typography.bodyMedium, color = p.text) },
        containerColor = p.panel,
        shape = if (p.square) RoundedCornerShape(0) else RoundedCornerShape(16.dp),
    )
}

@Composable fun Gap(h: Int = 8) = Spacer(Modifier.size(h.dp))
@Composable fun HGap(w: Int = 8) = Spacer(Modifier.width(w.dp))
@Composable fun maxContent() = Modifier.widthIn(max = 720.dp)

/** Retro/soviet/vapor/metro heading treatment, like the desktop's heading_text. */
fun headingText(base: String, p: Palette): String = when {
    p.retro -> "> ${base.uppercase()}"
    p.style == "soviet" -> "★ ${base.uppercase()}"
    p.style == "metro" -> base.lowercase()
    else -> base
}
