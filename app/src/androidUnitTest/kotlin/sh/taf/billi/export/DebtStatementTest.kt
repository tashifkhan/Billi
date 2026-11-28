package sh.taf.billi.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import sh.taf.billi.data.DebtEntry

class DebtStatementTest {
    private fun entry(id: Int, amount: Double, date: String, note: String = "") =
        DebtEntry(id = id, personId = 1, amount = amount, note = note, entryDate = date, createdAt = date)

    @Test
    fun historyIsOldestFirstWithRunningBalance() {
        val statement = debtStatement(
            " Omar ",
            "₹",
            listOf(
                entry(3, -500.0, "2026-11-20T10:00:00", "UPI"),
                entry(1, 2000.0, "2026-11-02T09:00:00", "Concert tickets"),
                entry(2, 1200.0, "2026-11-10T21:00:00")
            )
        )

        assertEquals("Omar", statement.name)
        assertEquals(listOf("Concert tickets", "Lent", "UPI"), statement.lines.map { it.label })
        assertEquals(listOf(2000.0, 3200.0, 2700.0), statement.lines.map { it.balanceAfter })
        assertEquals(2700.0, statement.balance, 0.001)
        assertEquals(3200.0, statement.lent, 0.001)
        assertEquals(500.0, statement.paidBack, 0.001)
        assertEquals("Omar owes me", statement.headline)
        assertEquals("2 Nov 2026", statement.sinceLabel)
        val text = statement.toText()
        assertTrue(text, text.contains("Please pay me back"))
        assertTrue(text, text.contains("UPI  −"))
    }

    @Test
    fun iOweAndSettledReadRight() {
        val owe = debtStatement("Sanat", "₹", listOf(entry(1, -1200.0, "2026-11-09")))
        assertEquals("I owe Sanat", owe.headline)
        assertEquals("Paid back", owe.lines.single().label)

        val settled = debtStatement("Yash", "₹", listOf(entry(1, 400.0, "2026-11-01"), entry(2, -400.0, "2026-11-03")))
        assertTrue(settled.settled)
        assertEquals("All settled", settled.headline)

        val empty = debtStatement("New", "₹", emptyList())
        assertNull(empty.sinceLabel)
        assertTrue(empty.settled)
    }
}
