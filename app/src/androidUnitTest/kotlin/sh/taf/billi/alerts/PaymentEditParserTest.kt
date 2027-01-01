package sh.taf.billi.alerts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import sh.taf.billi.data.Account
import sh.taf.billi.data.Category
import java.util.Calendar

class PaymentEditParserTest {
    private fun category(id: Int, name: String, type: String = "expense") =
        Category(id = id, name = name, type = type, icon = "category", color = "#FFFFFF")

    private fun account(id: Int, name: String, bank: String?, last4: String?, type: String = "Bank Account") = Account(
        id = id, name = name, type = type, openingBalance = 0.0, currentBalance = 0.0, icon = "x", color = "#FFFFFF",
        bankName = bank, accountLast4 = last4
    )

    private val food = category(1, "Food & Dining")
    private val groceries = category(2, "Groceries")
    private val bills = category(3, "Bills & Utilities")
    private val other = category(4, "Other")
    private val salary = category(5, "Salary", "income")
    private val otherIncome = category(6, "Other", "income")
    private val canara = account(1, "Canara Bank ····1234", "Canara Bank", "1234")
    private val sbi = account(2, "SBI Savings", "SBI", "9999")
    private val cash = account(3, "Cash", null, null, "Cash")

    /** 1 January 2027, 15:31. */
    private val now = Calendar.getInstance().apply { set(2027, 0, 1, 15, 31, 0) }.timeInMillis

    private fun parse(text: String) = PaymentEditParser(
        listOf(food, groceries, bills, other, salary, otherIncome), listOf(canara, sbi, cash), "expense", now,
        alias = { if (it.equals("grocery", ignoreCase = true)) "Groceries" else it }
    ).parse(text)

    private fun check(vararg cases: Pair<String, PaymentEdit?>) =
        cases.forEach { (text, want) -> assertEquals(text, want, parse(text)) }

    @Test
    fun categories() = check(
        "groceries" to PaymentEdit(category = groceries),
        "Grocery" to PaymentEdit(category = groceries),
        "food" to PaymentEdit(category = food),
        "change it to food" to PaymentEdit(category = food),
        "change category to food" to PaymentEdit(category = food),
        "it was groceries." to PaymentEdit(category = groceries),
        "bills and utilities" to PaymentEdit(category = bills),
        "other" to PaymentEdit(category = other),
        "salary" to PaymentEdit(category = salary),
    )

    @Test
    fun amounts() = check(
        "450" to PaymentEdit(amount = 450.0),
        "₹1,250.50" to PaymentEdit(amount = 1250.5),
        "Rs. 450" to PaymentEdit(amount = 450.0),
        "actually it was 450" to PaymentEdit(amount = 450.0),
        "make it 1,00,000" to PaymentEdit(amount = 100000.0),
        "amount to 99" to PaymentEdit(amount = 99.0),
        "0" to null,
    )

    @Test
    fun accountsAndNames() = check(
        "paid with sbi" to PaymentEdit(account = sbi),
        "canara" to PaymentEdit(account = canara),
        "canara 1234" to PaymentEdit(account = canara),
        "from cash" to PaymentEdit(account = cash),
        "at Chaayos" to PaymentEdit(name = "Chaayos"),
        "rename to Third Wave" to PaymentEdit(name = "Third Wave"),
        "at Barnes and Noble" to PaymentEdit(name = "Barnes and Noble"),
    )

    @Test
    fun dates() = check(
        "yesterday" to PaymentEdit(date = "2026-12-31"),
        "on 30 dec" to PaymentEdit(date = "2026-12-30"),
        "30/12" to PaymentEdit(date = "2026-12-30"),
        "Dec 30, 2026" to PaymentEdit(date = "2026-12-30"),
        "31/02" to null,
        "5 june 2030" to null,
    )

    @Test
    fun severalAtOnce() = check(
        "groceries, 450" to PaymentEdit(category = groceries, amount = 450.0),
        "450,groceries" to PaymentEdit(category = groceries, amount = 450.0),
        "450 groceries" to PaymentEdit(category = groceries, amount = 450.0),
        "groceries 450" to PaymentEdit(category = groceries, amount = 450.0),
        "450 at Chaayos and yesterday" to PaymentEdit(amount = 450.0, name = "Chaayos", date = "2026-12-31"),
        "food and note lunch, then coffee" to PaymentEdit(category = food, note = "lunch, then coffee"),
    )

    @Test
    fun unsureMeansNothing() = check(
        // Each of these is for a model, or for the user to say again.
        "lunch with Ali" to null,
        "not groceries" to null,
        "groceries, food" to null,
        "groceries and something else" to null,
        "1234" to null,
        "at 5pm" to null,
        "at Chaayos 450" to null,
        "half of it" to null,
        "5 star hotel" to null,
        "bank" to null,
        "  " to null,
    )

    @Test
    fun deleting() {
        assertTrue(PaymentEditParser.asksToDelete("delete this"))
        assertTrue(PaymentEditParser.asksToDelete("Remove"))
        assertFalse(PaymentEditParser.asksToDelete("remove the note"))
        assertNull(parse("delete"))
    }
}
