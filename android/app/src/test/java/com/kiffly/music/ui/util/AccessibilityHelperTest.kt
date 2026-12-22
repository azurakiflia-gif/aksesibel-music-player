package com.kiffly.music.ui.util

import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class AccessibilityHelperTest {

    @Test
    fun talkBackDescription_returnsNullWhenDisabled() {
        assertNull(talkBackDescription(enabled = false, value = "Putar lagu"))
        assertEquals("Putar lagu", talkBackDescription(enabled = true, value = "Putar lagu"))
    }

    @Test
    fun talkBackRole_returnsNullWhenDisabled() {
        assertNull(talkBackRole(enabled = false, role = Role.Button))
        assertEquals(Role.Button, talkBackRole(enabled = true, role = Role.Button))
        assertEquals(Role.RadioButton, talkBackRole(enabled = true, role = Role.RadioButton))
    }

    @Test
    fun talkBackModifiers_areNoOpWhenDisabled() {
        val base: Modifier = Modifier
        assertSame(base, base.talkBackHeading(enabled = false))
        assertSame(base, base.talkBackClearSemantics(enabled = false))
        assertSame(base, base.talkBackClearAndSetSemantics(enabled = false) { contentDescription = "Tes" })
        assertSame(base, base.talkBackSemantics(enabled = false) { contentDescription = "Tes" })
    }

    @Test
    fun talkBackModifiers_attachSemanticsWhenEnabled() {
        val base: Modifier = Modifier
        assertNotSame(base, base.talkBackHeading(enabled = true))
        assertNotSame(base, base.talkBackClearSemantics(enabled = true))
        assertNotSame(base, base.talkBackClearAndSetSemantics(enabled = true) { contentDescription = "Tes" })
        assertNotSame(base, base.talkBackSemantics(enabled = true) { contentDescription = "Tes" })
    }
}
