package dev.piremote

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val palette = if (isSystemInDarkTheme()) darkColorScheme(
                primary = Color(0xFF89E5BF), onPrimary = Color(0xFF171E2A),
                surface = Color(0xFF171E2A), onSurface = Color(0xFFEEF4FF), surfaceVariant = Color(0xFF354155)
            ) else lightColorScheme(
                primary = Color(0xFF14674B), onPrimary = Color(0xFFFAF4E8),
                surface = Color(0xFFFAF4E8), onSurface = Color(0xFF18202B), surfaceVariant = Color(0xFFEEE6D7)
            )
            MaterialTheme(colorScheme = palette) {
                Surface(Modifier.fillMaxSize()) {
                    Remote(File(noBackupFilesDir, "host"))
                }
            }
        }
    }
}

@Composable
private fun Remote(file: File) {
    var host by remember { mutableStateOf(Companion.load(file)) }
    var snapshot by remember { mutableStateOf<JSONObject?>(null) }
    var sessions by remember { mutableStateOf(emptyList<JSONObject>()) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    fun selectedSession() = sessions.find { it.getString("id") == selected && it.getString("status") != "released" }
    var offline by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }
    var forget by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(host, owner) {
        val pc = host ?: return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var revision = ""
            while (true) {
                try {
                    val selectionAtPoll = selected
                    val state = pc.request("/state?since=$revision")
                    revision = state.getString("revision")
                    val rows = state.getJSONArray("sessions")
                    sessions = List(rows.length()) { rows.getJSONObject(it) }
                    // A poll started before /open or /new can still show the old workspace.
                    if (selectionAtPoll != null && selectionAtPoll == selected && selectedSession() == null) selected = null
                    snapshot = state
                    offline = null
                    delay(60)
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) {
                    offline = if (e.message?.startsWith("Pairing") == true) e.message else "Reconnecting… Check Tailscale and the PC."
                    delay(2500)
                }
            }
        }
    }
    fun submit(block: suspend () -> Unit) {
        if (working) return
        working = true
        error = null
        scope.launch {
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = e.message ?: "Connection failed. Check the PC." }
            finally { working = false }
        }
    }
    val state = snapshot
    val list = sessions
    val session = selectedSession()
    BackHandler(session != null) { selected = null }
    Column(Modifier.safeDrawingPadding().imePadding().padding(horizontal = 20.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("π", color = MaterialTheme.colorScheme.primary, fontSize = 32.sp, fontWeight = FontWeight.Bold)
            Text("  Pi Remote", fontWeight = FontWeight.Bold, fontSize = 19.sp, modifier = Modifier.weight(1f))
            if (host != null) TextButton(onClick = { forget = true }, enabled = !working) {
                Text(if (state?.optBoolean("demo") == true) "Test model · PC" else "Paired PC")
            }
        }
        (error ?: offline)?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(vertical = 8.dp)) }
        val pc = host
        when {
            pc == null -> Pairing(working) { qr -> submit { host = Companion.pair(file, qr.trim()) } }
            state == null -> Text("Connecting to your workspace…")
            session == null -> {
                Spacer(Modifier.height(24.dp))
                Text("Workspace", fontSize = 32.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-1).sp)
                val name = if (pc.address.startsWith("http:")) "USB" else pc.address.substringAfter("://").substringBefore(".")
                Text(state.getString("project") + " · " + name,
                    color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(24.dp))
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (list.isEmpty()) item { Text("Tap New session to start Pi on your PC.") }
                    items(list.size, key = { list[it].getString("id") }) { i ->
                        val row = list[i]
                        val id = row.getString("id")
                        Surface(onClick = {
                            if (row.getString("status") == "released") submit {
                                pc.request("/open", JSONObject().put("id", id))
                                selected = id
                            } else selected = id
                        }, enabled = !working && offline == null, color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(20.dp)) {
                            Column(Modifier.fillMaxWidth().padding(18.dp)) {
                                Text(row.getString("title"), fontWeight = FontWeight.SemiBold, maxLines = 2)
                                Text(row.optString("error").ifEmpty { row.getString("status").replaceFirstChar { it.uppercase() } },
                                    fontSize = 14.sp, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
                Button(onClick = { submit { selected = pc.request("/new", JSONObject()).getString("id") } },
                    enabled = !working && offline == null, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Text("New session")
                }
            }
            else -> key(selected) {
                Chat(session, !working && offline == null, state.getBoolean("demo"), { selected = null }) { path, body, done ->
                    submit {
                        val result = pc.request(path, body.put("id", session.getString("id")))
                        done()
                        if (path == "/release") selected = null
                        if (path == "/launch") selected = result.getString("id")
                    }
                }
            }
        }
        if (forget && pc != null) AlertDialog(
            onDismissRequest = { forget = false }, title = { Text("Paired PC") },
            text = { Text("${pc.address}\n\nTo pair again, also run --unpair on the PC. Forgetting this PC won’t stop running sessions.") },
            confirmButton = { TextButton(onClick = { forget = false }) { Text("Done") } },
            dismissButton = { TextButton(onClick = {
                file.delete(); host = null; snapshot = null; sessions = emptyList(); selected = null
                forget = false; offline = null; error = null
            }) { Text("Forget PC") } }
        )
    }
}

@Composable
private fun Pairing(working: Boolean, pair: (String) -> Unit) {
    val scan = rememberLauncherForActivityResult(ScanContract()) { it.contents?.let(pair) }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
        Text("Connect your PC", fontSize = 30.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(12.dp))
        Text("Sign in to the same Tailscale network on your phone and PC. Start the companion and scan its one-time QR code.")
        Spacer(Modifier.height(22.dp))
        Button(onClick = {
            scan.launch(ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE).setBeepEnabled(false)
                .setPrompt("Scan the QR on your own PC"))
        }, enabled = !working, modifier = Modifier.fillMaxWidth()) { Text("Scan pairing QR") }
        if (BuildConfig.DEBUG) {
            var code by remember { mutableStateOf("") }
            OutlinedTextField(code, { code = it }, label = { Text("Debug pairing code") }, singleLine = true,
                modifier = Modifier.fillMaxWidth())
            TextButton(onClick = { pair(code) }, enabled = code.isNotBlank() && !working) { Text("Pair with code") }
        }
    }
}

