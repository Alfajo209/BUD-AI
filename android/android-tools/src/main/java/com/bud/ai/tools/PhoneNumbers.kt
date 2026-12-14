package com.bud.ai.tools

/** Phone-number helpers. Kept simple and conservative: when unsure, BUD asks instead of guessing. */
object PhoneNumbers {

    private val numberShape = Regex("""^\+?[\d\s\-().]+$""")

    /** True for things like "98765 43210", "+91-98765-43210", "100". */
    fun looksLikeNumber(s: String): Boolean {
        val t = s.trim()
        return numberShape.matches(t) && t.count { it.isDigit() } >= 3
    }

    /** Keeps a leading + and the digits, which is what the dialer and SMS apps expect. */
    fun dialable(s: String): String {
        val t = s.trim()
        val digits = t.filter { it.isDigit() }
        return if (t.startsWith("+")) "+$digits" else digits
    }

    /**
     * International digits (no +) for a WhatsApp link, or null when the country can't be known.
     * [countryCode] is the calling code of the phone's own country, e.g. "91" for India.
     */
    fun international(number: String, countryCode: String?): String? {
        val t = number.trim()
        val digits = t.filter { it.isDigit() }
        if (digits.isEmpty()) return null
        return when {
            t.startsWith("+") -> digits.takeIf { it.length in 8..15 }
            digits.startsWith("00") -> digits.drop(2).takeIf { it.length in 8..15 }
            countryCode == null -> null
            // National numbers: 0 trunk prefix + subscriber number (India, UK, …).
            digits.startsWith("0") && digits.length == 11 -> countryCode + digits.drop(1)
            digits.length == 10 -> countryCode + digits
            // Already includes the country code, e.g. 919876543210.
            digits.startsWith(countryCode) && digits.length in 11..15 -> digits
            else -> null
        }
    }

    /** Calling code for an ISO country (from the SIM or network). Only countries we can vouch for. */
    fun callingCode(iso: String?): String? = when (iso?.lowercase()) {
        "in" -> "91"
        "us", "ca" -> "1"
        "gb" -> "44"
        "au" -> "61"
        "ae" -> "971"
        "sg" -> "65"
        "my" -> "60"
        "lk" -> "94"
        "de" -> "49"
        "fr" -> "33"
        else -> null
    }

    /** "+919876543210" → "+91 98765 43210" style grouping is locale-specific; show the raw dialable form. */
    fun display(number: String): String = dialable(number)
}
