package sh.taf.billi.review

/**
 * A first guess at the amount and direction of a message no parser could read,
 * to fill in the form. The user checks both before anything is saved.
 */
object MessageGuess {
    private val rupees = Regex("""(?:₹|\bRs\.?|\bINR\.?)\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)""", RegexOption.IGNORE_CASE)
    private val balance = Regex("""\b(?:bal(?:ance)?|limit|lmt)\b[^.;₹]{0,20}$""", RegexOption.IGNORE_CASE)
    private val direction = Regex(
        """\b(?:(credited|received|deposited|refund(?:ed)?)|(debited|paid|sent|spent|withdrawn|transferred|purchase))\b""",
        RegexOption.IGNORE_CASE
    )

    private fun find(body: String): MatchResult? =
        rupees.findAll(body).firstOrNull { !balance.containsMatchIn(body.substring(0, it.range.first)) }

    /** The first rupee amount that isn't a balance or a card limit, as typed text ("1250.50"). */
    fun amount(body: String): String? = find(body)?.groupValues?.get(1)?.replace(",", "")

    /** Where that amount is in [body], "Rs." included. */
    fun amountRange(body: String): IntRange? = find(body)?.range

    /** Decided by the first word about money moving, so "debited ... and credited to X" is money out. */
    fun type(body: String): String =
        if (direction.find(body)?.groupValues?.get(1).isNullOrEmpty()) "expense" else "income"
}
