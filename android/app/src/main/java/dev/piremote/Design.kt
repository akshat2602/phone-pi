package dev.piremote

import android.content.Context
import android.view.HapticFeedbackConstants
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Immutable
data class PiColors(
    val paper: Color, val ink: Color, val sub: Color, val selected: Color, val soft: Color,
    val field: Color, val validation: Color, val failure: Color, val failureTitle: Color,
    val green: Color, val positive: Color, val negative: Color, val line: Color, val dot: Color,
)

private val light = PiColors(
    Color(0xfffaf4e8), Color(0xff18202b), Color(0xff736c61), Color(0xffbfb19c), Color(0xffeee6d7),
    Color(0xff736c61), Color(0xff943b54), Color(0xfffbe5e7), Color(0xff943b54),
    Color(0xff14674b), Color(0xffe2f3e9), Color(0xfffbe5e7), Color(0xffd7d1c5), Color(0xffc8c2b6),
)
private val dark = PiColors(
    Color(0xff171e2a), Color(0xffeef4ff), Color(0xff939eae), Color(0xff556277), Color(0xff354155),
    Color(0xff8995a8), Color(0xffffb4ab), Color(0xff492f39), Color(0xffffb4ae),
    Color(0xff89e5bf), Color(0xff16453c), Color(0xff542e3b), Color(0xff373f4c), Color(0xff454d5b),
)
private val oled = dark.copy(paper = Color.Black, soft = Color(0xff1c2532), line = Color(0xff303948))
private val LocalPi = compositionLocalOf { light }
val pi: PiColors @Composable get() = LocalPi.current

internal val ease = CubicBezierEasing(.2f, 0f, 0f, 1f)
internal val cssEase = CubicBezierEasing(.25f, .1f, .25f, 1f)

@Composable
fun PiTheme(mode: String, content: @Composable () -> Unit) {
    val target = when (mode) {
        "light" -> light
        "dark" -> dark
        "oled" -> oled
        else -> if (isSystemInDarkTheme()) dark else light
    }
    val ink by animateColorAsState(target.ink, tween(250, easing = cssEase))
    val paper by animateColorAsState(target.paper, tween(250, easing = cssEase))
    CompositionLocalProvider(
        LocalPi provides target.copy(ink = ink, paper = paper),
        LocalTextSelectionColors provides TextSelectionColors(target.green, target.selected),
        content = content,
    )
}

// Compose matches a declared face before applying variations. Include the intermediate CSS weights.
@OptIn(ExperimentalTextApi::class)
private fun variableFont(resource: Int, maxWeight: Int) = FontFamily(
    (100..maxWeight step 10).map {
        Font(resource, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it)))
    }
)

val inter: FontFamily = variableFont(R.font.inter, 900)
val jet: FontFamily = variableFont(R.font.jetbrains_mono, 800)

@Composable
fun Label(
    text: String, modifier: Modifier = Modifier, size: Double = 16.0, weight: Int = 400,
    color: Color = pi.ink, mono: Boolean = false, maxLines: Int = Int.MAX_VALUE,
    tracking: Double = -.018, height: Double = 1.22, align: TextAlign = TextAlign.Start,
) {
    BasicText(
        text, modifier,
        style = TextStyle(
            color = color, fontFamily = if (mono) jet else inter,
            fontFeatureSettings = if (mono) "'liga' 0, 'calt' 0" else null,
            fontWeight = FontWeight(weight), fontSize = size.sp, letterSpacing = tracking.em,
            textAlign = align, lineHeight = height.em, textMotion = TextMotion.Animated,
            platformStyle = PlatformTextStyle(includeFontPadding = false),
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
        ),
        maxLines = maxLines, overflow = TextOverflow.Ellipsis,
    )
}

