// SPDX-License-Identifier: GPL-3.0-only
// Garble – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.

package uk.jj.garble.security

import kotlin.math.log2
import kotlin.math.pow

/**
 * Plain-English password strength, judged against an attacker who has copied the vault and is guessing
 * offline. Because every guess costs a 64 MB Argon2id run, that attacker is assumed to manage about
 * 10,000 guesses a second with serious hardware, which is generous to them.
 */
object PasswordStrength {
    data class Result(val score: Int, val label: String, val crackTime: String, val bits: Double)

    private const val GUESSES_PER_SECOND = 10_000.0
    private val common = setOf(
        "password", "passw0rd", "123456", "12345678", "123456789", "1234567890", "qwerty", "qwertyuiop", "abc123", "letmein",
        "iloveyou", "admin", "welcome", "monkey", "dragon", "football", "baseball", "liverpool", "manchester", "arsenal", "chelsea",
        "sunshine", "princess", "trustno1", "superman", "batman", "starwars", "whatever", "shadow", "master", "michael", "jordan",
        "charlie", "freedom", "secret", "summer", "winter", "garble", "android", "samsung", "google", "hello", "loveyou", "pokemon",
    )
    private val rows = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm", "1234567890", "abcdefghijklmnopqrstuvwxyz")

    fun check(pw: String): Result {
        if (pw.isEmpty()) return Result(0, "Too short", "Type a password", 0.0)
        var pool = 0
        if (pw.any { it.isLowerCase() }) pool += 26
        if (pw.any { it.isUpperCase() }) pool += 26
        if (pw.any { it.isDigit() }) pool += 10
        if (pw.any { !it.isLetterOrDigit() && it.code < 128 }) pool += 33
        if (pw.any { it.code >= 128 }) pool += 100
        var bits = pw.length * log2(pool.coerceAtLeast(10).toDouble())

        val lower = pw.lowercase()
        // Repeated characters and runs count far less than random ones.
        val distinct = lower.toSet().size
        if (distinct <= 2) bits = minOf(bits, 10.0)
        else if (distinct < pw.length / 2) bits *= 0.6
        for (row in rows) for (len in 4..row.length) for (i in 0..row.length - len) {
            val run = row.substring(i, i + len)
            if (lower.contains(run) || lower.contains(run.reversed())) bits -= len * 2.5
        }
        // Whole common passwords or common words with a few extras.
        val core = lower.replace(Regex("[^a-z]"), "")
        if (lower in common || core in common) bits = minOf(bits, 14.0)
        else for (w in common) if (w.length >= 5 && lower.contains(w)) bits -= w.length * 3.0
        if (Regex("(19|20)\\d\\d").containsMatchIn(lower)) bits -= 6
        if (pw.length < Vault.MIN_PASSWORD) bits = minOf(bits, 20.0)
        bits = bits.coerceAtLeast(1.0)

        val score = when {
            pw.length < Vault.MIN_PASSWORD -> 0
            bits < 30 -> 0
            bits < 40 -> 1
            bits < 52 -> 2
            bits < 68 -> 3
            else -> 4
        }
        val label = if (pw.length < Vault.MIN_PASSWORD) "Too short" else listOf("Very weak", "Weak", "Fair", "Strong", "Excellent")[score]
        return Result(score, label, describeSeconds(2.0.pow(bits - 1) / GUESSES_PER_SECOND), bits)
    }

    fun describeSeconds(s: Double): String = when {
        s < 1 -> "Cracked instantly"
        s < 60 -> "Cracked in seconds"
        s < 3600 -> "Cracked in ${(s / 60).toInt().coerceAtLeast(1)} minutes"
        s < 86_400 -> "Cracked in ${(s / 3600).toInt().coerceAtLeast(1)} hours"
        s < 86_400 * 31 -> "About ${(s / 86_400).toInt().coerceAtLeast(1)} days to crack"
        s < 86_400 * 365.0 -> "About ${(s / (86_400 * 30.4)).toInt().coerceAtLeast(1)} months to crack"
        s < 86_400 * 365.0 * 1000 -> "About ${(s / (86_400 * 365.0)).toInt().coerceAtLeast(1)} years to crack"
        s < 86_400 * 365.0 * 1e6 -> "Thousands of years to crack"
        s < 86_400 * 365.0 * 1e9 -> "Millions of years to crack"
        else -> "Billions of years to crack"
    }
}
