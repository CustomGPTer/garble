// SPDX-License-Identifier: GPL-3.0-only
// Garble – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.

package uk.jj.garble.ui

import java.util.Locale
import uk.jj.garble.R
import uk.jj.garble.Str
import uk.jj.garble.crypto.GarbleCodec
import uk.jj.garble.data.ChatMessage
import uk.jj.garble.data.Contact
import uk.jj.garble.data.Peer
import uk.jj.garble.security.Vault
import uk.jj.garble.security.WrongTryGuard

/**
 * The vault, pairing, message and backup code explains problems in English, and the practice chat is saved in
 * English. Nothing there changes with the language: these functions give the same words in the language on screen.
 */
private val KNOWN = mapOf(
    // Vault and PINs
    "Too many wrong passwords. Everything in Garble has been erased, as set in Settings." to R.string.erased_after_wrong_passwords,
    "Not enough free memory to check the password. Close other apps and try again." to R.string.not_enough_free_memory,
    "Key record is damaged" to R.string.key_record_is_damaged,
    "Unsupported key settings" to R.string.unsupported_key_settings,
    "Garble is locked." to R.string.garble_is_locked,
    "This phone can no longer read the key that protects Garble." to R.string.key_can_no_longer_be_read,
    "That key doesn't open this vault." to R.string.that_key_doesnt_open_this_vault,
    "Unable to unlock. Try again later." to R.string.unable_to_unlock_try_again_later,
    "Could not check the existing credentials. Nothing was changed." to R.string.could_not_check_existing_credentials,
    "Choose a different password or PIN. That one is already in use." to R.string.choose_a_different_password_or_pin,
    "The security chip's key for Garble is not available." to R.string.security_chip_key_not_available,
    "Unable to create the security chip key" to R.string.unable_to_create_security_chip_key,
    "Sealed key is damaged" to R.string.sealed_key_is_damaged,
    "Record is damaged" to R.string.record_is_damaged,
    "Could not set the PIN. Check your settings." to R.string.could_not_set_the_pin,
    "Unlock Garble first." to R.string.unlock_garble_first,
    "Could not remove the old decoy data. Try again." to R.string.could_not_remove_old_decoy_data,
    "Could not remove the old decoy. Try again." to R.string.could_not_remove_old_decoy,
    // Pairing, groups and contacts
    "That isn't a Garble pairing code." to R.string.not_a_pairing_code,
    "That code didn't scan properly. Try again." to R.string.t_scan_again,
    "That code is from a newer version of Garble. Update Garble on this phone." to R.string.code_from_newer_version,
    "That's this phone's own code." to R.string.this_phones_own_code,
    "Bad public key" to R.string.bad_public_key,
    "Unsafe public key" to R.string.unsafe_public_key,
    "That isn't a Garble group code." to R.string.not_a_group_code,
    "That group code is from a newer Garble. Update Garble." to R.string.group_code_from_newer_garble,
    "Garble couldn't read its saved groups, so nothing was changed." to R.string.couldnt_read_saved_groups,
    "Garble couldn't read its saved contacts, so nothing was changed." to R.string.couldnt_read_saved_contacts,
    "Unknown contact list version" to R.string.unknown_contact_list_version,
    "Contact not found" to R.string.contact_not_found,
    // Files and backups
    "Files can be up to 100 MB." to R.string.files_can_be_up_to_100_mb,
    "That password doesn't open this backup." to R.string.password_doesnt_open_backup,
    "That isn't a Garble backup file." to R.string.not_a_backup_file,
    "Unsupported backup settings" to R.string.unsupported_backup_settings,
    // Password strength
    "Too short" to R.string.strength_too_short,
    "Very weak" to R.string.strength_very_weak,
    "Weak" to R.string.strength_weak,
    "Fair" to R.string.strength_fair,
    "Strong" to R.string.strength_strong,
    "Excellent" to R.string.strength_excellent,
    "Cracked instantly" to R.string.cracked_instantly,
    "Cracked in seconds" to R.string.cracked_in_seconds,
    "Thousands of years to crack" to R.string.thousands_of_years_to_crack,
    "Millions of years to crack" to R.string.millions_of_years_to_crack,
    "Billions of years to crack" to R.string.billions_of_years_to_crack,
)