@Composable
fun Glyph(name: String, size: Int = 20, color: Color = pi.ink, modifier: Modifier = Modifier) {
    val paths = remember(name) {
        val data = when (name) {
            "menu" -> listOf("M1.5 7H20.5M1.5 15H13.5")
            else -> iconPaths[name] ?: iconPaths.getValue("circle-help")
        }
        data.map { PathParser().parsePathString(it).toPath() }
    }
    val viewport = when (name) { "pi" -> 16f; "menu" -> 22f; else -> 24f }
    val width = when (name) { "square", "arrow-up" -> 2.3f; "menu" -> 2f; else -> 1.85f }
    Canvas(modifier.size(size.dp)) {
        scale(this.size.minDimension / viewport, pivot = Offset.Zero) {
            val stroke = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round)
            for (path in paths) {
                if (name == "pi" || name == "square") drawPath(path, color)
                if (name != "pi") drawPath(path, color, style = stroke)
            }
        }
    }
}

fun Modifier.press(label: String, enabled: Boolean = true, onClick: () -> Unit): Modifier =
    semantics { contentDescription = label }.control(label, enabled, onClick = onClick)

private fun Modifier.control(
    label: String, enabled: Boolean, shape: Shape = RectangleShape, hover: Boolean = false,
    onClick: () -> Unit,
) = composed {
    val view = LocalView.current
    val appearance = remember(view) { view.context.getSharedPreferences("appearance", Context.MODE_PRIVATE) }
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val focused by interactions.collectIsFocusedAsState()
    val hovered by interactions.collectIsHoveredAsState()
    val scale by animateFloatAsState(if (pressed) .965f else 1f, tween(180, easing = ease))
    val background by animateColorAsState(
        if (hover && hovered) pi.soft else pi.soft.copy(alpha = 0f), tween(160, easing = cssEase),
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
        alpha = if (enabled) 1f else .52f
    }.then(if (focused) Modifier.border(2.dp, pi.green, shape) else Modifier)
        .then(if (hover) Modifier.background(background, shape) else Modifier)
        .clickable(interactions, indication = null, enabled = enabled, role = Role.Button,
            onClickLabel = label) {
            if (appearance.getBoolean("haptics", false)) {
                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            }
            onClick()
        }
}

