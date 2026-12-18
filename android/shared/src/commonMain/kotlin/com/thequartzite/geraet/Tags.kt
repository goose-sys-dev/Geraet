package com.thequartzite.geraet

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.ktor.http.HttpMethod
import io.ktor.http.encodeURLParameter
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

/** Danbooru's public tag list: NovelAI's image models use Danbooru-style tags. */
object Danbooru {
    var base = "https://danbooru.donmai.us"
    private val CATS = mapOf("general" to 0, "artist" to 1, "copyright" to 3, "character" to 4, "meta" to 5)

    val STYLE_TAGS = listOf(
        "anime coloring", "flat color", "cel shading", "realistic", "photorealistic", "semi-realistic", "sketch",
        "lineart", "monochrome", "greyscale", "limited palette", "pastel colors", "watercolor (medium)",
        "oil painting (medium)", "acrylic paint (medium)", "gouache (medium)", "colored pencil (medium)",
        "graphite (medium)", "ink (medium)", "marker (medium)", "pastel (medium)", "crayon (medium)",
        "traditional media", "painting (medium)", "impasto", "pixel art", "1980s (style)", "1990s (style)",
        "2000s (style)", "retro artstyle", "official art", "game cg", "chibi", "ukiyo-e", "art nouveau",
        "art deco", "pop art", "impressionism", "surreal", "cyberpunk", "steampunk", "dieselpunk", "atompunk",
        "gothic", "minimalism", "abstract", "pointillism", "halftone", "screentones", "manga", "comic",
        "western comics (style)", "cartoonized", "toon (style)", "faux traditional media", "faux figure",
        "papercraft", "paper cutout", "stained glass", "mosaic", "blueprint (medium)", "vaporwave", "synthwave",
        "glitch", "film grain", "chromatic aberration", "bloom", "depth of field", "lens flare", "bokeh",
        "backlighting", "rim lighting", "dramatic lighting", "high contrast", "muted color", "sepia")

    /** Tags whose name contains the query (or matches a * pattern), most used first. */
    suspend fun tags(query: String, category: String?, limit: Int = 60): List<NovelAI.Tag> {
        val q = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString("_")
        val params = mutableListOf("search[order]" to "count", "search[hide_empty]" to "yes",
            "search[is_deprecated]" to "no", "limit" to "$limit")
        if (q.isNotEmpty()) params += "search[name_matches]" to (if ("*" in q) q else "*$q*")
        if (category != null) params += "search[category]" to "${CATS[category]}"
        val url = "$base/tags.json?" + params.joinToString("&") { (k, v) -> k.encodeURLParameter() + "=" + v.encodeURLParameter() }
        val r = Http.call(HttpMethod.Get, url, null, headers = mapOf("User-Agent" to "Geraet/$APP_VERSION (NovelAI client; tag lookup)"), raw = true)
        if (r.code == 429) throw ApiError("Danbooru: too many lookups, wait a moment.")
        if (r.code !in 200..299) throw ApiError("Danbooru: HTTP ${r.code}")
        return (r.json() as? JsonArray ?: JsonArray(emptyList())).mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val name = o.str("name")?.replace('_', ' ')?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            NovelAI.Tag(if (o.num("category")?.toInt() == 1) "artist:$name" else name, o.num("post_count")?.toInt())
        }
    }

    /** NovelAI's suggestions topped up from Danbooru when there are few (and for artist: lookups). */
    suspend fun merge(nai: List<NovelAI.Tag>, frag: String): List<NovelAI.Tag> {
        val low = frag.trim().lowercase()
        val artist = low.startsWith("artist:")
        if (nai.size >= 6 && !artist) return nai
        val q = low.removePrefix("artist:").trim()
        if (q.length < 2) return nai
        val extra = try { tags("$q*", if (artist) "artist" else null, 12) } catch (e: Exception) { return nai }
        val have = nai.map { it.tag.lowercase() }.toSet()
        val sorted = if (artist) extra else extra.filterNot { it.tag.startsWith("artist:") } + extra.filter { it.tag.startsWith("artist:") }
        return nai + sorted.filter { it.tag.lowercase() !in have }
    }

    /** Puts tags into a comma-separated prompt at the cursor, tidying the commas. */
    fun insert(v: TextFieldValue, tags: List<String>): TextFieldValue {
        val pos = v.selection.end.coerceIn(0, v.text.length)
        val before = v.text.substring(0, pos).trimEnd()
        val after = v.text.substring(pos).trimStart()
        var ins = tags.joinToString(", ")
        if (before.isNotEmpty()) ins = if (before.last() in ",\n|") " $ins" else ", $ins"
        val caret = before.length + ins.length
        if (after.isNotEmpty() && after.first() !in ",\n|") ins += ", "
        val t = before + ins + after
        return TextFieldValue(t, TextRange(caret.coerceAtMost(t.length)))
    }
}