private val PRACTICE = mapOf(
    "Hi! I'm your practice partner. You just opened your first garble 🎉" to R.string.practice_reply_1,
    "Nice one. Try encrypting a reply in WhatsApp next: type, select, tap Garble." to R.string.practice_reply_2,
    "Everything you send is locked to one person. Only their phone can open it." to R.string.practice_reply_3,
    "Got it! When you're ready, pair a real contact in person and compare the six words." to R.string.practice_reply_4,
)
private const val PRACTICE_NAME = "Practice partner"

/** The language on screen. English keeps its British dates. */
fun shownLocale(): Locale = Str.t(R.string.language_code).let { if (it == "en") Locale.UK else Locale.forLanguageTag(it) }

/** For numbers on screen: the phone's own style unless a language is chosen in Settings. */
fun numberLocale(): Locale = if (Str.language().isEmpty()) Locale.getDefault() else shownLocale()

fun shown(message: String): String = KNOWN[message]?.let { Str.t(it) } ?: when {
    message.startsWith("Use at least ") -> Str.f(R.string.use_at_least_characters, message.filter { it.isDigit() })
    message.startsWith("Messages can be up to ") -> Str.f(R.string.messages_can_be_up_to, String.format(numberLocale(), "%,d", GarbleCodec.MAX_TEXT))
    else -> message
}

/** What went wrong, for the screen. [otherwise] is the text for a problem without a message. */
fun problem(e: Throwable, otherwise: Int): String = when (e) {
    is WrongTryGuard.LockedOut -> waitProblem(e.remainingMs)
    is Vault.WrongPassword -> if (e.waitMs > 0) Str.f(R.string.incorrect_password_try_again_in, waitText(e.waitMs)) else Str.t(R.string.incorrect_password)
    else -> e.message?.takeIf { it.isNotBlank() }?.let { shown(it) } ?: Str.t(otherwise)
}

fun waitProblem(ms: Long): String = Str.f(R.string.too_many_wrong_passwords_try_again_in, waitText(ms))

/** A wait in words, rounded up like WrongTryGuard.describe. */
private fun waitText(ms: Long): String {
    val s = ((ms + 999) / 1000).coerceAtLeast(1).toInt()
    if (s < 60) return Str.q(R.plurals.wait_seconds, s, s)
    if (s < 3600) return ((s + 59) / 60).let { Str.q(R.plurals.wait_minutes, it, it) }
    val m = (s % 3600 + 59) / 60
    return Str.q(R.plurals.wait_hours, s / 3600, s / 3600) + if (m > 0) " " + Str.q(R.plurals.wait_more_minutes, m, m) else ""
}

/** The crack time from PasswordStrength. */
fun crackTime(english: String): String {
    val n = english.filter { it.isDigit() }.toIntOrNull() ?: return shown(english)
    val id = when {
        "minutes" in english -> R.plurals.cracked_in_minutes
        "hours" in english -> R.plurals.cracked_in_hours
        "days" in english -> R.plurals.days_to_crack
        "months" in english -> R.plurals.months_to_crack
        else -> R.plurals.years_to_crack
    }
    return Str.q(id, n, n)
}

/** The practice partner is saved under an English name. A name typed by the user is always shown as typed. */
val Peer.label: String get() = if (practice && name == PRACTICE_NAME) Str.t(R.string.practice_partner) else name
val Contact.label: String get() = if (id.startsWith(Peer.PRACTICE) && name == PRACTICE_NAME) Str.t(R.string.practice_partner) else name

/** A message as shown: exactly as written, apart from the practice partner's four replies. */
fun ChatMessage.shown(from: Peer): String = if (from.practice && !outgoing) PRACTICE[text]?.let { Str.t(it) } ?: text else text
