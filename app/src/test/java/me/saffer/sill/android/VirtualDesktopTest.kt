package me.saffer.sill.android

import me.saffer.sill.android.client.SettingsLedger
import me.saffer.sill.android.protocol.DesktopDisplays
import me.saffer.sill.android.protocol.HostSettingsState
import me.saffer.sill.android.protocol.Kind
import me.saffer.sill.android.protocol.MessageReader
import me.saffer.sill.android.protocol.Payloads
import me.saffer.sill.android.protocol.SettingsChange
import me.saffer.sill.android.protocol.VirtualDesktopState
import me.saffer.sill.android.protocol.VirtualDesktopWords
import me.saffer.sill.android.protocol.WindowList
import me.saffer.sill.android.protocol.Wire
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

/** The Mac's optional fields and the iPhone's Desktop button rules. */
class VirtualDesktopTest {
    private fun state(settings: String = "", extra: String = "") = HostSettingsState.parse(
        """{"settings":{"maxFPS":60,"bitrate":4000000,"captureScale":2,"prioritizeSpeed":false,"virtualDisplay":false$settings}$extra}""".toByteArray())!!

    @Test fun windowListStopsAreOptional() {
        val old = WindowList.parse("""{"windows":[],"active":{"desktop":{}}}""".toByteArray())!!
        assertNull(old.desktopDisplays); assertNull(old.desktopDisplay)
        assertNull(old.desktopDisplayNames); assertNull(old.desktopVirtual)
        val list = WindowList.parse("""{"windows":[],"active":{"desktop":{}},"desktopDisplays":3,"desktopDisplay":3,
            "desktopDisplayNames":["Built-in","DELL","Virtual Desktop"],"desktopVirtual":3}""".toByteArray())!!
        assertEquals(3, list.desktopDisplays); assertEquals(3, list.desktopDisplay); assertEquals(3, list.desktopVirtual)
        assertEquals(listOf("Built-in", "DELL", "Virtual Desktop"), list.desktopDisplayNames)
        val missing = WindowList.parse("""{"desktopDisplays":null,"desktopDisplay":null,"desktopDisplayNames":null,"desktopVirtual":null}""".toByteArray())!!
        assertNull(missing.desktopDisplays); assertNull(missing.desktopDisplayNames)
    }

    @Test fun settingsAndStateFromTheMac() {
        val old = state()
        assertNull(old.settings.virtualDesktop); assertNull(old.settings.virtualDesktopApps); assertNull(old.virtualDesktopState)
        val nulls = state(""", "virtualDesktop":null,"virtualDesktopApps":null""", """, "virtualDesktopState":null""")
        assertNull(nulls.settings.virtualDesktop); assertNull(nulls.settings.virtualDesktopApps); assertNull(nulls.virtualDesktopState)
        val s = state(""", "virtualDesktop":false,"virtualDesktopApps":true""",
            """, "sessionPaired":true,"virtualDesktopState":{"available":false,"note":"Needs Screen Recording.","shown":false,"size":"1218x800@2","hz":60}""")
        assertEquals(false, s.settings.virtualDesktop); assertEquals(true, s.settings.virtualDesktopApps)
        assertEquals(VirtualDesktopState(false, "Needs Screen Recording.", false, "1218x800@2", 60), s.virtualDesktopState)
        assertFalse(s.opensAppsOnVirtualDesktop)
        val shown = s.copy(virtualDesktopState = s.virtualDesktopState!!.copy(shown = true))
        assertTrue(shown.opensAppsOnVirtualDesktop)
        assertFalse(shown.copy(settings = shown.settings.copy(virtualDesktopApps = false)).opensAppsOnVirtualDesktop)
    }

    @Test fun sizeIsPointsAndScale() {
        assertEquals(VirtualDesktopState.Size(1218, 800, 2), VirtualDesktopState.parse("1218x800@2"))
        for (bad in listOf("", "1218x800", "1218x800@", "1218x800@0", "0x800@2", "1218x-1@2", "1218X800@2",
            "1218x800@2@3", "1218xx800@2", "1218x800@2.0", "999999999999999999999x800@2")) {
            assertNull(bad, VirtualDesktopState.parse(bad))
        }
    }

    @Test fun changesOmitNullButKeepFalse() {
        val empty = JSONObject(Payloads.changeSettings(1, SettingsChange()))
        assertFalse(empty.has("virtualDesktop")); assertFalse(empty.has("virtualDesktopApps"))
        assertTrue(SettingsChange().isEmpty)
        val change = SettingsChange(virtualDesktop = false, virtualDesktopApps = false)
        assertFalse(change.isEmpty)
        assertFalse(SettingsChange(virtualDesktopApps = true).isEmpty)
        val json = JSONObject(Payloads.changeSettings(2, change))
        assertFalse(json.getBoolean("virtualDesktop")); assertFalse(json.getBoolean("virtualDesktopApps"))
        val applied = change.applied(state(""", "virtualDesktop":true,"virtualDesktopApps":true""").settings)
        assertEquals(false, applied.virtualDesktop); assertEquals(false, applied.virtualDesktopApps)
    }

