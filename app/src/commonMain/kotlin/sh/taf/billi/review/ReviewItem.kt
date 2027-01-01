package sh.taf.billi.review

import sh.taf.billi.data.Transaction
import sh.taf.billi.data.UnrecognizedSms
import sh.taf.billi.notifications.AwaitingAccount
import sh.taf.billi.platform.formatDate

/** Something Billi couldn't settle on its own, for the review opened from Home. */
sealed interface ReviewItem {
    /** Stays the same while the item waits. */
    val key: String

    /** A saved payment with a gap. At least one of the three is set. */
    data class Payment(
        val transaction: Transaction,
        /** Set when the account isn't known yet. */
        val awaiting: AwaitingAccount?,
        val needsName: Boolean,
        val needsCategory: Boolean
    ) : ReviewItem {
        /** A skipped message keeps the key it had, so the review knows it's the same thing. */
        override val key
            get() = if (transaction.keptFromMessage) messageKey(transaction.smsSender, transaction.transactionDate, transaction.smsBody)
            else "$PAYMENT${transaction.id}"
    }

    /** A message that looks like a payment, but that Billi couldn't read. Nothing is saved from it yet. */
    data class Message(val sms: UnrecognizedSms) : ReviewItem {
        override val key get() = messageKey(sms.sender, sms.dateIso, sms.body)
    }

    companion object {
        /** What the [key] of each kind starts with. */
        const val PAYMENT = "payment-"
        const val MESSAGE = "message-"

        private fun messageKey(sender: String?, dateIso: String, body: String?) = "$MESSAGE$sender-$dateIso-${body.hashCode()}"
    }
}

/** When the message arrived, the way transactions store their date. */
internal val UnrecognizedSms.dateIso: String
    get() = formatDate(timestamp, "yyyy-MM-dd'T'HH:mm:ss", machine = true)

/**
 * Saved by skipping an unread message. Importers always set a hash, and adding
 * the payment by hand sets its name, so only these have a message and neither.
 */
internal val Transaction.keptFromMessage: Boolean
    get() = smsBody != null && transactionHash == null && !setByHand(Transaction.NAME)

/** What importers save as the name when the message has none. */
const val UNKNOWN_MERCHANT = "Unknown Merchant"

/** The payee's name, or null when the message had none. */
val Transaction.knownMerchant: String?
    get() = merchantName?.trim()?.takeIf { it.isNotEmpty() && it != UNKNOWN_MERCHANT }
