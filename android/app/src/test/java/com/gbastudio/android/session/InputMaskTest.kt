package com.gbastudio.android.session

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InputMaskTest {

    @Test
    fun `bits match the native contract`() {
        // These values are read by core/gba_core.cpp; changing one breaks input.
        assertEquals(1 shl 0, InputMask.A)
        assertEquals(1 shl 1, InputMask.B)
        assertEquals(1 shl 2, InputMask.SELECT)
        assertEquals(1 shl 3, InputMask.START)
        assertEquals(1 shl 4, InputMask.RIGHT)
        assertEquals(1 shl 5, InputMask.LEFT)
        assertEquals(1 shl 6, InputMask.UP)
        assertEquals(1 shl 7, InputMask.DOWN)
        assertEquals(1 shl 8, InputMask.R)
        assertEquals(1 shl 9, InputMask.L)
    }

    @Test
    fun `empty mask is empty`() {
        assertTrue(InputMask.isEmpty(0))
        assertFalse(InputMask.isEmpty(InputMask.A))
    }

    @Test
    fun `single directions survive normalization`() {
        assertEquals(InputMask.LEFT, InputMask.normalize(InputMask.LEFT))
        assertEquals(InputMask.DOWN, InputMask.normalize(InputMask.DOWN))
        assertEquals(InputMask.UP or InputMask.RIGHT, InputMask.normalize(InputMask.UP or InputMask.RIGHT))
    }

    @Test
    fun `opposite horizontal directions cancel`() {
        assertEquals(0, InputMask.normalize(InputMask.LEFT or InputMask.RIGHT))
    }

    @Test
    fun `opposite vertical directions cancel`() {
        assertEquals(0, InputMask.normalize(InputMask.UP or InputMask.DOWN))
    }

    @Test
    fun `cancelling one axis keeps the other`() {
        val mask = InputMask.LEFT or InputMask.RIGHT or InputMask.UP
        assertEquals(InputMask.UP, InputMask.normalize(mask))
    }

    @Test
    fun `face buttons are never cancelled`() {
        val mask = InputMask.A or InputMask.B or InputMask.START or InputMask.SELECT or InputMask.L or InputMask.R
        assertEquals(mask, InputMask.normalize(mask))
    }

    @Test
    fun `normalize is idempotent`() {
        val mask = InputMask.LEFT or InputMask.RIGHT or InputMask.UP or InputMask.A
        val once = InputMask.normalize(mask)
        assertEquals(once, InputMask.normalize(once))
    }
}
