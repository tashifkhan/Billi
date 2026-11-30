package sh.taf.billi.ui.app

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.DonutLarge
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.ui.graphics.vector.ImageVector
import sh.taf.billi.core.AppTab
import sh.taf.billi.ui.components.DebtIcon
import sh.taf.billi.ui.components.TabMotion
import sh.taf.billi.ui.investments.InvestmentsIcon

internal val AppTab.icon: ImageVector
    get() = when (this) {
        AppTab.HOME -> Icons.Rounded.Home
        AppTab.ANALYTICS -> Icons.Rounded.BarChart
        AppTab.BUDGETS -> Icons.Rounded.DonutLarge
        AppTab.ACCOUNTS -> Icons.Rounded.AccountBalance
        AppTab.DEBTS -> DebtIcon
        AppTab.INVESTMENTS -> InvestmentsIcon
        AppTab.SUBSCRIPTIONS -> Icons.Rounded.Subscriptions
        AppTab.MORE -> Icons.Rounded.MoreHoriz
    }

/** What each icon does when tapped in the floating bar, picked to suit its shape. */
internal val AppTab.motion: TabMotion
    get() = when (this) {
        AppTab.HOME -> TabMotion.HOP
        AppTab.ANALYTICS -> TabMotion.HOP
        // A ring and three dots both look right turning.
        AppTab.BUDGETS -> TabMotion.FULL_TURN
        AppTab.ACCOUNTS -> TabMotion.WIGGLE
        AppTab.DEBTS -> TabMotion.WIGGLE
        AppTab.INVESTMENTS -> TabMotion.HOP
        AppTab.SUBSCRIPTIONS -> TabMotion.FULL_TURN
        AppTab.MORE -> TabMotion.HALF_TURN
    }
