package app.stepduel.friends

import java.security.SecureRandom

/** No 0/O, 1/I/L: the code is often read aloud. */
private const val ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ"
const val CODE_LENGTH = 6

fun newFriendCode(random: java.util.Random = SecureRandom()): String =
    String(CharArray(CODE_LENGTH) { ALPHABET[random.nextInt(ALPHABET.length)] })

/** Accepts what people type or paste, or returns null if it can't be a code. */
fun parseFriendCode(input: String): String? =
    input.uppercase(java.util.Locale.ROOT).filter { it.isLetterOrDigit() }
        .takeIf { code -> code.length == CODE_LENGTH && code.all { it in ALPHABET } }

fun friendshipId(a: String, b: String) = if (a < b) "${a}_$b" else "${b}_$a"
