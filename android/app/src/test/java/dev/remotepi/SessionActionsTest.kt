package dev.remotepi

import org.junit.Assert.assertEquals
import org.junit.Test

class SessionActionsTest {
    private val models = listOf("pc/a", "other/a", "pc/team/b", "legacy", "pc/a", "")

    @Test fun groupPickerModelsKeepsExactDispatchIdsAndProviderOrder() {
        val sections = groupPickerModels(models, "")
        assertEquals(listOf("pc", "other", null), sections.keys.toList())
        assertEquals(listOf("pc/a", "pc/team/b"), sections["pc"])
        assertEquals(listOf("other/a"), sections["other"])
        assertEquals(listOf("legacy"), sections[null])
    }

    @Test fun groupPickerModelsSearchesProviderAndFullModelId() {
        assertEquals(mapOf("pc" to listOf("pc/a", "pc/team/b")), groupPickerModels(models, "  PC/ "))
        assertEquals(mapOf("pc" to listOf("pc/team/b")), groupPickerModels(models, "TEAM/B"))
        assertEquals(emptyMap<String?, List<String>>(), groupPickerModels(models, "missing"))
    }
}
