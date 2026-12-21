package dev.piremote

import androidx.a2ui.compose.runtime.A2uiMessageParser
import androidx.a2ui.compose.runtime.A2uiMessageProcessor
import androidx.a2ui.compose.ui.A2uiCatalog
import androidx.a2ui.compose.ui.catalog.A2uiBasicCatalogV1
import androidx.a2ui.model.protocol.A2uiClientErrorMessage
import androidx.a2ui.model.protocol.A2uiClientEventMessage
import androidx.a2ui.model.protocol.A2uiCreateSurfaceMessage
import androidx.a2ui.model.protocol.A2uiServerToClientMessage
import androidx.a2ui.model.protocol.A2uiUpdateComponentsMessage
import androidx.a2ui.model.protocol.A2uiUpdateDataModelMessage
import androidx.compose.material3.Text
import androidx.compose.material3.a2ui.A2uiSurface
import androidx.compose.material3.a2ui.catalog.MaterialA2uiBasicCatalogV1Defaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray

private val cardCatalog = A2uiCatalog(
    catalogId = A2uiBasicCatalogV1.CatalogId,
    components = with(MaterialA2uiBasicCatalogV1Defaults) { listOf(column, text, button) },
)

@Composable
fun AgentCard(json: String, onAction: (String) -> Unit) {
    val currentAction by rememberUpdatedState(onAction)
    var failed by remember(json) { mutableStateOf(false) }
    if (failed) {
        Text("Card unavailable")
        return
    }
    key(json) {
        val processor = remember { A2uiMessageProcessor(listOf(cardCatalog)) }
        LaunchedEffect(processor) {
            launch(start = CoroutineStart.UNDISPATCHED) {
                processor.outboundEvents.collect { event ->
                    when (event) {
                        is A2uiClientEventMessage -> currentAction(event.type)
                        is A2uiClientErrorMessage -> failed = true
                    }
                }
            }
            try {
                withContext(Dispatchers.Default) {
                    parseCard(json).forEach(processor::processMessage)
                    processor.collectMessages()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failed = true
            }
        }
        val surfaces by processor.activeSurfaces.collectAsState()
        surfaces.singleOrNull()?.let { A2uiSurface(surfaceModel = it) }
    }
}

private fun parseCard(json: String): List<A2uiServerToClientMessage> {
    val array = JSONArray(json)
    val parser = A2uiMessageParser()
    val messages = List(array.length()) { parser.parse(array.getJSONObject(it).toString()) }
    val first = messages.first()
    require(first is A2uiCreateSurfaceMessage)
    require(messages.drop(1).all {
        it.surfaceId == first.surfaceId &&
            (it is A2uiUpdateComponentsMessage || it is A2uiUpdateDataModelMessage)
    })

    // AndroidX validates individual properties, but not cyclic or missing child references.
    val components = messages.filterIsInstance<A2uiUpdateComponentsMessage>().flatMap { it.components }
    val types = components.associate { it.id to it.type }
    require(types["root"] == "Column")
    for (component in components) {
        require(types[component.id] == component.type)
        val props = component.properties
        (props["weight"] as? Number)?.let { require(it.toFloat() > 0) }
        when (component.type) {
            "Column" -> {
                val children = props["children"] as List<*>
                require(component.id == "root")
                require(children.all { it is String && it != "root" && it in types })
            }
            "Button" -> require(types[props["child"] as String] == "Text")
        }
    }
    return messages
}
