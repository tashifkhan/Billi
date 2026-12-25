package sh.taf.billi.data

import kotlinx.datetime.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Subscription detection over a hand-built debit list. No database. */
class SubscriptionDetectorTest {

    private val today = LocalDate.parse("2026-12-02")
    private var nextId = 1

    private fun charge(
        merchant: String,
        amount: Double,
        date: String,
        category: String? = "Subscriptions",
        type: String = "expense",
        currency: String = "INR",
    ) = DetectorCharge(
        transactionId = nextId++,
        syncId = null,
        merchant = merchant,
        amount = amount,
        currency = currency,
        date = "${date}T09:30:00",
        categoryName = category,
        type = type,
    )

    private fun series(merchant: String, amount: Double, vararg dates: String, category: String? = "Subscriptions") =
        dates.map { charge(merchant, amount, it, category) }

    private fun workedExample(): List<DetectorCharge> =
        series("Cursor", 1650.0, "2026-09-10", "2026-10-10", "2026-11-10") +
            series("YouTube Premium", 189.0, "2026-09-20", "2026-10-20", "2026-11-20", category = "Entertainment") +
            series("JioFiber", 999.0, "2026-09-28", "2026-10-28", "2026-11-28", category = "Bills & Utilities") +
            series("Spotify", 119.0, "2026-08-25", "2026-09-25", "2026-10-25", "2026-11-25") +
            series("Hotstar", 299.0, "2026-03-15", "2026-06-15", "2026-09-15", category = "Entertainment") +
            series("GoDaddy Domain", 1099.0, "2025-01-05", "2026-01-05", category = "Other") +
            // Rent to a person every month: a transfer, never a subscription.
            listOf(
                charge("Ramesh", 18000.0, "2026-09-01", "Rent & Housing", type = "transfer"),
                charge("Ramesh", 18000.0, "2026-10-01", "Rent & Housing", type = "transfer"),
                charge("Ramesh", 18000.0, "2026-11-01", "Rent & Housing", type = "transfer"),
            ) +
            // The same grocery order every month is still groceries.
            series("BigBasket", 1200.0, "2026-09-07", "2026-10-07", "2026-11-07", category = "Groceries")

    @Test
    fun workedExampleFindsTheSixPlans() {
        val found = SubscriptionDetector.detect(workedExample(), today)

        assertEquals(
            listOf("Cursor", "Hotstar", "YouTube Premium", "Spotify", "JioFiber", "GoDaddy Domain"),
            found.map { it.name },
        )
        val byName = found.associateBy { it.name }
        fun check(name: String, amount: Double, period: SubscriptionPeriod, monthly: Double, last: String, next: String, count: Int) {
            val sub = byName.getValue(name)
            assertEquals(name, amount, sub.amount, 0.001)
            assertEquals(name, period, sub.period)
            assertEquals(name, monthly, sub.monthlyCost, 0.01)
            assertEquals(name, LocalDate.parse(last), sub.lastChargedOn)
            assertEquals(name, LocalDate.parse(next), sub.nextDueOn)
            assertEquals(name, count, sub.charges.size)
            assertEquals(name, "INR", sub.currency)
        }
        check("Cursor", 1650.0, SubscriptionPeriod.MONTHLY, 1650.0, "2026-11-10", "2026-12-10", 3)
        check("YouTube Premium", 189.0, SubscriptionPeriod.MONTHLY, 189.0, "2026-11-20", "2026-12-20", 3)
        check("JioFiber", 999.0, SubscriptionPeriod.MONTHLY, 999.0, "2026-11-28", "2026-12-28", 3)
        check("Spotify", 119.0, SubscriptionPeriod.MONTHLY, 119.0, "2026-11-25", "2026-12-25", 4)
        check("Hotstar", 299.0, SubscriptionPeriod.QUARTERLY, 299.0 / 3, "2026-09-15", "2026-12-15", 3)
        check("GoDaddy Domain", 1099.0, SubscriptionPeriod.ANNUAL, 1099.0 / 12, "2026-01-05", "2027-01-05", 2)

        // Charges newest first, keyed currency|merchantKey.
        val cursor = byName.getValue("Cursor")
        assertEquals("INR|cursor", cursor.key)
        assertEquals("cursor", cursor.merchantKey)
        assertEquals(listOf("2026-11-10", "2026-10-10", "2026-09-10"), cursor.charges.map { it.date.take(10) })

        // The plan's ₹3,149 rounds Hotstar to 100 and the domain to 92. Unrounded it is this.
        assertEquals(1650.0 + 189 + 999 + 119 + 299.0 / 3 + 1099.0 / 12, found.sumOf { it.monthlyCost }, 0.01)
    }

