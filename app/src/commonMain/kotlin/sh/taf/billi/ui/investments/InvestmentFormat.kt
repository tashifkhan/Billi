package sh.taf.billi.ui.investments

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.rounded.CandlestickChart
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.CurrencyBitcoin
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Diamond
import androidx.compose.material.icons.rounded.Elderly
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import kotlinx.datetime.LocalDate
import sh.taf.billi.data.InvestmentKind
import sh.taf.billi.data.InvestmentSip
import sh.taf.billi.data.SipFrequency
import sh.taf.billi.data.SipSchedule
import sh.taf.billi.platform.formatFixed
import sh.taf.billi.ui.format.dayLabel
import sh.taf.billi.ui.format.formatMoney
import sh.taf.billi.ui.theme.ExpenseRed
import sh.taf.billi.ui.theme.IncomeGreen
import kotlin.math.abs

/** The tab's icon: a line going up. */
val InvestmentsIcon: ImageVector get() = Icons.AutoMirrored.Rounded.ShowChart

internal val InvestmentKind.icon: ImageVector
    get() = when (this) {
        InvestmentKind.MUTUAL_FUND -> Icons.Rounded.PieChart
        InvestmentKind.STOCK -> Icons.Rounded.CandlestickChart
        InvestmentKind.EPF -> Icons.Rounded.Work
        InvestmentKind.PPF -> Icons.Rounded.Savings
        InvestmentKind.NPS -> Icons.Rounded.Elderly
        InvestmentKind.BOND -> Icons.Rounded.Description
        InvestmentKind.FD -> Icons.Rounded.Lock
        InvestmentKind.GOLD -> Icons.Rounded.Diamond
        InvestmentKind.CRYPTO -> Icons.Rounded.CurrencyBitcoin
        InvestmentKind.OTHER -> Icons.Rounded.Category
    }

/** "+12.4%" or "−3.1%". */
internal fun signedPercent(value: Double): String {
    val sign = if (value >= 0) "+" else "−"
    return sign + formatFixed(abs(value), 1) + "%"
}

/** "+₹1,240.00" or "−₹310.00". */
internal fun signedMoney(currency: String, value: Double): String =
    (if (value >= 0) "+" else "−") + formatMoney(currency, abs(value))

@Composable
internal fun gainColor(value: Double): Color = when {
    value >= 0.005 -> IncomeGreen
    value <= -0.005 -> ExpenseRed
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

/** Units without trailing zeros, up to 4 places: 12.5, 0.0031, 10. */
internal fun formatUnits(units: Double): String {
    val fixed = formatFixed(units, 4, machine = true).trimEnd('0').trimEnd('.')
    return fixed.ifEmpty { "0" }
}

/** "₹5,000 monthly" */
internal fun sipLine(currency: String, sip: InvestmentSip): String =
    formatMoney(currency, sip.amount) + " " + SipFrequency.fromId(sip.frequency).label.lowercase()

/** "Next on Mon, 5 Jan 2027", "Paused" or "Ended". */
internal fun sipStatus(sip: InvestmentSip, closed: Boolean): String {
    if (closed) return "Stopped, holding closed"
    if (!sip.active) return "Paused"
    val next = SipSchedule.nextDue(sip, sh.taf.billi.data.repository.InvestmentRepository.today()) ?: return "Ended"
    return "Next on " + dayLabel(next.toString())
}

/** 1500.0 to "1500", 12.5 to "12.5", for prefilling a field. */
internal fun plainNumber(value: Double): String =
    if (value % 1.0 == 0.0 && abs(value) < 1e15) value.toLong().toString() else formatFixed(value, 4, machine = true).trimEnd('0').trimEnd('.')

/** A text field's number, or null when blank or not a number. */
internal fun String.amountOrNull(): Double? = trim().replace(",", "").toDoubleOrNull()

internal fun isoDay(date: LocalDate): String = "${date}T00:00:00"
