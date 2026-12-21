package dev.piremote

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import java.util.Locale
import java.util.UUID

private val tokenTypes = listOf("input" to "Input", "output" to "Output",
    "cacheRead" to "Cache reads", "cacheWrite" to "Cache writes")

private fun Long.number() = "%,d".format(Locale.US, this)
private fun Long.tokens() = if (this < 1000) toString()
    else "%.1f".format(Locale.US, this / 1000.0).removeSuffix(".0") + "k"

private fun JSONObject.valueText(key: String) = if (isNull(key)) "—" else optLong(key).number()
private fun JSONObject.tokenTotal() = if (tokenTypes.all { isNull(it.first) }) "—"
    else tokenTypes.sumOf { optLong(it.first) }.number()

@Composable
fun ContextPage(ui: RemoteUi) {
    var panel by remember(ui.id) { mutableStateOf("") }
    var compacted by remember(ui.id) { mutableStateOf(false) }
    var operation by remember(ui.id) { mutableStateOf("") }
    val chat = ui.chat
    val status = chat.optString("status")
    val demo = ui.state.snapshot?.optBoolean("demo") == true
    val back = { ui.route("chat") }
    val dismiss = { panel = "" }
    fun load() {
        ui.command("usage")
    }
    LaunchedEffect(ui.id, ui.online, status) {
        if (ui.online && status in listOf("idle", "running")) load()
        if (!ui.online) dismiss()
    }
    LaunchedEffect(ui.state.busy) {
        if (!ui.state.busy && panel == "progress") dismiss()
    }
    fun compact(confirm: Boolean) {
        when {
            !ui.online -> { dismiss(); ui.toast("Reconnect to compact context") }
            !chat.isNull("permission") -> { dismiss(); ui.toast("Review the permission request in chat first") }
            status == "running" -> panel = "busy"
            !chat.isNull("pending") -> { dismiss(); ui.toast("Recall or discard the pending message first") }
            status != "idle" || ui.state.busy -> { dismiss(); ui.toast("Wait for Pi to finish") }
            !confirm -> panel = "confirm"
            panel == "confirm" -> {
                panel = "progress"
                operation = UUID.randomUUID().toString()
                ui.command("compact", JSONObject().put("operation", operation)) {
                    if (!it.optBoolean("cancelled")) {
                        compacted = true
                    }
                    dismiss()
                }
            }
        }
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().heightIn(min = barHeight() - 1.dp).padding(start = 10.dp, end = 20.dp, bottom = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBtn("arrow-left", "Back to conversation", onClick = back)
            Column(Modifier.weight(1f).heightIn(min = 48.dp)) {
                Label("Context & usage", Modifier.semantics { heading() }, 17.0, 620, maxLines = 1, tracking = -.036)
                Label(chat.optString("title"), size = 13.0, color = pi.sub, maxLines = 1, tracking = -.288 / 13)
            }
            Label(if (demo) "Sample data" else "Est. breakdown", size = 13.0, color = pi.sub, tracking = -.288 / 13)
        }
        UsageLine()
        val data = ui.usage
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(start = 22.dp, end = 22.dp, top = 26.dp, bottom = 12.dp)) {
            if (data != null) {
                ContextWindow(data, chat.optString("model"), compacted)
                Spacer(Modifier.height(16.dp))
                UsageLine()
                Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Label("Session totals", Modifier.weight(1f), 16.0, 600, tracking = -.03)
                    Row(Modifier.heightIn(min = 48.dp).press("Session totals details") { panel = "details" },
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Label("Details", size = 14.0, weight = 540, color = pi.green, tracking = -.288 / 14)
                        Glyph("chevron-right", 16, pi.green)
                    }
                }
                Totals(data)
            } else if (!ui.online) UsageNote("Reconnect to view usage.")
            else Item("refresh-cw", "Refresh usage", onClick = ::load)
        }
        UsageLine()
        Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            if (compacted) {
                Row(Modifier.padding(bottom = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Glyph("circle-check", 20, pi.green)
                    Label("Context compacted · History preserved", size = 15.0, weight = 550, color = pi.green)
                }
            }
            UsageNote(if (compacted) "Context usage is an estimate until the model reports token usage again."
                else "Summarize earlier messages to make room. Your full chat history stays on the host.",
                Modifier.padding(bottom = 14.dp), TextAlign.Center)
            if (compacted) Wide("Back to conversation", onClick = back)
            else Wide("Compact context", enabled = !ui.state.busy) { compact(false) }
        }
        when (panel) {
            "details" -> if (data != null) TotalsDetails(data, demo, dismiss)
            "busy", "confirm" -> {
                val busy = panel == "busy"
                Sheet(if (busy) "Pi is still working" else "Compact context?", dismiss) { close ->
                    UsageNote(if (busy) "Wait for this run to finish or stop it first. Stopping keeps your changes and won’t compact context automatically."
                        else "Pi will replace older messages and tool results in its context with a summary. Some details may be left out. Recent messages stay in context and your full chat history is preserved.")
                    Row(Modifier.padding(top = 22.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Wide(if (busy) "Keep running" else "Cancel", modifier = Modifier.weight(.945f),
                            secondary = true, onClick = close)
                        Wide(if (busy) "Stop run" else "Compact now", modifier = Modifier.weight(1.055f),
                            enabled = !ui.state.busy) {
                            if (busy) {
                                dismiss()
                                if (status == "running" && ui.online) {
                                    val session = ui.id
                                    ui.command("stop") { result ->
                                        result.optJSONObject("pending")?.let {
                                            ui.prependDraft(session, it.optString("text"), chatImages(it))
                                        }
                                    }
                                }
                            } else compact(true)
                        }
                    }
                }
            }
            "progress" -> if (ui.state.busy) {
                val cancel: () -> Unit = {
                    dismiss()
                    if (ui.online && ui.state.busy) ui.command("cancelCompact", JSONObject().put("operation", operation))
                }
                Sheet("Compacting context", cancel) {
                    Row(Modifier.padding(bottom = 14.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        RunWave()
                        Label("Summarizing earlier messages…", size = 15.0, weight = 530)
                    }
                    Wide("Cancel", secondary = true, onClick = cancel)
                }
            }
        }
    }
}

