package sh.taf.billi.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import sh.taf.billi.data.Account
import sh.taf.billi.data.TransactionWithDetails

class AccountStatementTest {
    private val account = Account(7, "Bank / Savings", "Bank Account", 0.0, 410.0, "", "")

    private fun row(id: Int, day: String, type: String = "expense") = TransactionWithDetails(
        id = id, amount = 12.5, type = type, categoryId = 1, accountId = account.id,
        note = "", transactionDate = day + "T23:59:59", createdAt = "", updatedAt = "",
        attachmentPath = null, tags = "", merchantName = null, bankName = null,
        smsBody = null, smsSender = null, accountNumber = null, balanceAfter = null,
        transactionHash = null, source = "manual", currency = "INR", reference = null,
        isDeleted = false, categoryName = "Food", categoryIcon = "", categoryColor = "",
        accountName = account.name, accountIcon = "", accountColor = ""
    )

    @Test
    fun isolatesByIdEvenForSameNameAndExcludesDeletedRows() {
        val rows = mutableListOf(
            row(1, "2026-11-01").copy(accountId = 8),
            row(2, "2026-11-02").copy(isDeleted = true),
            row(3, "2026-11-03")
        )
        val statement = AccountStatement(account, rows, "₹")
        rows.clear()
        assertEquals(listOf(3), statement.rows.map { it.id })
        assertTrue('/' !in statement.fileName)
        assertEquals(12.5, statement.expenses, 0.001)
        assertEquals(0.0, statement.income, 0.001)
    }

    @Test
    fun includesBothBoundaryDaysAndOrdersEqualTimesById() {
        val rows = listOf(
            row(4, "2026-11-30"), row(2, "2026-11-01"), row(1, "2026-11-01", "income"),
            row(5, "2026-12-01"), row(3, "2026-10-31")
        )
        val statement = AccountStatement(account, rows, "₹", "2026-11-01", "2026-11-30")
        assertEquals(listOf(1, 2, 4), statement.rows.map { it.id })
        assertEquals(25.0, statement.expenses, 0.001)
        assertEquals(12.5, statement.income, 0.001)
        assertTrue(AccountStatement(account, rows, "₹", "2026-11-10", "2026-11-10").rows.isEmpty())
    }
}
