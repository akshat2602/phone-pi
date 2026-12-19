package dev.remotepi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandRowsTest {
    @Test fun commandPrefixOnlyMatchesTheFirstToken() {
        assertEquals("", commandPrefix("/"))
        assertEquals("skill:ex", commandPrefix("/skill:ex"))
        assertNull(commandPrefix("/check "))
        assertNull(commandPrefix("/check\n"))
        assertNull(commandPrefix("Check /status"))
    }

    @Test fun commandSelectionRetainsExistingArgumentsOrText() {
        assertEquals("/check ", insertComposerCommand("check", "/ch"))
        assertEquals("/check previous text", insertComposerCommand("check", "previous text"))
        assertEquals("/check previous text", insertComposerCommand("check", "/other previous text"))
    }

    @Test fun textOnlyActionsExcludePcShellAndSlashCommands() {
        assertFalse(isRegularComposerText("  /check"))
        assertFalse(isRegularComposerText("\n!!date"))
        assertTrue(isRegularComposerText("Check /status"))
        assertTrue(isRegularComposerText("")) // An attachment can be picked before typing.
    }
}