    @Test
    fun transfersAndGroceriesNeverQualify() {
        val keys = SubscriptionDetector.detect(workedExample(), today).map { it.merchantKey }
        assertTrue("ramesh" !in keys)
        assertTrue("bigbasket" !in keys)
    }

    @Test
    fun groceryRunWithMovingAmountsNeverQualifies() {
        // Uncategorized, roughly monthly, but the basket changes every time.
        val charges = listOf(
            charge("DMart", 2340.0, "2026-08-03", category = null),
            charge("DMart", 1875.0, "2026-09-02", category = null),
            charge("DMart", 2910.0, "2026-10-04", category = null),
            charge("DMart", 2105.0, "2026-11-03", category = null),
        )
        assertTrue(SubscriptionDetector.detect(charges, today).isEmpty())
    }

    @Test
    fun merchantSpellingsFoldIntoOneKey() {
        assertEquals("netflixcom", SubscriptionDetector.merchantKey("NETFLIX COM"))
        assertEquals("netflixcom", SubscriptionDetector.merchantKey("Netflix.com"))
        assertEquals("INR|netflix", SubscriptionDetector.key("inr", "Net-Flix"))

        val charges = listOf(
            charge("NETFLIX COM", 649.0, "2026-09-03"),
            charge("Netflix.com", 649.0, "2026-10-03"),
            charge("netflix com", 649.0, "2026-11-03"),
        )
        val found = SubscriptionDetector.detect(charges, today).single()
        assertEquals("INR|netflixcom", found.key)
        assertEquals("netflix com", found.name)
        assertEquals(3, found.charges.size)
    }

    @Test
    fun swiggyAndSwiggyOneStayApart() {
        assertTrue(SubscriptionDetector.merchantKey("Swiggy") != SubscriptionDetector.merchantKey("Swiggy One"))
        val charges = series("Swiggy One", 149.0, "2026-09-12", "2026-10-12", "2026-11-12") +
            listOf(
                charge("Swiggy", 149.0, "2026-10-26", "Food & Dining"),
                charge("Swiggy", 432.0, "2026-11-02", "Food & Dining"),
                charge("Swiggy", 149.0, "2026-11-19", "Food & Dining"),
            )
        val found = SubscriptionDetector.detect(charges, today).single()
        assertEquals("INR|swiggyone", found.key)
        // The food order at the same price didn't join the plan or break it.
        assertEquals(3, found.charges.size)
        assertTrue(found.charges.all { it.merchant == "Swiggy One" })
    }

    @Test
    fun ignoredKeysDropOut() {
        val found = SubscriptionDetector.detect(workedExample(), today, ignoredKeys = setOf("INR|cursor", "INR|hotstar"))
        assertEquals(listOf("YouTube Premium", "Spotify", "JioFiber", "GoDaddy Domain"), found.map { it.name })
    }

    @Test
    fun cancelledPlanGoesStale() {
        // Last paid Aug 10, so the Sep 10 charge is 2.5 months overdue.
        val charges = series("Zee5", 99.0, "2026-06-10", "2026-07-10", "2026-08-10")
        assertTrue(SubscriptionDetector.detect(charges, today).isEmpty())
        // Inside the 10 day window it still shows, due today.
        val lateButLive = series("Zee5", 99.0, "2026-08-25", "2026-09-25", "2026-10-25")
        val found = SubscriptionDetector.detect(lateButLive, today).single()
        assertEquals(today, found.nextDueOn)
    }