@Composable
private fun UsageLine() = Spacer(Modifier.fillMaxWidth().height(1.dp).background(pi.line))

@Composable
private fun UsageNote(text: String, modifier: Modifier = Modifier, align: TextAlign = TextAlign.Start) =
    Label(text, modifier, 14.0, color = pi.sub, height = 1.55, tracking = -.028, align = align)

@Composable
private fun ContextWindow(data: JSONObject, model: String, compacted: Boolean) {
    val used = data.optLong("used", -1)
    val window = data.optLong("window")
    val estimated = data.optBoolean("estimated")
    val approx = if (estimated) "≈" else ""
    val known = used >= 0 && window > 0
    val free = (window - used).coerceAtLeast(0L)
    val colors = listOf(pi.green, pi.ink, pi.selected)
    val counts = listOf("conversation", "results", "instructions").map { data.optLong(it, -1) }
    val descriptions = listOf(
        "Conversation" to if (compacted) "A summary of earlier turns plus your recent messages and Pi’s replies."
            else "Your messages and Pi’s replies in the current context.",
        "Tool results" to "File contents, edits and command output included in Pi’s context.",
        "Instructions" to "System instructions, project guidance and tool definitions.",
    )
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Label("Context window", size = 16.0, weight = 600, tracking = -.03)
        Label(model, Modifier.weight(1f), 13.0, color = pi.sub, maxLines = 1,
            tracking = -.288 / 13, align = TextAlign.End)
    }
    // Android keeps Inter's full ascent/descent even at the reference's 1.1 line height.
    Row(Modifier.fillMaxWidth().padding(top = 12.5.dp, bottom = 13.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val percent = if (known) "$approx${(100.0 * used / window).coerceAtMost(100.0).toInt()}%" else "—"
        Label(percent, size = 52.0, weight = 620, height = 1.1, tracking = -.07)
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Label(if (known) (if (estimated) "Est. " else "") + "${used.tokens()} of ${window.tokens()} tokens"
                else if (used >= 0) "$approx${used.tokens()} tokens" else "Usage unavailable",
                size = 15.0, weight = 520, tracking = -.288 / 15, align = TextAlign.End)
            UsageNote(if (known) (if (estimated) "About " else "") + "${free.tokens()} available"
                else "Window unavailable", align = TextAlign.End)
        }
    }
    val line = pi.line
    Row(Modifier.fillMaxWidth().height(22.dp).clip(RoundedCornerShape(7.dp)),
        horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        if (known) counts.forEachIndexed { i, count ->
            if (count > 0) Spacer(Modifier.weight(count.toFloat()).fillMaxHeight().background(colors[i]))
        }
        if (!known || free > 0) Canvas(Modifier.weight(if (known) free.toFloat() else 1f)
            .fillMaxHeight().clipToBounds().background(pi.soft)) {
            val slant = size.height * .70f
            var x = -slant
            while (x < size.width) {
                drawLine(line, Offset(x, size.height), Offset(x + slant, 0f), 2.dp.toPx())
                x += 6.1.dp.toPx()
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    descriptions.forEachIndexed { i, (title, description) ->
        var open by remember { mutableStateOf(false) }
        val rotation by animateFloatAsState(if (open) 180f else 0f, tween(200, easing = cssEase))
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics {
            stateDescription = if (open) "Expanded" else "Collapsed"
        }.press(title) { open = !open }, horizontalArrangement = Arrangement.spacedBy(11.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.size(10.dp).background(colors[i], RoundedCornerShape(3.dp)))
            Label(title, Modifier.weight(1f), 15.0, tracking = -.288 / 15)
            Label(if (counts[i] < 0) "—" else "$approx${counts[i].tokens()}", size = 13.5,
                mono = true, tracking = -.035, height = 1.6)
            Glyph("chevron-down", 16, pi.sub, Modifier.rotate(rotation))
        }
        if (open) UsageNote(description, Modifier.padding(start = 21.dp, end = 25.dp, bottom = 12.dp))
    }
}

@Composable
private fun Totals(data: JSONObject) {
    val cost = if (data.isNull("cost")) "—" else "$%.2f".format(Locale.US, data.optDouble("cost"))
    val seconds = data.optLong("duration", -1) / 1000
    val duration = if (data.isNull("duration")) "—" else "${seconds / 60}m ${seconds % 60}s"
    val values = listOf("Tokens" to data.tokenTotal(), "Est. cost" to cost,
        "Duration" to duration, "Tool calls" to data.valueText("tools"))
    Column(Modifier.fillMaxWidth().background(pi.soft, RoundedCornerShape(18.dp))
        .padding(horizontal = 20.dp, vertical = 18.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        values.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                for ((key, value) in pair) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Label(key, size = 13.0, color = pi.sub, height = 1.5, tracking = -.288 / 13)
                        Label(value, size = 20.0, weight = 580, height = 1.5, tracking = -.05)
                    }
                }
            }
        }
    }
}

