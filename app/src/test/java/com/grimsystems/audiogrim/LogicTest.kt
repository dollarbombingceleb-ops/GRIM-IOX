package com.grimsystems.audiogrim

import org.junit.Assert.assertEquals
import org.junit.Test

class LogicTest {
    @Test fun formatsTime() {
        assertEquals("0:00", Logic.time(-5))
        assertEquals("3:07", Logic.time(187_000))
    }

    @Test fun searches() {
        val t = listOf(Track("a", "Night Drive", "Grim", "One", 0), Track("b", "Sunrise", "Ama", "Two", 0))
        assertEquals(listOf("a"), Logic.search(t, " grim ").map { it.uri })
        assertEquals(2, Logic.search(t, "").size)
    }
}