@Composable
fun TagBrowser(app: AppState, onAdd: (List<String>) -> Unit, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    var kind by remember { mutableStateOf("style") }
    var query by remember { mutableStateOf("") }
    var limit by remember { mutableIntStateOf(60) }
    var tags by remember { mutableStateOf<List<NovelAI.Tag>>(emptyList()) }
    var status by remember { mutableStateOf("") }
    val picked = remember { mutableStateListOf<String>() }
    LaunchedEffect(kind, query, limit) {
        if (kind == "style" && query.isBlank()) {
            tags = Danbooru.STYLE_TAGS.map { NovelAI.Tag(it) }
            status = "Common styles and mediums — search to find more, with how often each is used."
            return@LaunchedEffect
        }
        delay(350)
        status = "Looking up…"
        status = try {
            tags = Danbooru.tags(query, when (kind) { "artist" -> "artist"; "style" -> "general"; else -> null }, limit)
            if (tags.isEmpty()) "Nothing found. Try a shorter search." else if (tags.size == 1) "1 tag" else "${tags.size} tags"
        } catch (e: Exception) { errText(e) }
    }
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
        val add = { if (picked.isNotEmpty()) { onAdd(picked.toList()); app.flash("Added ${picked.joinToString(", ")}."); onDismiss() } }
        Column(Modifier.fillMaxSize().background(p.bg).systemBarsPadding().imePadding().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Heading("Tag browser", Modifier.weight(1f))
                if (picked.isNotEmpty()) { PrimaryButton("Add ${picked.size}", add); HGap(8) }
                GhostButton("Close", onDismiss)
            }
            Dim("NovelAI's image models understand Danbooru tags. The number is how many Danbooru images use the tag: " +
                "higher usually means the model knows it better. Tap tags to pick them, then Add.")
            Chooser(null, listOf("Art styles & mediums" to "style", "Artists" to "artist", "All tags" to "all"), kind, { kind = it; limit = 60 })
            Field(query, { query = it; limit = 60 }, placeholder = "Search anywhere in the name, e.g. watercolor, retro, ink…")
            Dim(status)
            LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                items(tags, key = { it.tag }) { t ->
                    val on = t.tag in picked
                    Row(Modifier.fillMaxWidth().background(if (on) p.accent.copy(alpha = 0.25f) else p.bg)
                        .clickable { if (on) picked.remove(t.tag) else picked += t.tag }.padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text((if (on) "✓ " else "") + t.tag, Modifier.weight(1f), color = p.text, style = MaterialTheme.typography.bodyLarge)
                        t.count?.let { Dim(compactCount(it)) }
                    }
                }
                if (tags.size >= limit && limit < 1000 && !(kind == "style" && query.isBlank())) item {
                    GhostButton("Load more", { limit = (limit + 100).coerceAtMost(1000) }, Modifier.fillMaxWidth())
                }
            }
            PrimaryButton(if (picked.isEmpty()) "Tap tags to pick them" else "Add ${picked.size} to prompt", add, Modifier.fillMaxWidth())
        }
    }
}

fun compactCount(n: Int): String = when {
    n >= 1_000_000 -> fmt(n / 1_000_000.0, 1) + "M"
    n >= 1_000 -> fmt(n / 1_000.0, 1) + "k"
    else -> "$n"
}
