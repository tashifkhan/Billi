package sh.taf.billi.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import sh.taf.billi.ui.debts.split.BillItem
import sh.taf.billi.ui.debts.split.SplitMode
import sh.taf.billi.ui.debts.split.SplitPerson
import sh.taf.billi.ui.debts.split.SplitPlan
import sh.taf.billi.ui.debts.split.computeBill

class SplitReceiptTest {
    private val radhika = SplitPerson(1, "Radhika")
    private val omar = SplitPerson(2, "Omar ")

    @Test
    fun equalSplitIPaidListsEveryoneAndAsksToBePaidBack() {
        val plan = SplitPlan(people = listOf(radhika, omar))
        val receipt = splitReceipt("Dinner", "2026-11-28T20:15:00", "₹", 2400.0, plan, plan.computeBill(2400.0, null))

        assertEquals("Split equally", receipt.method)
        assertEquals(listOf("Radhika", "Omar", "Me"), receipt.shares.map { it.name })
        assertEquals(listOf(800.0, 800.0, 800.0), receipt.shares.map { it.amount })
        assertEquals(listOf("Radhika", "Omar"), receipt.owing.map { it.name })
        assertTrue(receipt.dateLabel.contains("28 Nov 2026"))
        val text = receipt.toText()
        assertTrue(text, text.startsWith("Dinner · "))
        assertTrue(text, text.contains("paid by me"))
        assertTrue(text, text.contains("Please pay me back."))
    }

    @Test
    fun itemisedBillShowsItemsWhoHadThemAndTheTax() {
        val plan = SplitPlan(
            people = listOf(radhika, omar),
            mode = SplitMode.ITEMS,
            items = listOf(
                BillItem("Pizza", "1000", setOf(radhika.key, SplitPlan.ME_KEY)),
                BillItem("Drinks", "500", setOf(omar.key)),
                BillItem("", "0", emptySet())
            )
        )
        val receipt = splitReceipt("", "2026-11-28", "₹", 1650.0, plan, plan.computeBill(1650.0, null))

        assertEquals("Split bill", receipt.title)
        assertEquals(listOf("Pizza", "Drinks"), receipt.items.map { it.name })
        assertEquals(listOf("Radhika", "Me"), receipt.items[0].sharedBy)
        assertEquals(150.0, receipt.charges, 0.001)
        assertEquals(listOf(550.0, 550.0, 550.0), receipt.shares.map { it.amount })
    }

    @Test
    fun billAFriendPaidAsksEveryoneToPayThem() {
        val plan = SplitPlan(people = listOf(radhika, omar))
        val receipt = splitReceipt("Cab", "2026-11-28", "₹", 300.0, plan, plan.computeBill(300.0, omar), payer = omar)

        assertEquals("Omar", receipt.paidBy)
        assertEquals(listOf("Radhika", "Me"), receipt.owing.map { it.name })
        assertTrue(receipt.toText().contains("Please pay Omar back."))
    }
}