    @Test
    fun sameAmountMidCycleBuyKillsThePattern() {
        val bills = series("Metro Card", 500.0, "2026-09-05", "2026-10-05", "2026-11-05", category = null)
        assertEquals(1, SubscriptionDetector.detect(bills, today).size)

        val withTopUp = bills + charge("Metro Card", 500.0, "2026-10-25", category = null)
        assertTrue(SubscriptionDetector.detect(withTopUp, today).isEmpty())
    }

    @Test
    fun phoneBillMayVaryByTwentyPercent() {
        val amounts = listOf(500.0, 600.0, 560.0, 540.0)
        val dates = listOf("2026-08-12", "2026-09-12", "2026-10-12", "2026-11-12")
        fun bill(category: String?) = amounts.zip(dates).map { (a, d) -> charge("Airtel Postpaid", a, d, category) }

        val utility = SubscriptionDetector.detect(bill("Bills & Utilities"), today).single()
        assertEquals(SubscriptionPeriod.MONTHLY, utility.period)
        assertEquals(560.0, utility.amount, 0.001)
        assertEquals(4, utility.charges.size)

        // A user category that names the phone gets the same allowance.
        assertEquals(1, SubscriptionDetector.detect(bill("Mobile Recharge"), today).size)

        // Anywhere else the 5% rule holds.
        assertTrue(SubscriptionDetector.detect(bill("Entertainment"), today).isEmpty())

        // And 25% is the ceiling: a 900 month breaks it.
        val spike = bill("Bills & Utilities").dropLast(1) + charge("Airtel Postpaid", 900.0, "2026-11-12", "Bills & Utilities")
        assertTrue(SubscriptionDetector.detect(spike, today).isEmpty())
    }

    @Test
    fun weeklyNeedsFourCharges() {
        val three = series("Newspaper", 60.0, "2026-11-11", "2026-11-18", "2026-11-25", category = null)
        assertTrue(SubscriptionDetector.detect(three, today).isEmpty())
        val four = three + charge("Newspaper", 60.0, "2026-11-04", category = null)
        val found = SubscriptionDetector.detect(four, today).single()
        assertEquals(SubscriptionPeriod.WEEKLY, found.period)
        assertEquals(60.0 * 52 / 12, found.monthlyCost, 0.001)
        assertEquals(LocalDate.parse("2026-12-02"), found.nextDueOn)
    }

    @Test
    fun describeTwoCharges() {
        val gym = series("Cult Fit", 2000.0, "2026-10-15", "2026-11-15", category = "Health & Fitness")
        // Two monthly charges are short of detect's three.
        assertTrue(SubscriptionDetector.detect(gym, today).isEmpty())

        val described = SubscriptionDetector.describe(gym, today)
        assertNotNull(described)
        described!!
        assertEquals("INR|cultfit", described.key)
        assertEquals(SubscriptionPeriod.MONTHLY, described.period)
        assertEquals(2000.0, described.amount, 0.001)
        assertEquals(LocalDate.parse("2026-11-15"), described.lastChargedOn)
        assertEquals(LocalDate.parse("2026-12-15"), described.nextDueOn)
        assertEquals(2, described.charges.size)
    }

    @Test
    fun describeIgnoresStaleAndRollsTheDueDateForward() {
        val old = series("Duolingo", 349.0, "2026-01-01", "2026-02-01", category = "Education")
        val described = SubscriptionDetector.describe(old, today)!!
        assertEquals(SubscriptionPeriod.MONTHLY, described.period)
        assertEquals(LocalDate.parse("2027-01-01"), described.nextDueOn)
    }

    @Test
    fun describeWeeklyAndSingleCharge() {
        val weekly = series("Milk", 70.0, "2026-11-23", "2026-11-30", category = null)
        assertEquals(SubscriptionPeriod.WEEKLY, SubscriptionDetector.describe(weekly, today)!!.period)

        val once = listOf(charge("Notion", 800.0, "2026-11-20"))
        val single = SubscriptionDetector.describe(once, today)!!
        assertEquals(SubscriptionPeriod.MONTHLY, single.period)
        assertEquals(LocalDate.parse("2026-12-20"), single.nextDueOn)
    }