@Composable
fun IconBtn(
    name: String, label: String, modifier: Modifier = Modifier, color: Color = pi.ink,
    enabled: Boolean = true, onClick: () -> Unit,
) {
    Box(
        modifier.size(48.dp).semantics { contentDescription = label }
            .control(label, enabled, CircleShape, hover = true, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        val size = when (name) { "maximize-2", "ellipsis", "chevron-left", "chevron-right" -> 18; else -> 22 }
        Glyph(name, size, color)
    }
}

@Composable
fun Wide(
    text: String, icon: String? = null, modifier: Modifier = Modifier,
    enabled: Boolean = true, secondary: Boolean = false, onClick: () -> Unit,
) {
    val color = if (secondary) pi.ink else pi.paper
    Row(
        modifier.fillMaxWidth().heightIn(min = 52.dp)
            .control(text, enabled, CircleShape, onClick = onClick)
            .then(if (secondary) Modifier.border(1.dp, pi.dot, CircleShape)
                else Modifier.background(pi.ink, CircleShape))
            .padding(horizontal = if (secondary) 1.dp else 20.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Glyph(icon, 20, color)
        Label(text, weight = 550, color = color, align = TextAlign.Center)
    }
}

private val LocalInSheet = compositionLocalOf { false }

@Composable
fun Item(
    icon: String, title: String, subtitle: String = "", end: String? = null,
    enabled: Boolean = true, onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .control(title, enabled, RoundedCornerShape(14.dp), hover = true, onClick = onClick)
            .padding(start = if (LocalInSheet.current) 5.dp else 10.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Glyph(icon, 21)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Label(title, size = 15.0, weight = 510, tracking = -.288 / 15)
            if (subtitle.isNotEmpty()) Label(subtitle, size = 13.0, color = pi.sub, tracking = -.288 / 13)
        }
        if (end != null) Glyph(end, color = if (end == "check") pi.green else pi.ink)
    }
}

// Keep the divider at 114 dp where the real cutout leaves room for 48 dp controls.
@Composable
internal fun barHeight() = with(LocalDensity.current) {
    (114.dp - WindowInsets.safeDrawing.getTop(this).toDp()).coerceIn(49.dp, 70.dp)
}

@Composable
fun Bar(back: () -> Unit, title: String, actions: @Composable RowScope.() -> Unit = {}) {
    val line = pi.line
    Row(
        Modifier.fillMaxWidth().heightIn(min = barHeight()).drawBehind {
            val height = 1.dp.toPx()
            drawRect(line, Offset(0f, size.height - height), Size(size.width, height))
        }.padding(start = 10.dp, end = 10.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBtn("arrow-left", "Back", onClick = back)
        Label(title, Modifier.weight(1f).semantics { heading() }, 17.0, 620,
            maxLines = 1, tracking = -.036, height = 20.0 / 17)
        actions()
    }
}

@Composable
fun Sheet(title: String, dismiss: () -> Unit, content: @Composable ColumnScope.(() -> Unit) -> Unit) = key(title) {
    val scope = rememberCoroutineScope()
    val reduced = scope.coroutineContext[MotionDurationScale]?.scaleFactor == 0f
    val travel = with(LocalDensity.current) { 145.dp.toPx() }
    val slide = remember { Animatable(1f) }
    val fade = remember { Animatable(0f) }
    var drag by remember { mutableFloatStateOf(0f) }
    var closing by remember { mutableStateOf(false) }
    val finish by rememberUpdatedState(dismiss)
    fun close() {
        if (closing) return
        closing = true
        scope.launch {
            slide.animateTo(1f, tween(185, easing = ease))
            finish()
        }
    }
    fun resetDrag() {
        scope.launch { animate(drag, 0f, animationSpec = tween(180, easing = ease)) { value, _ -> drag = value } }
    }
    LaunchedEffect(Unit) {
        launch { slide.animateTo(0f, tween(320, easing = ease)) }
        fade.animateTo(1f, tween(230, easing = ease))
    }
    Dialog(
        onDismissRequest = ::close,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, scrimAlpha = 0f),
    ) {
        val window = (LocalView.current.parent as DialogWindowProvider).window
        val lightBars = pi.paper.luminance() > .5f
        SideEffect {
            window.setWindowAnimations(0)
            WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightStatusBars = lightBars
                isAppearanceLightNavigationBars = lightBars
            }
        }
        PredictiveBackHandler(enabled = !closing) { events ->
            try {
                events.collect { drag = travel * it.progress }
                close()
            } catch (cancelled: CancellationException) {
                resetDrag()
                throw cancelled
            }
        }
        BoxWithConstraints(
            Modifier.fillMaxSize().imePadding().graphicsLayer { alpha = fade.value },
            contentAlignment = Alignment.BottomCenter,
        ) {
            Box(Modifier.matchParentSize().background(Color(0x55000000))
                .pointerInput(Unit) { detectTapGestures { close() } })
            Column(
                Modifier.fillMaxWidth().heightIn(max = maxHeight * .89f)
                    .graphicsLayer {
                        translationY = if (reduced) 0f else size.height * slide.value + drag * (1f - slide.value)
                    }
                    .clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)).background(pi.paper)
                    .semantics { paneTitle = title }
                    .verticalScroll(rememberScrollState())
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
                        .union(WindowInsets(bottom = 40.dp)))
                    .padding(horizontal = 22.dp),
            ) {
                Box(
                    Modifier.fillMaxWidth().pointerInput(travel) {
                        awaitEachGesture {
                            val down = awaitFirstDown(pass = PointerEventPass.Initial)
                            var dy = 0f
                            var active = false
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (change.isConsumed) break
                                dy += change.positionChange().y
                                if (dy >= 5.dp.toPx()) active = true
                                if (active) {
                                    change.consume()
                                    drag = dy.coerceAtLeast(0f)
                                }
                                if (!change.pressed) {
                                    if (active && dy > travel * .42f) close() else resetDrag()
                                    return@awaitEachGesture
                                }
                            }
                            resetDrag()
                        }
                    }.padding(top = 12.dp, bottom = 6.dp),
                    contentAlignment = Alignment.Center,
                ) { Spacer(Modifier.size(40.dp, 4.dp).background(pi.dot, CircleShape)) }
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    Label(title, Modifier.weight(1f).semantics { heading() }, 22.0, 620,
                        tracking = -.04, height = 26.0 / 22)
                    IconBtn("x", "Close", onClick = ::close)
                }
                CompositionLocalProvider(LocalInSheet provides true) { content(::close) }
            }
        }
    }
}
