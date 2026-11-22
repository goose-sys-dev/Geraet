package com.thequartzite.geraet

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** The tag being typed at the cursor: (fragment, start, end). Mirrors the desktop logic. */
fun tagFragment(text: String, cursor: Int): Triple<String, Int, Int> {
    val pos = cursor.coerceIn(0, text.length)
    val before = text.substring(0, pos)
    var start = (listOf(',', '\n', '|').maxOf { before.lastIndexOf(it) }) + 1
    val weight = before.lastIndexOf("::")
    if (weight >= 0 && weight + 2 > start) start = weight + 2
    while (start < pos && text[start] in " \t{}[]()") start++
    var end = pos
    while (end < text.length && text[end] !in ",\n|{}[]()" && !text.startsWith("::", end)) end++
    return Triple(text.substring(start, pos), start, end)
}

/** Replaces the fragment with `tag` and a comma (unless one follows already). */
fun insertTag(v: TextFieldValue, tag: String): TextFieldValue {
    val (_, start, end) = tagFragment(v.text, v.selection.start)
    val rest = v.text.substring(end).trimStart(' ')
    val ins = if (rest.startsWith(",") || rest.startsWith(")") || rest.startsWith("]") || rest.startsWith("}") || rest.startsWith(":")) tag else "$tag, "
    val text = v.text.substring(0, start) + ins + v.text.substring(end)
    return TextFieldValue(text, TextRange(start + ins.length))
}

fun fmtCount(n: Int): String = when { n >= 10000 -> "10k+"; n >= 1000 -> "%.1fk".format(n / 1000.0); else -> n.toString() }

/**
 * A text field that suggests tags as you type; tap a chip to insert it.
 * suggest runs on a background thread; return an empty list for nothing.
 */
@Composable
fun TagField(
    value: TextFieldValue, onChange: (TextFieldValue) -> Unit, suggest: (String) -> List<NovelAI.Tag>,
    modifier: Modifier = Modifier, enabled: Boolean = true, minChars: Int = 2, placeholder: String? = null,
    minLines: Int = 1, singleLine: Boolean = false, onError: (String) -> Unit = {},
) {
    val p = LocalPalette.current
    var tags by remember { mutableStateOf<List<NovelAI.Tag>>(emptyList()) }
    var suppressed by remember { mutableStateOf("") }
    val cache = remember { mutableStateMapOf<String, List<NovelAI.Tag>>() }
    val (frag, _, _) = tagFragment(value.text, value.selection.start)
    val q = frag.trim()
    LaunchedEffect(q, enabled) {
        if (!enabled || q.length < minChars || q.replace(".", "").all { it.isDigit() } || q == suppressed) { tags = emptyList(); return@LaunchedEffect }
        delay(220)
        tags = cache[q.lowercase()] ?: try {
            withContext(Dispatchers.IO) { suggest(q) }.also { cache[q.lowercase()] = it }
        } catch (e: Exception) { onError(e.message ?: e.toString()); emptyList() }
    }
    Column(modifier.fillMaxWidth()) {
        FieldTFV(value, { onChange(it) }, placeholder = placeholder, minLines = minLines, singleLine = singleLine)
        if (tags.isNotEmpty() && q.length >= minChars) {
            LazyRow(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(tags.take(12), key = { it.tag }) { t ->
                    Row(
                        Modifier.heightIn(min = 40.dp)
                            .background(p.panel)
                            .border(1.dp, if (p.retro) p.text else p.accent, if (p.square) RoundedCornerShape(0) else RoundedCornerShape(20.dp))
                            .clickable {
                                suppressed = t.tag
                                onChange(insertTag(value, t.tag))
                                tags = emptyList()
                            }
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(t.tag, style = MaterialTheme.typography.bodyMedium, color = p.text)
                        t.count?.let { Text("  " + fmtCount(it), style = MaterialTheme.typography.bodySmall, color = p.dim) }
                    }
                }
            }
        }
    }
}