@Composable
private fun ColumnScope.Chat(s: JSONObject, enabled: Boolean, demo: Boolean, back: () -> Unit,
                             send: (String, JSONObject, () -> Unit) -> Unit) {
    var draft by rememberSaveable { mutableStateOf("") }
    val messages = s.getJSONArray("messages")
    val proposal = s.optJSONObject("proposal")
    val proposalId = proposal?.getString("id")
    var confirm by remember(proposalId) { mutableStateOf(false) }
    val status = s.getString("status")
    val idle = status == "idle" && enabled
    val partial = s.optString("partial")
    val scroll = rememberLazyListState()
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = back) { Text("‹ Workspace") }
        Spacer(Modifier.weight(1f))
        if (status == "running") TextButton(onClick = { send("/stop", JSONObject()) {} }, enabled = enabled) { Text("Stop") }
        else TextButton(onClick = { send("/release", JSONObject()) {} }, enabled = idle) { Text("Release") }
    }
    Text(s.getString("title"), fontSize = 21.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
    Text(s.optString("error").ifEmpty { status.replaceFirstChar { it.uppercase() } },
        fontSize = 14.sp, color = MaterialTheme.colorScheme.primary)
    LazyColumn(state = scroll, modifier = Modifier.fillMaxWidth().weight(1f),
        contentPadding = PaddingValues(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        items(messages.length()) { i ->
            val msg = messages.getJSONObject(i)
            val mine = msg.getString("role") == "user"
            Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
                if (mine) Text(msg.getString("text"), Modifier.fillMaxWidth(.9f)
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(18.dp)).padding(14.dp))
                else Text(msg.getString("text"))
            }
        }
        if (partial.isNotEmpty()) item { Text(partial) }
        if (proposal != null) item {
            val card = proposal.getJSONArray("card").toString()
            Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text("Suggested by Pi", fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
                    AgentCard(card) { action ->
                        if (action == "preview" && idle) {
                            if (proposal.getString("kind") == "session") confirm = true
                            else draft = listOf(draft, proposal.getString("prompt")).filter { it.isNotBlank() }.joinToString("\n")
                        }
                    }
                }
            }
        }
    }
    LaunchedEffect(messages.length(), partial, proposalId) {
        scroll.scrollToItem(messages.length() + if (partial.isNotEmpty()) 1 else 0)
    }
    if (demo && messages.length() == 0 && idle) {
        Text("Try the local model", fontWeight = FontWeight.SemiBold)
        TextButton(onClick = { draft = "Add a review button" }) { Text("Add a review button") }
        TextButton(onClick = { draft = "Start another session" }) { Text("Start another session") }
    }
    OutlinedTextField(draft, { draft = it.take(4000) }, modifier = Modifier.fillMaxWidth(), maxLines = 5,
        shape = RoundedCornerShape(22.dp), placeholder = { Text("Message Pi") },
        trailingIcon = {
            TextButton(enabled = idle && draft.isNotBlank(), onClick = {
                val text = draft
                send("/prompt", JSONObject().put("text", text)) { if (draft == text) draft = "" }
            }) { Text("Send") }
        })
    if (confirm && proposal != null) AlertDialog(onDismissRequest = { confirm = false },
        title = { Text("Start a separate session?") },
        text = { Text("Pi Remote will send this prompt to a new session on this PC:\n\n${proposal.getString("prompt")}",
            Modifier.verticalScroll(rememberScrollState())) },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
        confirmButton = { Button(enabled = idle, onClick = {
            send("/launch", JSONObject().put("request", proposalId)) { confirm = false }
        }) { Text("Start session") } })
}