    @Test fun ledgerNeedsReportedFieldsAndAPairedSession() {
        val l = SettingsLedger()
        val change = SettingsChange(virtualDesktop = true, virtualDesktopApps = true)
        assertNull(l.pick(change, 0))
        l.receive(state(extra = """, "sessionPaired":true"""))
        assertNull(l.pick(change, 0))
        val supported = state(""", "virtualDesktop":false,"virtualDesktopApps":false""")
        l.receive(supported)
        assertNull(l.pick(change, 0))
        l.receive(supported.copy(sessionPaired = false))
        assertNull(l.pick(change, 0))
        l.receive(supported.copy(sessionPaired = true))
        val (token, sent) = l.pick(change, 0)!!
        assertEquals(change, sent)
        assertEquals(true, l.shown!!.virtualDesktop); assertEquals(true, l.shown!!.virtualDesktopApps)
        assertTrue(l.isPending(SettingsLedger.Field.VIRTUAL_DESKTOP)); assertTrue(l.isPending(SettingsLedger.Field.VIRTUAL_DESKTOP_APPS))
        l.receive(supported.copy(sessionPaired = true, answering = token + 1))
        assertTrue(l.anyPending)
        val refused = l.receive(supported.copy(sessionPaired = true, answering = token))
        assertEquals(setOf(SettingsLedger.Field.VIRTUAL_DESKTOP, SettingsLedger.Field.VIRTUAL_DESKTOP_APPS), refused.toSet())
        assertFalse(l.anyPending); assertEquals(false, l.shown!!.virtualDesktop)
        l.pick(change, 1_000)
        assertTrue(l.expire(6_000, 4_000)); assertEquals(false, l.shown!!.virtualDesktopApps)
        val (accepted, _) = l.pick(change, 7_000)!!
        assertTrue(l.receive(supported.copy(settings = change.applied(supported.settings), answering = accepted)).isEmpty())
        assertFalse(l.anyPending)
    }

    @Test fun oldOrInvalidStopsKeepTodaysButton() {
        for ((count, current) in listOf(null to null, 1 to 1, 0 to 0, 3 to null, null to 2, 3 to 0, 3 to 4)) {
            val b = DesktopDisplays.button(count, current, null, true, current)
            assertEquals("Desktop", b.label); assertEquals(DesktopDisplays.todaysLabel, b.accessibilityLabel)
            assertFalse(b.steps); assertFalse(b.onVirtual); assertEquals(0, b.dots); assertNull(b.counter)
            assertNull(b.accessibilityValue); assertNull(b.accessibilityHint)
            assertFalse(DesktopDisplays.tapSendsNext(true, count, current))
        }
    }

    @Test fun desktopButtonShowsTheHostStop() {
        val b = DesktopDisplays.button(3, 2, listOf("Main", " DELL \n", "Virtual Desktop"), true, 3)
        assertEquals("Desktop 2", b.label); assertEquals(3, b.dots); assertEquals(2, b.lit); assertNull(b.counter)
        assertEquals("Desktop", b.accessibilityLabel); assertEquals("Display 2 of 3, DELL", b.accessibilityValue)
        assertEquals("Shows the next display.", b.accessibilityHint); assertTrue(b.steps)
        val window = DesktopDisplays.button(3, 2, null, false, 3)
        assertEquals("Desktop 2", window.label); assertEquals(0, window.dots); assertFalse(window.steps)
        assertEquals("Shows the Mac’s desktop.", window.accessibilityHint)
        assertFalse(DesktopDisplays.tapSendsNext(false, 3, 2)); assertTrue(DesktopDisplays.tapSendsNext(true, 3, 2))
        assertEquals("Display 2 of 3", DesktopDisplays.value(2, 3, listOf("Main")))
        assertEquals("Display 2 of 3", DesktopDisplays.value(2, 3, listOf("Main", " \n", "Virtual Desktop")))
    }

    @Test fun virtualStopAndManyDisplays() {
        val virtual = DesktopDisplays.button(3, 3, null, true, 3)
        assertEquals("Virtual", virtual.label); assertTrue(virtual.onVirtual)
        assertEquals("Virtual Desktop, 3 of 3", virtual.accessibilityValue)
        assertEquals("Virtual", DesktopDisplays.label(3, 3, 3))
        assertEquals("Desktop 1", DesktopDisplays.label(3, 1, 3))
        assertEquals(6, DesktopDisplays.button(6, 6, null, true).dots)
        val many = DesktopDisplays.button(7, 3, null, true)
        assertEquals("3/7", many.counter); assertEquals(0, many.dots); assertEquals(0, many.lit)
        assertNull(DesktopDisplays.button(7, 3, null, false).counter)
    }

    @Test fun wordsMatchTheIphone() {
        assertEquals("A desktop of its own for your devices, after Mac mini’s screens. Turning it on shows it.",
            VirtualDesktopWords.panelFootnote(false, "Mac mini", null, null))
        assertEquals("Tap Desktop to step to it. It is here only while a device shows it. Its size: 1218 × 800 at 60 Hz.",
            VirtualDesktopWords.panelFootnote(true, "Mac", VirtualDesktopState.parse("1218x800@2"), 60))
        assertEquals("Its size: 1218 × 800.", VirtualDesktopWords.sizeLine(1218, 800, null))
        assertEquals("Only a device paired with Mac can change this.", VirtualDesktopWords.unpaired("Mac"))
    }

    @Test fun nextDisplayIsAnEmptyKind47() {
        assertEquals(47, Kind.NEXT_DISPLAY)
        val message = MessageReader(ByteArrayInputStream(Wire.encode(Kind.NEXT_DISPLAY))) {}.next()
        assertEquals(47, message.kind); assertTrue(message.payload.isEmpty())
    }
}
