package dev.piremote

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

class MainActivity : ComponentActivity() {
    private val ui by viewModels<RemoteUi>()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            LifecycleStartEffect(ui) {
                ui.repo.visible(true)
                onStopOrDispose { ui.repo.visible(false) }
            }
            val state by ui.repo.state.collectAsStateWithLifecycle()
            PiTheme(ui.mode) {
                val view = LocalView.current
                val light = pi.paper.red > .5f
                SideEffect {
                    WindowCompat.getInsetsController(window, view).apply {
                        isAppearanceLightStatusBars = light
                        isAppearanceLightNavigationBars = light
                    }
                }
                GestureGuideHost { Remote(ui, state) }
            }
        }
    }
}

fun JSONArray?.objects(): List<JSONObject> =
    if (this == null) emptyList() else List(length()) { getJSONObject(it) }

class RemoteUi(app: Application, private val saved: SavedStateHandle) : AndroidViewModel(app) {
    internal val repo = RemoteRepository(app)
    private val prefs = app.getSharedPreferences("appearance", 0)
    var mode by mutableStateOf(prefs.getString("mode", "system") ?: "system")
        private set
    var state by mutableStateOf(repo.state.value)
        private set
    var id by mutableStateOf(saved.get<String>("id").orEmpty())
        private set
    var page by mutableStateOf(if (id.isEmpty()) "workspace" else "chat")
        private set
    var backward by mutableStateOf(false)
        private set
    var sheet by mutableStateOf("")
        private set
    var notice by mutableStateOf("")
        private set
    var noticeId by mutableIntStateOf(0)
        private set
    var expanded by mutableStateOf(false)
        private set
    var focusDraft by mutableStateOf(false)
    private val widgets = mutableStateMapOf<String, Boolean>()
    var showTests: Boolean
        get() = widgets[id] == true
        set(value) { widgets[id] = value }
    var reviewPath by mutableStateOf<String?>(null)
        private set
    var lastChat by mutableStateOf("")
        private set
    var branch by mutableStateOf("")
    var lastOnline = 0L
        private set
    var changes by mutableStateOf<JSONObject?>(null)
        private set
    var usage by mutableStateOf<JSONObject?>(null)
        private set
    private var navigation = 0
    val draft get() = repo.draftFor(id).text
    val attachments get() = repo.draftFor(id).images
    val online get() = state.phase == "online"
    val host get() = state.host
    val project get() = state.snapshot?.optString("project").orEmpty()
    val sessions get() = state.snapshot?.optJSONArray("sessions").objects()
    val chat get() = state.snapshot?.optJSONObject("chat")?.takeIf { it.optString("id") == id }
        ?: sessions.find { it.optString("id") == id } ?: JSONObject()

    init {
        repo.onRecovered = ::recovered
        if (id.isNotEmpty()) repo.select(id)
    }

    private fun recovered(action: String, body: JSONObject, result: JSONObject) {
        val source = body.optString("id")
        val target = if (action == "fork" || action == "new") result.optString("id") else source
        if (target.isEmpty()) return
        val origin = if (action == "open") "" else source
        val navigate = navigation == 0 && (!saved.contains("id") || id == origin)
        when (action) {
            "stop", "cancelPending" -> if (action == "stop" || body.optBoolean("recall")) {
                result.optJSONObject("pending")?.let { prependDraft(target, it.optString("text"), chatImages(it)) }
            }
            "branch", "fork" -> {
                prependDraft(target, result.optString("draft"), chatImages(result))
                if (action == "fork" && navigate) select(target)
            }
            "new", "open" -> if (navigate) select(target)
            "release" -> if (navigate && id == target) select(null)
        }
        toast("Action confirmed by the host")
    }

