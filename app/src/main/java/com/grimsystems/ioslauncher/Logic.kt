package com.grimsystems.ioslauncher

import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** The passcode is never stored, only this salted, slow hash of it. */
fun hashPin(pin: String, salt: String): String =
    SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        .generateSecret(PBEKeySpec(pin.toCharArray(), salt.toByteArray(), 60_000, 256))
        .encoded.joinToString("") { "%02x".format(it) }

sealed class Command {
    data class Open(val app: String) : Command()
    data class Call(val number: String) : Command()
    data class Text(val number: String, val body: String) : Command()
    data class Torch(val on: Boolean) : Command()
    data class Timer(val seconds: Int) : Command()
    data class Alarm(val hour: Int, val minute: Int) : Command()
    data class Volume(val up: Boolean) : Command()
    data class Sum(val answer: String) : Command()
    data object Time : Command()
    data object Battery : Command()
    data object Unknown : Command()
}

/** Grimsy understands a fixed set of phrases and works without internet. */
fun parse(input: String): Command {
    val s = input.lowercase().trim().removePrefix("hey grimsy").removePrefix("grimsy").trim(' ', ',', '.', '?', '!')
    fun m(p: String) = Regex(p).find(s)?.groupValues
    m("^(?:open|launch|start) (.+)$")?.let { return Command.Open(it[1]) }
    m("^(?:call|dial) ([+\\d ()-]{3,})$")?.let { return Command.Call(it[1].filter { c -> c.isDigit() || c == '+' }) }
    m("^(?:text|message|sms) ([+\\d][\\d ()-]{2,}\\d) ?(?:saying )?(.*)$")?.let {
        return Command.Text(it[1].filter { c -> c.isDigit() || c == '+' }, it[2])
    }
    if (s.contains("torch") || s.contains("flashlight")) return Command.Torch(!s.contains("off"))
    m("timer (?:for )?(\\d{1,4}) ?(second|minute|hour)")?.let {
        val unit = when (it[2]) { "second" -> 1; "minute" -> 60; else -> 3600 }
        return Command.Timer(it[1].toInt() * unit)
    }
    m("alarm (?:for |at )?(\\d{1,2})(?:[: ](\\d{2}))? ?(a\\.?m|p\\.?m)?")?.let {
        var h = it[1].toInt()
        if (it[3].startsWith("p") && h < 12) h += 12
        if (it[3].startsWith("a") && h == 12) h = 0
        val minute = it[2].toIntOrNull() ?: 0
        if (h in 0..23 && minute in 0..59) return Command.Alarm(h, minute)
    }
    if (s.contains("volume") || s.contains("louder") || s.contains("quieter"))
        return Command.Volume(!(s.contains("down") || s.contains("lower") || s.contains("quieter")))
    if (s.contains("battery")) return Command.Battery
    if (s.contains("what time") || s == "time") return Command.Time
    val sum = s.removePrefix("what is ").removePrefix("what's ").replace("plus", "+").replace("minus", "−")
        .replace("times", "×").replace("multiplied by", "×").replace("divided by", "÷")
        .replace("x", "×").replace("*", "×").replace("/", "÷").replace("-", "−").replace(" ", "")
    if (Regex("^\\d+(\\.\\d+)?([+−×÷]\\d+(\\.\\d+)?)+$").matches(sum)) return Command.Sum(evaluate(sum))
    return Command.Unknown
}

/** One home screen position: a single app, or a folder when it has a name. */
data class Slot(val ids: List<String>, val folder: String? = null)

/** Keeps the saved layout in step with what is installed, without disturbing the order. */
fun reconcile(saved: List<Slot>, installed: List<String>, dock: List<String>): List<Slot> {
    val available = installed.toMutableSet().apply { removeAll(dock.toSet()) }
    val kept = saved.mapNotNull { slot ->
        val ids = slot.ids.filter { available.remove(it) }
        when {
            ids.isEmpty() -> null
            ids.size == 1 -> Slot(ids)
            else -> Slot(ids, slot.folder ?: "Folder")
        }
    }
    return kept + installed.filter { it in available }.map { Slot(listOf(it)) }
}

fun move(slots: List<Slot>, from: Int, to: Int): List<Slot> {
    if (from !in slots.indices) return slots
    val list = slots.toMutableList()
    val item = list.removeAt(from)
    list.add(to.coerceIn(0, list.size), item)
    return list
}

/** Dropping one icon on another makes a folder, or adds to an existing one. Folders cannot nest. */
fun merge(slots: List<Slot>, from: Int, onto: Int): List<Slot> {
    if (from == onto || from !in slots.indices || onto !in slots.indices || slots[from].folder != null) return slots
    val target = slots[onto]
    val list = slots.toMutableList()
    list[onto] = Slot(target.ids + slots[from].ids, target.folder ?: "Folder")
    list.removeAt(from)
    return list
}