    @Test
    fun describeNeedsAnExpense() {
        val refunds = listOf(charge("Netflix", 649.0, "2026-11-03", type = "income"))
        assertNull(SubscriptionDetector.describe(refunds, today))
        assertNull(SubscriptionDetector.describe(emptyList(), today))
    }

    @Test
    fun oneAutopayChargeIsEnough() {
        val once = charge("Some New App", 849.50, "2026-11-20", category = "Other").copy(autopay = true)
        val found = SubscriptionDetector.detect(listOf(once), today).single()
        assertEquals(SubscriptionEvidence.AUTOPAY, found.evidence)
        assertEquals(SubscriptionPeriod.MONTHLY, found.period)
        assertEquals(LocalDate.parse("2026-12-20"), found.nextDueOn)

        // The same charge without the bank's word for it is just a purchase.
        assertTrue(SubscriptionDetector.detect(listOf(once.copy(autopay = false)), today).isEmpty())
        // Cancelled: nothing since September.
        assertTrue(SubscriptionDetector.detect(listOf(once.copy(date = "2026-09-20T09:00:00")), today).isEmpty())
        // SIPs live on the Investments tab, and a dismissal sticks.
        assertTrue(SubscriptionDetector.detect(listOf(once.copy(categoryName = "Investments")), today).isEmpty())
        assertTrue(SubscriptionDetector.detect(listOf(once), today, setOf("INR|somenewapp")).isEmpty())
    }

    @Test
    fun aKnownServiceNeedsNoPattern() {
        // A month is missing and the dollar price moved, so no cadence fits.
        val charges = series("Openaichatgptsubscr", 1999.0, "2026-09-12", "2026-11-12", category = "Shopping")
        val found = SubscriptionDetector.detect(charges, today).single()
        assertEquals(SubscriptionEvidence.KNOWN_SERVICE, found.evidence)
        assertEquals("INR|openaichatgptsubscr", found.key)
        assertEquals(SubscriptionPeriod.MONTHLY, found.period)
    }

    @Test
    fun serviceNamesAreReadOutOfRunTogetherText() {
        assertEquals("Claude", SubscriptionService.tidyName("Anthropicclaudesub"))
        assertEquals("ChatGPT", SubscriptionService.tidyName("Openaichatgptsubscr"))
        assertEquals("OpenCode", SubscriptionService.tidyName("Opencode"))
        // Names a person typed, and names that only look close, stay as they are.
        assertEquals("iCloud+ 50GB", SubscriptionService.tidyName("iCloud+ 50GB"))
        assertEquals("Claudette Bakery", SubscriptionService.tidyName("Claudette Bakery"))
        assertNull(SubscriptionService.find("Notional Traders"))
        assertNull(SubscriptionService.find("Canvas Shoes"))
        assertNull(SubscriptionService.find("Google Play"))
    }

    @Test
    fun unknownMerchantsAndFoodInOtherNeverQualify() {
        val nameless = series("Unknown Merchant", 199.0, "2025-11-20", "2026-11-20", category = "Other")
        assertTrue(SubscriptionDetector.detect(nameless, today).isEmpty())
        val food = series("Zomatolimited", 385.40, "2026-05-20", "2026-11-20", category = "Other")
        assertTrue(SubscriptionDetector.detect(food, today).isEmpty())
    }

    @Test
    fun twoChargesHaveToMatchClosely() {
        fun yearly(second: Double) = listOf(
            charge("Domain Co", 1000.0, "2025-11-20", "Other"), charge("Domain Co", second, "2026-11-20", "Other"),
        )
        assertEquals(1, SubscriptionDetector.detect(yearly(1005.0), today).size)
        assertTrue(SubscriptionDetector.detect(yearly(1040.0), today).isEmpty())
    }

    @Test
    fun periodIdsRoundTrip() {
        SubscriptionPeriod.entries.forEach { assertEquals(it, SubscriptionPeriod.fromId(it.id)) }
        assertNull(SubscriptionPeriod.fromId("fortnightly"))
    }
}