    internal fun update(next: RemoteState) {
        // An ack may already have selected a new session after this frame was composed.
        if (next !== repo.state.value) return
        if (state.phase == "pairing" && next.host.isNotBlank()) toast("${next.host} paired")
        val reconnected = !online && state.error.isNotBlank() && state.snapshot != null && next.phase == "online"
        if (online && next.phase != "online") lastOnline = System.currentTimeMillis()
        state = next
        if (next.phase == "revoked") {
            lastChat = ""
            if (id.isNotEmpty()) select(null)
        }
        if (next.error.isNotBlank() && next.phase == "online") {
            toast(next.error)
            repo.clearError()
        } else if (reconnected && notice.isEmpty()) toast("Reconnected to $host")
        if (!online || state.discoveryError.isNotEmpty()) return
        if (sessions.none { it.optString("id") == lastChat && it.optString("status") != "released" }) lastChat = ""
        if (id.isEmpty()) return
        val row = sessions.find { it.optString("id") == id }
        if (row == null || row.optString("status") == "released") {
            if (next.error.isBlank()) row?.optString("error")?.takeIf { it.isNotBlank() }?.let(::toast)
            select(null)
        }
    }
    fun theme(mode: String) {
        this.mode = mode
        prefs.edit().putString("mode", mode).apply()
    }
    fun editFor(id: String, text: String, images: List<String>) = repo.editFor(id, text, images)
    fun edit(text: String, replacedFrom: Int = Int.MAX_VALUE) = repo.editFor(id, text, attachments, replacedFrom)
    fun attach(ids: List<String>) = editFor(id, draft, ids)
    fun prependDraft(id: String, text: String, images: List<String>) {
        val (previous, files) = repo.draftFor(id)
        editFor(id, listOf(text, previous).filter { it.isNotEmpty() }.joinToString("\n"), (images + files).distinct())
    }
    fun select(id: String?) {
        navigation++
        branch = ""
        changes = null
        usage = null
        if (id != null) lastChat = id
        this.id = id.orEmpty()
        saved["id"] = this.id
        backward = id == null
        page = if (id == null) "workspace" else "chat"
        sheet = ""
        expanded = false
        repo.select(id)
    }
    fun route(name: String, file: String? = null) {
        navigation++
        reviewPath = file
        if (name == "workspace") return select(null)
        if (id.isEmpty() && name != "gestures") {
            if (lastChat.isEmpty()) {
                if (name != "chat") toast("Open a session first")
                return select(null)
            }
            select(lastChat)
        }
        focusDraft = name == "chat" && page in setOf("tree", "library", "review") && draft.isNotEmpty()
        sheet = ""
        expanded = false
        backward = name == "chat" && page != "chat"
        page = name
    }
    fun panel(name: String) { sheet = name }
    fun expand(value: Boolean) { expanded = value }
    fun toast(text: String) {
        notice = text
        noticeId++
    }
    fun retry() = repo.retry()
    fun pair(raw: String) = repo.pair(raw)
    fun forget() {
        saved.keys().forEach { saved.remove<Any>(it) }
        select(null)
        lastChat = ""
        lastOnline = 0L
        widgets.clear()
        repo.forget()
        viewModelScope.launch(Dispatchers.IO) {
            File(getApplication<Application>().noBackupFilesDir, "media").deleteRecursively()
        }
    }
    fun command(action: String, body: JSONObject = JSONObject(), done: (JSONObject) -> Unit = {}) {
        if (!online) return toast("Reconnect to continue")
        if (!body.has("id") && id.isNotEmpty()) body.put("id", id)
        val origin = navigation
        val panel = sheet
        repo.command(action, body) {
            if (origin == navigation && (panel.isEmpty() || panel == sheet)) {
                if (action == "new") focusDraft = true
                if (action == "changes") changes = it
                if (action == "usage" || (action == "compact" && !it.optBoolean("cancelled"))) usage = it
                done(it)
            } else if (action in setOf("fork", "stop", "cancelPending", "branch")) {
                recovered(action, body, it)
            }
        }
    }
    fun fork(entryId: String) {
        command("fork", JSONObject().put("entryId", entryId)) { result ->
            val target = result.getString("id")
            prependDraft(target, result.optString("draft"), chatImages(result))
            select(target)
            focusDraft = true
            toast("New session · Draft not sent")
        }
    }
    suspend fun upload(bytes: ByteArray, mime: String) = repo.upload(bytes, mime)
    override fun onCleared() = repo.close()
}

