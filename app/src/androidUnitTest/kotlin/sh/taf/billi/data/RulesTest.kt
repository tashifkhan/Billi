package sh.taf.billi.data

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import sh.taf.billi.backup.BackupArchive
import sh.taf.billi.ingest.IngestFixture
import sh.taf.billi.statement.ExtractedTransaction
import sh.taf.billi.statement.StatementImportUseCase
import sh.taf.billi.sync.SyncEngine
import sh.taf.billi.testing.exec
import sh.taf.billi.testing.inMemoryDatabase
import sh.taf.billi.testing.long
import sh.taf.billi.testing.sql
import sh.taf.billi.ui.components.MerchantIcons

/** Smart rules: matching, imports, saved payments that only change on request, icons, sync and old rules. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RulesTest {

    private val fixture = IngestFixture(inMemoryDatabase())
    private val db = fixture.db
    private val rules = fixture.categories.rules
    private val at = System.currentTimeMillis() - 86_400_000L
    private var sent = 0

    @After
    fun tearDown() = db.close()

    private fun rule(
        merchant: String? = null, match: MerchantMatch = MerchantMatch.IS, amount: Double? = null, name: String? = null,
        category: String? = null, icon: String? = null, message: String? = null, subscription: RuleSubscription? = null
    ) = Rule(
        merchantMatch = match.id, merchantText = merchant, amountMin = amount, amountMax = amount, messageText = message,
        setName = name, setCategoryName = category, setCategoryType = category?.let { "expense" }, setIcon = icon,
        subscription = subscription?.id, createdAt = "", updatedAt = ""
    )

    /** An SBI Card purchase, through the real parser. */
    private suspend fun spend(merchant: String, amount: String, minutes: Int = ++sent * 30): Transaction {
        val body = "Rs.$amount spent on your SBI Credit Card ending with 1234 at $merchant on 05/11/26."
        val result = fixture.ingestor.processSms("JD-SBICRD-S", body, at + minutes * 60_000L)
        assertEquals(result.detail, sh.taf.billi.ingest.IngestResult.Outcome.SAVED, result.outcome)
        return tx(result.transactionId!!.toInt())
    }

    private suspend fun tx(id: Int) = db.transactionDao().getRawTransactionById(id)!!
    private suspend fun categoryOf(t: Transaction) = db.categoryDao().getCategoryById(t.categoryId)!!.name
    private suspend fun apply(vararg ids: Int) = rules.applyToPast(ids.toList(), fixture.categories::findOrCreateCategory)

    @Test
    fun oneMerchantSplitsByAmount() = runBlocking {
        rules.save(rule("Google Play", amount = 49.0, name = "Snapchat+", category = "Subscriptions"))
        val plan = spend("GOOGLE PLAY", "49.00")
        val game = spend("GOOGLE PLAY", "160.00")
        assertEquals("Snapchat+", plan.merchantName)
        assertEquals("Google Play", plan.rawMerchant)
        assertEquals("Subscriptions", categoryOf(plan))
        assertEquals("Google Play", game.merchantName)
    }

    @Test
    fun theHigherRuleWinsAndACategoryRuleSeesTheNewName() {
        val broad = rule("swiggy", MerchantMatch.CONTAINS, name = "Swiggy").copy(id = 1)
        val narrow = rule("SWIGGY INSTAMART", name = "Instamart").copy(id = 2)
        val sorted = rule("Instamart", category = "Groceries").copy(id = 3)
        val input = RuleInput("Swiggy Instamart", "expense")
        assertEquals("Swiggy", RuleEngine.evaluate(listOf(broad, narrow, sorted), input).name?.setName)
        val outcome = RuleEngine.evaluate(listOf(narrow, broad, sorted), input)
        assertEquals("Instamart", outcome.name?.setName)
        assertEquals("Groceries", outcome.category?.setCategoryName)
        // Off, of the other type, or with nothing known about the amount: no match.
        assertNull(RuleEngine.evaluate(listOf(narrow.copy(enabled = false)), input).name)
        assertNull(RuleEngine.evaluate(listOf(sorted), RuleInput("Instamart", "income")).category)
        assertNull(RuleEngine.evaluate(listOf(rule("Swiggy Instamart", amount = 5.0, name = "X")), input).name)
        // A rule with no condition never matches everything.
        assertNull(RuleEngine.evaluate(listOf(rule(name = "X")), input).name)
    }

    @Test
    fun wordsInTheMessageCanNameAPayment() = runBlocking {
        rules.save(rule(message = "ending with 1234", category = "Travel"))
        assertEquals("Travel", categoryOf(spend("SOMEWHERE", "10.00")))
    }

    @Test
    fun savingARuleChangesNoSavedPayment() = runBlocking {
        val old = spend("ACME STORES", "100.00")
        val id = rules.save(rule("Acme Stores", name = "Acme", category = "Shopping"))
        assertEquals(old, tx(old.id))
        val effect = rules.pastEffectOf(listOf(id))
        assertEquals(1, effect.matches)
        assertEquals("Acme", effect.changes.single().name)
        assertEquals(old, tx(old.id))

        assertEquals(1, apply(id))
        assertEquals("Acme", tx(old.id).merchantName)
        assertTrue(rules.pastEffectOf(listOf(id)).changes.isEmpty())
    }

    @Test
    fun handEditsSurvive() = runBlocking {
        val mine = spend("ACME STORES", "100.00")
        db.transactionDao().updateTransaction(mine.copy(merchantName = "Birthday gift").markEdits(mine))
        val other = spend("ACME STORES", "200.00")
        val id = rules.save(rule("Acme Stores", name = "Acme", category = "Shopping"))
        val effect = rules.pastEffectOf(listOf(id))
        assertEquals(1, effect.keptByHand)
        apply(id)
        assertEquals("Birthday gift", tx(mine.id).merchantName)
        // Only the name was set by hand, so the category still follows the rule.
        assertEquals("Shopping", categoryOf(tx(mine.id)))
        assertEquals("Acme", tx(other.id).merchantName)
    }

    @Test
    fun aRenameTakesTheConfirmedPlanAlong() = runBlocking {
        val charge = spend("GYMCO", "500.00")
        val old = SubscriptionDetector.key("INR", charge.merchantName!!)
        db.subscriptionDao().insert(SubscriptionOverride(old, "confirmed", period = "annual", updatedAt = "u"))
        val id = rules.save(rule("Gymco", name = "Gym"))
        apply(id)
        assertNull(db.subscriptionDao().getOverride(old))
        assertEquals("annual", db.subscriptionDao().getOverride("INR|gym")!!.period)

        // Splitting off some of a merchant's payments leaves its plan where it is.
        spend("CLUB", "10.00"); spend("CLUB", "20.00")
        db.subscriptionDao().insert(SubscriptionOverride("INR|club", "confirmed", updatedAt = "u"))
        apply(rules.save(rule("Club", amount = 20.0, name = "Club Cafe")))
        assertNotNull(db.subscriptionDao().getOverride("INR|club"))
        assertNull(db.subscriptionDao().getOverride("INR|clubcafe"))
    }

    @Test
    fun aRuleCanTrackOrHideASubscription() = runBlocking {
        rules.save(rule("Google Play", amount = 49.0, name = "Snapchat+", subscription = RuleSubscription.TRACK))
        spend("GOOGLE PLAY", "49.00")
        assertEquals("confirmed", db.subscriptionDao().getOverride("INR|snapchat")!!.status)

        spend("NEWSPAPER", "60.00")
        rules.decideSubscriptions(rules.save(rule("Newspaper", subscription = RuleSubscription.IGNORE)))
        assertEquals("dismissed", db.subscriptionDao().getOverride("INR|newspaper")!!.status)
    }

    @Test
    fun anIconBelongsToTheNameItWasSetFor() = runBlocking {
        rules.save(rule("Google Play", amount = 49.0, name = "Snapchat+"))
        rules.saveIcon("Snapchat+", IconRef.Brand("snapchat"))
        // It went on the rule that gives the name, not a second one.
        assertEquals(1, rules.rules.first().size)
        rules.saveIcon("Corner Shop", null, byteArrayOf(1, 2, 3))
        val icons = MerchantIcons(rules.rules.first(), rules.images.first())
        assertEquals(IconRef.Brand("snapchat"), icons.find("snapchat+"))
        assertNull(icons.find("Google Play"))
        assertTrue(icons.find("Corner Shop") is IconRef.Image)

        // Replacing and resetting leave no picture behind, and no empty rule.
        rules.saveIcon("Corner Shop", null, byteArrayOf(4))
        assertEquals(1, rules.images.first().size)
        rules.saveIcon("Corner Shop", null)
        assertTrue(rules.images.first().isEmpty())
        assertEquals(1, rules.rules.first().size)
    }

    @Test
    fun anIconForSomeOfAMerchantsPaymentsNeedsAName() {
        assertTrue(rule("Google Play", amount = 49.0, icon = "brand:snapchat").needsNewName)
        assertFalse(rule("Google Play", amount = 49.0, name = "Snapchat+", icon = "brand:snapchat").needsNewName)
        assertFalse(rule("Google Play", icon = "brand:google").needsNewName)
    }

    @Test
    fun statementRowsUseTheAccountRulesToo() = runBlocking {
        val useCase = StatementImportUseCase(fixture.accounts, fixture.categories, fixture.transactions)
        rules.save(rule("ACME", name = "Acme Card").copy(accountId = 1))
        val row = ExtractedTransaction("2026-11-05", 10.0, "expense", "ACME", categoryName = "Shopping", rawMerchant = "ACME")
        useCase.commit(listOf(row), 1)
        useCase.commit(listOf(row), 2)
        val names = db.transactionDao().getAllTransactions().first().associate { it.accountId to it.merchantName }
        assertEquals(mapOf(1 to "Acme Card", 2 to "ACME"), names)
    }

    @Test
    fun rulesAndPicturesSyncAndBackUp() = runBlocking {
        val account = db.sql { it.long("SELECT id FROM accounts WHERE name = 'Cash'") }!!.toInt()
        rules.save(rule("Acme", name = "Acme Inc").copy(accountId = account), byteArrayOf(9, 8, 7))
        val other = inMemoryDatabase()
        val export = db.sql { SyncEngine.export(it, SyncEngine.Header("phone", "Phone", 1, true, 1)) }
        other.sql { SyncEngine.apply(it, export.payload) }
        val there = sh.taf.billi.data.repository.RuleRepository(other)
        assertEquals("Acme Inc", there.rules.first().single().setName)
        assertEquals(rules.images.first().single().data, there.images.first().single().data)
        other.close()

        val snapshot = BackupArchive.parse(db.sql { BackupArchive.export(it, "test") })
        rules.delete(rules.rules.first().single().id)
        db.sql { BackupArchive.restore(it, snapshot) }
        assertEquals("Acme Inc", rules.rules.first().single().setName)
        assertEquals(1, rules.images.first().size)
    }

    @Test
    fun aRuleGoesWithItsAccount() = runBlocking {
        db.exec("INSERT INTO accounts (id, name, type, openingBalance, currentBalance, icon, color) VALUES (9, 'Old', 'Wallet', 0, 0, 'w', '#fff')")
        rules.save(rule("Acme", name = "X").copy(accountId = 9))
        db.exec("DELETE FROM accounts WHERE id = 9")
        // Left behind without its account it would fit every account.
        assertTrue(rules.rules.first().isEmpty())
    }

    @Test
    fun oldRulesAreCopiedOnceAndStayDeleted() = runBlocking {
        db.exec("INSERT INTO merchant_renames (rawName, displayName, createdAt, updatedAt) VALUES ('SWIGGY LTD', 'Swiggy', 'c', 'u')")
        db.exec("INSERT INTO merchant_mappings (merchantName, categoryName, categoryType, createdAt, updatedAt) VALUES ('Swiggy', 'Groceries', 'expense', 'c', 'u')")
        db.sql { importLegacyRules(it) }
        db.sql { importLegacyRules(it) }
        assertEquals(2, rules.rules.first().size)
        val food = spend("SWIGGY LTD", "250.00")
        assertEquals("Swiggy", food.merchantName)
        assertEquals("Groceries", categoryOf(food))

        rules.delete(rules.rules.first().first { it.setName != null }.id)
        db.sql { importLegacyRules(it) }
        assertEquals(1, rules.rules.first().size)
        assertEquals(0L, db.long("SELECT COUNT(*) FROM merchant_renames"))
    }

    @Test
    fun aRenamedCategoryKeepsItsRules() = runBlocking {
        rules.save(rule("Acme", category = "Shopping"))
        val shopping = db.categoryDao().getCategoryByName("Shopping", "expense")!!
        fixture.categories.updateCategory(shopping.copy(name = "Buying"))
        assertEquals("Buying", categoryOf(spend("ACME", "10.00")))
    }

    @Test
    fun orderCanChange() = runBlocking {
        val a = rules.save(rule("A", name = "1"))
        val b = rules.save(rule("B", name = "2"))
        assertEquals(listOf(b, a), rules.rules.first().map { it.id })
        rules.reorder(listOf(a, b))
        assertEquals(listOf(a, b), rules.rules.first().map { it.id })
    }
}
