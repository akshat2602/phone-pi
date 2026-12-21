package dev.piremote

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.coroutineContext
import kotlin.math.abs

private data class GuideGesture(
    val id: String, val route: String, val icon: String, val title: String, val subtitle: String,
    val dx: Int = 0, val dy: Int = 0
)

private val guideGestures = listOf(
    GuideGesture("hold", "chat", "hand", "Hold a prompt", "Copy, quote, or fork a message"),
    GuideGesture("pull", "chat", "maximize-2", "Pull the composer up", "Open the full editor", dy = -160),
    GuideGesture("pin", "workspace", "pin", "Swipe right on a session", "Pin a task for quick access", dx = 110),
    GuideGesture("archive", "workspace", "archive", "Swipe left on a session", "Archive with Undo", dx = -110),
    GuideGesture("diff", "review", "file-diff", "Swipe across a patch", "Move to the adjacent file", dx = -125),
    GuideGesture("double", "chat", "pointer", "Double-tap the run status", "Expand all tool output"),
    GuideGesture("back", "review", "arrow-left", "Swipe inward from an edge", "Go back without losing a draft", dx = 105)
)

private class GuideRun(val ui: RemoteUi, val gesture: GuideGesture)

private class GuideTarget(val action: () -> Unit) {
    var bounds by mutableStateOf(Rect.Zero)
}

private class GuideState {
    var run by mutableStateOf<GuideRun?>(null)
    val targets = mutableStateMapOf<String, GuideTarget>()
    val progress = Animatable(0f)
    var start by mutableStateOf<Offset?>(null)
    var moving by mutableStateOf<GuideTarget?>(null)
}

private val LocalGuide = compositionLocalOf<GuideState?> { null }

internal val gestureDemo: String? @Composable get() = LocalGuide.current?.run?.gesture?.id

@Composable
fun GestureGuideHost(content: @Composable () -> Unit) {
    val guide = remember { GuideState() }
    val run = guide.run
    val page = run?.ui?.page
    var root by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(run, page) {
        if (run == null) return@LaunchedEffect
        val gesture = run.gesture
        guide.start = null
        guide.moving = null
        if (page != gesture.route) {
            guide.run = null
            return@LaunchedEffect
        }
        guide.progress.snapTo(0f)
        val target = withTimeoutOrNull(1800) {
            snapshotFlow { guide.targets[gesture.id]?.takeIf { !it.bounds.isEmpty } }.first { it != null }
        }
        if (target == null) {
            run.ui.toast(when (gesture.id) {
                "hold" -> "No prompt to hold in this session."
                "double" -> "No run status to expand."
                "pin", "archive" -> "No session in this list."
                "diff" -> "No patch to swipe."
                else -> "This gesture isn’t available here."
            })
            guide.run = null
            return@LaunchedEffect
        }
        delay(360)
        if (guide.targets[gesture.id] === target) {
            val reduced = coroutineContext[MotionDurationScale]?.scaleFactor == 0f
            if (!reduced && !target.bounds.isEmpty) {
                guide.start = target.bounds.center - root
                guide.moving = target
                guide.progress.animateTo(1f, tween(640, easing = ease))
            } else delay(640)
            guide.start = null
            guide.moving = null
            if (guide.targets[gesture.id] === target && run.ui.sheet.isEmpty()) {
                when (gesture.id) {
                    "pull" -> run.ui.expand(true)
                    "back" -> run.ui.route("chat")
                    else -> target.action()
                }
            }
        }
        guide.run = null
    }
    CompositionLocalProvider(LocalGuide provides guide) {
        Box(Modifier.fillMaxSize().onGloballyPositioned { root = it.positionInRoot() }) {
            content()
            val start = guide.start
            if (run != null && start != null) {
                val green = pi.green
                val gesture = run.gesture
                Canvas(Modifier.matchParentSize()) {
                    val at = guide.progress.value
                    val x = if (gesture.id == "back") 9.dp.toPx() else start.x
                    val y = if (gesture.dy != 0 || gesture.id == "double") start.y else minOf(start.y, 460.dp.toPx())
                    val center = Offset(x + gesture.dx.dp.toPx() * at, y + gesture.dy.dp.toPx() * at)
                    val scale = when (gesture.id) {
                        "hold" -> 1.3f - .6f * at
                        "double" -> 1f - .35f * (1f - abs((at * 4f % 2f) - 1f))
                        else -> 1f
                    }
                    drawCircle(green.copy(alpha = .22f), 21.dp.toPx() * scale, center)
                    drawCircle(green, 21.dp.toPx() * scale, center, style = Stroke(2.dp.toPx()))
                }
            }
        }
    }
}

@Composable
fun Modifier.gestureDemoTarget(gesture: String, onDemo: () -> Unit = {}): Modifier {
    val guide = LocalGuide.current ?: return this
    val action by rememberUpdatedState(onDemo)
    val target = remember(gesture) { GuideTarget { action() } }
    DisposableEffect(guide, gesture, target) {
        guide.targets[gesture] = target
        onDispose { if (guide.targets[gesture] === target) guide.targets.remove(gesture) }
    }
    return this.onGloballyPositioned { target.bounds = it.boundsInRoot() }.graphicsLayer {
        val demo = guide.run?.gesture
        translationX = if (guide.moving === target && demo != null)
            demo.dx.dp.toPx() * .62f * guide.progress.value else 0f
    }
}

@Composable
fun Gestures(ui: RemoteUi) {
    val guide = LocalGuide.current
    Column(Modifier.fillMaxSize()) {
        Bar(back = { ui.route(if (ui.id.isEmpty()) "workspace" else "chat") }, title = "Gesture guide")
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp)) {
            Label("Tap a gesture to play a demonstration. Each action is also available from a button or menu.",
                Modifier.padding(bottom = 10.dp), size = 14.0, color = pi.sub, height = 1.55)
            guideGestures.forEach { gesture ->
                Row(Modifier.fillMaxWidth().press("Play demonstration: ${gesture.title}") {
                    if (gesture.route != "workspace" && ui.id.isEmpty() && ui.lastChat.isEmpty()) {
                        ui.toast("Open a session first")
                        return@press
                    }
                    guide?.start = null
                    guide?.moving = null
                    guide?.run = GuideRun(ui, gesture)
                    if (gesture.route == "chat") ui.expand(false)
                    ui.panel("")
                    ui.route(gesture.route)
                }.padding(vertical = 19.dp), verticalAlignment = Alignment.CenterVertically) {
                    Glyph(gesture.icon, 21, pi.green)
                    Column(Modifier.weight(1f).padding(start = 14.dp, end = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Label(gesture.title, size = 15.0, weight = 510)
                        Label(gesture.subtitle, size = 13.0, color = pi.sub, height = 1.45)
                    }
                    Glyph("circle-play", 21)
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(pi.line))
            }
        }
    }
}
