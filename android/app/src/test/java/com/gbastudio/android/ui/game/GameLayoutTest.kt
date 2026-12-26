package com.gbastudio.android.ui.game

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GameLayoutTest {

    // ------------------------------------------------------------------ portrait geometry

    @Test
    fun `portrait stage zones never overlap across compact, standard, and tall phones`() {
        val sizes = listOf(
            360f to 640f,
            393f to 851f,
            412f to 915f,
        )
        val ratios = listOf(3f / 2f, 10f / 9f)

        for ((w, h) in sizes) {
            for (ratio in ratios) {
                val geo = computeStageGeometry(w, h, landscape = false, aspectRatio = ratio)
                val topBar = LayoutBounds(0f, 0f, w, geo.topBarHeightDp)

                assertEquals("Top bar height on ${w}x${h}", GameLayout.PORTRAIT_TOP_BAR_DP, geo.topBarHeightDp, 0.01f)
                assertFalse("sideRailMode must be false in portrait", geo.sideRailMode)
                assertFalse("topBar overlaps viewport on ${w}x${h} ratio=$ratio", topBar.overlaps(geo.viewport))
                assertFalse("viewport overlaps deck on ${w}x${h} ratio=$ratio", geo.viewport.overlaps(geo.deckBounds))
                assertFalse("topBar overlaps deck on ${w}x${h} ratio=$ratio", topBar.overlaps(geo.deckBounds))
                assertTrue("deck height >= 268dp on ${w}x${h} ratio=$ratio", geo.deckBounds.height >= GameLayout.PORTRAIT_MIN_DECK_DP - 0.01f)
                assertEquals("viewport preserves aspect ratio on ${w}x${h}", ratio, geo.viewport.width / geo.viewport.height, 0.01f)
            }
        }
    }

    @Test
    fun `portrait default controls sit strictly inside deck with symmetric L and R and zero viewport overlap`() {
        val sizes = listOf(
            360f to 640f,
            393f to 851f,
            412f to 915f,
        )
        val ratios = listOf(3f / 2f, 10f / 9f)
        val scales = listOf(1.0f, 1.2f)

        for ((w, h) in sizes) {
            for (ratio in ratios) {
                for (scale in scales) {
                    val layout = GameLayout(controlScale = scale)
                    val geo = computeStageGeometry(w, h, landscape = false, aspectRatio = ratio)
                    val bounds = resolveAllControlBounds(layout, w, h, landscape = false, aspectRatio = ratio)
                    val container = LayoutBounds(0f, 0f, w, h)

                    val l = bounds.getValue(ControlId.L)
                    val r = bounds.getValue(ControlId.R)
                    val dpad = bounds.getValue(ControlId.DPAD)
                    val action = bounds.getValue(ControlId.ACTION)
                    val select = bounds.getValue(ControlId.SELECT)
                    val start = bounds.getValue(ControlId.START)

                    // L and R must share exact Y coordinates (fixes prior 10dp asymmetry).
                    assertEquals("L/R top Y match on ${w}x${h} scale=$scale", l.top, r.top, 0.01f)
                    assertEquals("L/R bottom Y match on ${w}x${h} scale=$scale", l.bottom, r.bottom, 0.01f)
                    assertEquals("DPAD/ACTION top Y match on ${w}x${h} scale=$scale", dpad.top, action.top, 0.01f)
                    assertEquals("SELECT/START top Y match on ${w}x${h} scale=$scale", select.top, start.top, 0.01f)

                    // Every control stays inside container & deck, clear of viewport and top bar.
                    for ((id, box) in bounds) {
                        assertTrue("$id inside container on ${w}x${h} scale=$scale", container.contains(box))
                        assertTrue("$id inside deck on ${w}x${h} ratio=$ratio scale=$scale", geo.deckBounds.contains(box))
                        assertFalse("$id overlaps viewport on ${w}x${h} ratio=$ratio scale=$scale", box.overlaps(geo.viewport))
                        assertFalse("$id overlaps hudDock on ${w}x${h} ratio=$ratio scale=$scale", box.overlaps(geo.hudDock))
                    }

                    // No pairwise control overlap.
                    assertNoPairwiseOverlaps(bounds, "portrait ${w}x${h} ratio=$ratio scale=$scale")
                }
            }
        }
    }

    @Test
    fun `portrait screen bias shifts viewport vertically without leaving upper housing band`() {
        val topGeo = computeStageGeometry(393f, 851f, landscape = false, aspectRatio = 1.5f, screenScale = 0.85f, portraitScreenBias = 0f)
        val midGeo = computeStageGeometry(393f, 851f, landscape = false, aspectRatio = 1.5f, screenScale = 0.85f, portraitScreenBias = 0.5f)
        val botGeo = computeStageGeometry(393f, 851f, landscape = false, aspectRatio = 1.5f, screenScale = 0.85f, portraitScreenBias = 1f)

        assertTrue(topGeo.viewport.top < midGeo.viewport.top)
        assertTrue(midGeo.viewport.top < botGeo.viewport.top)
        for (geo in listOf(topGeo, midGeo, botGeo)) {
            assertTrue(geo.viewport.top >= geo.topBarHeightDp)
            assertTrue(geo.viewport.bottom <= geo.deckBounds.top)
            assertFalse(geo.viewport.overlaps(geo.deckBounds))
            assertFalse(geo.viewport.overlaps(geo.hudDock))
        }
    }

    // ------------------------------------------------------------------ landscape geometry

    @Test
    fun `landscape sideRailMode activates on wide phones and keeps default controls clear of viewport`() {
        val narrow = computeStageGeometry(640f, 360f, landscape = true, aspectRatio = 1.5f)
        val standard = computeStageGeometry(851f, 393f, landscape = true, aspectRatio = 1.5f)
        val wide = computeStageGeometry(915f, 412f, landscape = true, aspectRatio = 1.5f)

        assertFalse("16:9 640x360 GBA should not use sideRailMode", narrow.sideRailMode)
        assertTrue("19.5:9 851x393 GBA should use sideRailMode", standard.sideRailMode)
        assertTrue("20:9 915x412 GBA should use sideRailMode", wide.sideRailMode)

        // Verify all default controls & hudDock stay completely clear of viewport on 19.5:9 and 20:9.
        for ((w, h) in listOf(851f to 393f, 915f to 412f)) {
            val layout = defaultGameLayout(landscape = true)
            val geo = computeStageGeometry(w, h, landscape = true, aspectRatio = 1.5f)
            val bounds = resolveAllControlBounds(layout, w, h, landscape = true, aspectRatio = 1.5f)

            assertFalse("hudDock overlaps viewport on ${w}x${h}", geo.hudDock.overlaps(geo.viewport))
            for ((id, box) in bounds) {
                assertFalse("$id overlaps viewport in sideRailMode on ${w}x${h}", box.overlaps(geo.viewport))
            }
        }
    }

    @Test
    fun `landscape hudDock never overlaps DPAD, ACTION, L, R, START, or SELECT even at 1_2x and 1_25x scale`() {
        val sizes = listOf(
            640f to 360f,
            851f to 393f,
            915f to 412f,
        )
        val scales = listOf(1.0f, 1.2f, 1.25f)

        for ((w, h) in sizes) {
            for (scale in scales) {
                val layout = GameLayout(controlScale = scale)
                val geo = computeStageGeometry(w, h, landscape = true, aspectRatio = 1.5f)
                val bounds = resolveAllControlBounds(layout, w, h, landscape = true, aspectRatio = 1.5f)
                val container = LayoutBounds(0f, 0f, w, h)

                assertTrue("hudDock inside container on ${w}x${h}", container.contains(geo.hudDock))
                for ((id, box) in bounds) {
                    assertTrue("$id inside container on ${w}x${h} scale=$scale", container.contains(box))
                    assertFalse(
                        "hudDock overlaps $id on ${w}x${h} scale=$scale (hud=${geo.hudDock}, $id=$box)",
                        geo.hudDock.overlaps(box),
                    )
                }
                assertNoPairwiseOverlaps(bounds, "landscape ${w}x${h} scale=$scale")
            }
        }
    }

    @Test
    fun `landscape sideRailMode stays stable while adjusting screenScale`() {
        val full = computeStageGeometry(640f, 360f, landscape = true, aspectRatio = 1.5f, screenScale = 1.0f)
        val shrunk = computeStageGeometry(640f, 360f, landscape = true, aspectRatio = 1.5f, screenScale = 0.70f)
        assertEquals(full.sideRailMode, shrunk.sideRailMode)
        assertTrue(shrunk.viewport.width < full.viewport.width)
        assertEquals(1.5f, shrunk.viewport.width / shrunk.viewport.height, 0.01f)
    }

    // ------------------------------------------------------------------ opacity override

    @Test
    fun `effectiveOpacity inherits default when null and respects per-orientation override`() {
        val inherited = GameLayout(opacityOverride = null)
        assertEquals(0.65f, inherited.effectiveOpacity(0.65f), 0.0001f)
        assertEquals(GameLayout.MIN_OPACITY, inherited.effectiveOpacity(0.05f), 0.0001f)
        assertEquals(GameLayout.MAX_OPACITY, inherited.effectiveOpacity(1.5f), 0.0001f)

        val overridden = GameLayout(opacityOverride = 0.40f)
        assertEquals(0.40f, overridden.effectiveOpacity(0.90f), 0.0001f)

        val reset = overridden.resetOpacityOverride()
        assertNull(reset.opacityOverride)
        assertEquals(0.90f, reset.effectiveOpacity(0.90f), 0.0001f)
    }

    // ------------------------------------------------------------------ snap, mirror, clamp

    @Test
    fun `snapPosition snaps to nearest grid step and stays clamped within unit square`() {
        val snapped = snapPosition(ControlPos(0.132f, 0.489f), gridStep = 0.025f)
        assertEquals(0.125f, snapped.x, 0.0001f)
        assertEquals(0.500f, snapped.y, 0.0001f)

        val clamped = snapPosition(ControlPos(-0.4f, 1.8f), gridStep = 0.025f)
        assertEquals(0f, clamped.x, 0.0001f)
        assertEquals(1f, clamped.y, 0.0001f)

        // Non-positive or NaN step safely returns clamped input.
        val fallback = snapPosition(ControlPos(0.333f, 0.777f), gridStep = 0f)
        assertEquals(0.333f, fallback.x, 0.0001f)
        assertEquals(0.777f, fallback.y, 0.0001f)
    }

    @Test
    fun `mirrorControlPair mirrors L-R, DPAD-ACTION, and SELECT-START horizontally with matching Y`() {
        val pairs = listOf(
            ControlId.L to ControlId.R,
            ControlId.DPAD to ControlId.ACTION,
            ControlId.SELECT to ControlId.START,
        )
        for ((leftId, rightId) in pairs) {
            val base = GameLayout(positions = mapOf(leftId to ControlPos(0.12f, 0.64f)))
            val mirrored = mirrorControlPair(base, leftId)
            val partnerPos = mirrored.positions[rightId]
            assertNotNull(partnerPos)
            assertEquals(0.88f, partnerPos!!.x, 0.0001f)
            assertEquals(0.64f, partnerPos.y, 0.0001f)

            // Concrete resolved bounds must be exact horizontal mirror images.
            val leftBox = resolveControlBounds(leftId, mirrored, 393f, 851f, landscape = false)
            val rightBox = resolveControlBounds(rightId, mirrored, 393f, 851f, landscape = false)
            assertEquals(leftBox.top, rightBox.top, 0.01f)
            assertEquals(leftBox.left, 393f - rightBox.right, 0.01f)
        }

        // Mirroring an unset control is a safe no-op.
        val empty = GameLayout()
        assertEquals(empty, mirrorControlPair(empty, ControlId.L))
    }

    @Test
    fun `clampControlPosition clamps bounds, handles NaN, and honors edgeInsetDp`() {
        val clamped = clampControlPosition(ControlPos(-0.2f, 1.5f))
        assertEquals(0f, clamped.x, 0.0001f)
        assertEquals(1f, clamped.y, 0.0001f)

        val nonFinite = clampControlPosition(ControlPos(Float.NaN, Float.POSITIVE_INFINITY))
        assertEquals(0f, nonFinite.x, 0.0001f)
        assertEquals(0f, nonFinite.y, 0.0001f)

        val inset = clampControlPosition(
            pos = ControlPos(0f, 1f),
            containerWidthDp = 400f,
            containerHeightDp = 800f,
            controlWidthDp = 100f,
            controlHeightDp = 100f,
            edgeInsetDp = 15f,
        )
        assertEquals(15f / 300f, inset.x, 0.0001f)
        assertEquals(1f - 15f / 700f, inset.y, 0.0001f)
    }

    // ------------------------------------------------------------------ SharedPreferences persistence

    @Test
    fun `writeGameLayout, readGameLayout, and clearGameLayout persist orientations independently`() {
        val prefs = InMemorySharedPreferences()
        val portrait = GameLayout(
            screenScale = 0.82f,
            portraitScreenBias = 0.25f,
            controlScale = 1.15f,
            opacityOverride = 0.55f,
            positions = mapOf(
                ControlId.DPAD to ControlPos(0.05f, 0.80f),
                ControlId.ACTION to ControlPos(0.95f, 0.80f),
            ),
        )
        val landscape = GameLayout(
            screenScale = 0.90f,
            controlScale = 0.95f,
            opacityOverride = null,
            positions = mapOf(ControlId.L to ControlPos(0.04f, 0.05f)),
        )

        writeGameLayout(prefs, landscape = false, layout = portrait)
        writeGameLayout(prefs, landscape = true, layout = landscape)

        val readPortrait = readGameLayout(prefs, landscape = false)
        val readLandscape = readGameLayout(prefs, landscape = true)

        assertEquals(0.82f, readPortrait.screenScale, 0.0001f)
        assertEquals(0.25f, readPortrait.portraitScreenBias, 0.0001f)
        assertEquals(1.15f, readPortrait.controlScale, 0.0001f)
        assertEquals(0.55f, readPortrait.opacityOverride!!, 0.0001f)
        assertEquals(ControlPos(0.05f, 0.80f), readPortrait.positions[ControlId.DPAD])
        assertEquals(ControlPos(0.95f, 0.80f), readPortrait.positions[ControlId.ACTION])

        assertEquals(0.90f, readLandscape.screenScale, 0.0001f)
        assertEquals(0.95f, readLandscape.controlScale, 0.0001f)
        assertNull(readLandscape.opacityOverride)
        assertEquals(ControlPos(0.04f, 0.05f), readLandscape.positions[ControlId.L])

        // Clearing portrait leaves landscape untouched and removes opacity keys.
        clearGameLayout(prefs, landscape = false)
        val clearedPortrait = readGameLayout(prefs, landscape = false)
        assertNull(clearedPortrait.opacityOverride)
        assertTrue(clearedPortrait.positions.isEmpty())
        assertFalse(prefs.contains("portrait.control_opacity"))
        assertEquals(0.90f, readGameLayout(prefs, landscape = true).screenScale, 0.0001f)
    }

    @Test
    fun `readGameLayout migrates legacy v1_1 keys and unblocks Settings opacity on legacy default`() {
        val prefs = InMemorySharedPreferences()
        // Legacy v1.1.0 wrote DIRECTIONS/FACE and unconditionally wrote 0.88f default opacity.
        prefs.edit()
            .putFloat("portrait.DIRECTIONS.x", 0.08f)
            .putFloat("portrait.DIRECTIONS.y", 0.84f)
            .putFloat("portrait.FACE.x", 0.92f)
            .putFloat("portrait.FACE.y", 0.84f)
            .putFloat("portrait.control_opacity", GameLayout.LEGACY_DEFAULT_OPACITY)
            // Landscape had a genuine custom opacity (0.45f) in v1.1.0.
            .putFloat("landscape.control_opacity", 0.45f)
            .apply()

        val migratedPortrait = readGameLayout(prefs, landscape = false)
        assertEquals(ControlPos(0.08f, 0.84f), migratedPortrait.positions[ControlId.DPAD])
        assertEquals(ControlPos(0.92f, 0.84f), migratedPortrait.positions[ControlId.ACTION])
        assertNull("Legacy default 0.88f should inherit Settings opacity", migratedPortrait.opacityOverride)

        val migratedLandscape = readGameLayout(prefs, landscape = true)
        assertEquals(0.45f, migratedLandscape.opacityOverride!!, 0.0001f)

        // Explicit v2 override of 0.88f IS preserved because opacity_explicit is set.
        writeGameLayout(prefs, landscape = false, layout = migratedPortrait.copy(opacityOverride = 0.88f))
        assertEquals(0.88f, readGameLayout(prefs, landscape = false).opacityOverride!!, 0.0001f)
        assertFalse("Legacy DIRECTIONS key cleaned up on v2 write", prefs.contains("portrait.DIRECTIONS.x"))

        // Resetting opacity removes the persisted key so Settings controls opacity again.
        writeGameLayout(prefs, landscape = false, layout = migratedPortrait.resetOpacityOverride())
        assertNull(readGameLayout(prefs, landscape = false).opacityOverride)
        assertFalse(prefs.contains("portrait.control_opacity"))
    }

    // ------------------------------------------------------------------ helpers

    private fun assertNoPairwiseOverlaps(bounds: Map<ControlId, LayoutBounds>, context: String) {
        val entries = bounds.entries.toList()
        for (i in entries.indices) {
            for (j in i + 1 until entries.size) {
                val (idA, boxA) = entries[i]
                val (idB, boxB) = entries[j]
                assertFalse(
                    "$context: $idA overlaps $idB ($boxA vs $boxB)",
                    boxA.overlaps(boxB),
                )
            }
        }
    }

    private class InMemorySharedPreferences : SharedPreferences {
        private val data = linkedMapOf<String, Any?>()

        override fun getAll(): MutableMap<String, *> = data.toMutableMap()
        override fun getString(key: String, defValue: String?): String? = data[key] as? String ?: defValue
        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String, defValues: MutableSet<String>?): MutableSet<String>? =
            (data[key] as? Set<String>)?.toMutableSet() ?: defValues
        override fun getInt(key: String, defValue: Int): Int = data[key] as? Int ?: defValue
        override fun getLong(key: String, defValue: Long): Long = data[key] as? Long ?: defValue
        override fun getFloat(key: String, defValue: Float): Float = data[key] as? Float ?: defValue
        override fun getBoolean(key: String, defValue: Boolean): Boolean = data[key] as? Boolean ?: defValue
        override fun contains(key: String): Boolean = data.containsKey(key)
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val pending = linkedMapOf<String, Any?>()
            private val removals = linkedSetOf<String>()
            private var clearAll = false

            override fun putString(key: String, value: String?) = apply { pending[key] = value; removals.remove(key) }
            override fun putStringSet(key: String, values: MutableSet<String>?) = apply { pending[key] = values?.toSet(); removals.remove(key) }
            override fun putInt(key: String, value: Int) = apply { pending[key] = value; removals.remove(key) }
            override fun putLong(key: String, value: Long) = apply { pending[key] = value; removals.remove(key) }
            override fun putFloat(key: String, value: Float) = apply { pending[key] = value; removals.remove(key) }
            override fun putBoolean(key: String, value: Boolean) = apply { pending[key] = value; removals.remove(key) }
            override fun remove(key: String) = apply { removals.add(key); pending.remove(key) }
            override fun clear() = apply { clearAll = true; pending.clear(); removals.clear() }
            override fun commit(): Boolean {
                apply()
                return true
            }
            override fun apply() {
                if (clearAll) data.clear()
                removals.forEach { data.remove(it) }
                data.putAll(pending)
            }
        }
    }
}
