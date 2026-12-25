package com.pennywiseai.parser.notification

/**
 * The two texts SBI Card sends for one autopay charge, seconds apart and from
 * the same sender. Only [DEBIT] has a reference number, so nothing but the
 * wording tells the pair from two separate charges.
 */
enum class AutopayAlert {
    /** "Rs.X has been debited to your SBI Credit Card XX1234 against recurring e-mandate ..." */
    DEBIT,

    /**
     * "Trxn. of Rs.X done on your credit card ending 1234 without effecting add'nl
     * factor of authentication ...". Also sent alone, for a charge with no mandate.
     */
    NO_OTP;

    companion object {
        private val noOtp = Regex("""without\s+effecting\s+add\S*\s+factor\s+of\s+authentication""", RegexOption.IGNORE_CASE)
        private val debit = Regex("""\bdebited\b.{0,80}?\bagainst\s+recurring\s+e-mandate\b""", RegexOption.IGNORE_CASE)

        fun of(message: String?): AutopayAlert? = when {
            message == null -> null
            debit.containsMatchIn(message) -> DEBIT
            noOtp.containsMatchIn(message) -> NO_OTP
            else -> null
        }
    }
}
