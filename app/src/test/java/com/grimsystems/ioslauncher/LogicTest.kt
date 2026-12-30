package com.grimsystems.ioslauncher

import org.junit.Assert.*
import org.junit.Test

class LogicTest {
    @Test fun commands() {
        assertEquals(Command.Open("whatsapp"), parse("Hey Grimsy, open WhatsApp"))
        assertEquals(Command.Call("0241234567"), parse("call 024 123 4567"))
        assertEquals(Command.Text("0241234567", "on my way"), parse("text 0241234567 saying on my way"))
        assertEquals(Command.Torch(false), parse("turn off the torch"))
        assertEquals(Command.Timer(300), parse("set a timer for 5 minutes"))
        assertEquals(Command.Alarm(18, 30), parse("set alarm for 6:30 pm"))
        assertEquals(Command.Sum("15"), parse("what is 5 times 3"))
        assertEquals(Command.Unknown, parse("tell me a story"))
    }
    @Test fun pinHash() {
        assertEquals(hashPin("1234", "a"), hashPin("1234", "a"))
        assertNotEquals(hashPin("1234", "a"), hashPin("1235", "a"))
    }
    private fun s(vararg ids: String) = Slot(ids.toList(), if (ids.size > 1) "Folder" else null)
    @Test fun folders() {
        val list = listOf(s("a"), s("b"), s("c"))
        assertEquals(listOf(s("b", "a"), s("c")), merge(list, 0, 1))
        assertEquals(list, merge(list, 1, 1))
        assertEquals(listOf(s("b"), s("c"), s("a")), move(list, 0, 9))
    }
    @Test fun layoutFollowsInstalledApps() =
        assertEquals(listOf(s("b"), s("d")), reconcile(listOf(s("a", "b"), s("c")), listOf("b", "c", "d"), listOf("c")))
}