internal fun Modifier.pageMotion(entry: Animatable<Float, *>, backward: Boolean = false,
                                backProgress: () -> Float = { 0f }) = graphicsLayer {
    val back = backProgress()
    translationX = (1 - entry.value) * (if (backward) -18 else 24).dp.toPx() + back * size.width * .25f
    alpha = .25f + entry.value * .75f
    scaleX = .985f + .015f * entry.value - .06f * back
    scaleY = scaleX
}

@Composable
private fun Remote(ui: RemoteUi, state: RemoteState) {
    LaunchedEffect(state) { ui.update(state) }
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val pairing = ui.state.phase in setOf("unpaired", "pairing")
    val page = if (pairing) "pair" else ui.page
    PredictiveBackHandler(enabled = !pairing && page != "workspace" && ui.sheet.isEmpty()) { events ->
        try {
            events.collect { progress.snapTo(it.progress) }
            when {
                ui.expanded -> ui.expand(false)
                page == "chat" || ui.id.isEmpty() -> ui.select(null)
                else -> ui.route("chat")
            }
            progress.snapTo(0f)
        } catch (cancelled: CancellationException) {
            scope.launch { progress.animateTo(0f, tween(185)) }
            throw cancelled
        }
    }
    val entry = remember(page, ui.id) { Animatable(0f) }
    var lastPage by remember { mutableStateOf(page) }
    val from = remember(entry) { lastPage }
    SideEffect { lastPage = page }
    val titleMotion: GraphicsLayerScope.() -> Unit = {
        if (from == "chat" || from == "tree") {
            alpha = .5f + entry.value * .5f
            // The chat bar has a 1 dp gap between its menu button and title.
            if (from != page) translationX = (if (page == "tree") 1 else -1).dp.toPx() * (1 - entry.value)
        }
    }
    LaunchedEffect(entry) { entry.animateTo(1f, tween(260, easing = ease)) }
    val insets = WindowInsets.safeDrawing.union(WindowInsets(top = 44.dp, bottom = 28.dp))
    Box(Modifier.fillMaxSize().background(pi.paper).windowInsetsPadding(insets)) {
        Box(Modifier.fillMaxSize().pageMotion(entry, ui.backward) { progress.value }) {
            when (page) {
                "pair" -> PairPage(ui)
                "workspace" -> key(ui.state.phase == "revoked") { Workspace(ui) }
                "review" -> Review(ui, firstPath = ui.reviewPath)
                "library" -> Library(ui)
                "tree" -> Tree(ui, titleMotion)
                "gestures" -> Gestures(ui)
                "context" -> ContextPage(ui)
                else -> Chat(ui, titleMotion)
            }
        }
        val dismiss = { ui.panel("") }
        when (val name = ui.sheet) {
            "" -> Unit
            "host" -> HostSheet(ui, dismiss)
            else -> ChatSheet(ui, name, dismiss)
        }
        val text = ui.notice
        if (text.isNotEmpty()) key(ui.noticeId) {
            val appear = remember { Animatable(0f) }
            LaunchedEffect(Unit) {
                launch { appear.animateTo(1f, tween(260, easing = ease)) }
                delay(2100)
                ui.toast("")
            }
            val placement = if (WindowInsets.ime.getBottom(LocalDensity.current) > 0)
                Modifier.align(Alignment.TopCenter).padding(top = 9.dp)
            else Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp)
            Label(text, placement.fillMaxWidth(.88f).wrapContentWidth().graphicsLayer {
                alpha = appear.value
                translationY = 9.dp.toPx() * (1 - alpha)
            }.shadow(2.dp, CircleShape).background(pi.ink)
                .padding(horizontal = 18.dp, vertical = 13.dp).semantics { liveRegion = LiveRegionMode.Polite },
                size = 14.0, color = pi.paper)
        }
    }
}