@Composable
private fun TotalsDetails(data: JSONObject, demo: Boolean, dismiss: () -> Unit) {
    Sheet("Session totals", dismiss) { close ->
        UsageNote((if (demo) "Sample usage" else "Usage") +
            " across all model calls, including tokens sent more than once. Compacting doesn’t reset these totals.")
        Column(Modifier.padding(vertical = 16.dp).fillMaxWidth().background(pi.soft, RoundedCornerShape(18.dp))
            .padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            for ((key, title) in tokenTypes) {
                if (key == "cacheWrite" && data.optLong(key) == 0L) continue
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Label(title, Modifier.weight(1f), 15.0, height = 1.5, tracking = -.288 / 15)
                    Label(data.valueText(key), size = 13.5, mono = true, height = 1.6, tracking = -.035)
                }
            }
            Column(Modifier.padding(top = 22.dp)) {
                Spacer(Modifier.fillMaxWidth().height(1.dp).background(pi.dot))
                Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Label("Total tokens", Modifier.weight(1f), 15.0, 700, height = 1.5, tracking = -.288 / 15)
                    Label(data.tokenTotal(), size = 13.5, mono = true, height = 1.6, tracking = -.035)
                }
            }
        }
        val tools = data.optInt("tools")
        val counts = data.optJSONObject("toolCounts") ?: JSONObject()
        val total = "${data.valueText("tools")} tool ${if (tools == 1) "call" else "calls"}"
        val groups = counts.keys().asSequence().map { name ->
            val n = counts.optInt(name)
            val label = if (name == "bash") "shell command" else name
            "$n $label" + if (n == 1) "" else "s"
        }.toList()
        val details = when (groups.size) {
            0 -> ""
            1 -> " · ${groups.first()}"
            else -> " · ${groups.dropLast(1).joinToString(", ")} and ${groups.last()}"
        }
        UsageNote("$total$details.", Modifier.padding(bottom = 20.dp))
        Wide("Done", onClick = close)
    }
}
