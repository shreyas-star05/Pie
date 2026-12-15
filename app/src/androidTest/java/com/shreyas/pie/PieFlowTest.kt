package com.shreyas.pie

import android.content.Intent
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import com.shreyas.pie.core.Kind
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runners.MethodSorters
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate

/**
 * Walks every flow on an emulator against apps-script/test/server.js on the computer running the emulator
 * (10.0.2.2): the REAL Sheet script on in-memory Sheets. Each test runs in a fresh app process, in order,
 * so the phone's file carries over from one to the next like on a real phone.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class PieFlowTest {
    @get:Rule(order = 1) val rule = createAndroidComposeRule<MainActivity>()
    private val inst get() = InstrumentationRegistry.getInstrumentation()

    @get:Rule(order = 2) val onFail = object : TestWatcher() {
        override fun failed(e: Throwable?, d: Description) { runCatching { shot("fail-" + d.methodName) } }
    }

    @Before
    fun useLocalSheet() {
        HttpBackend.allowHttp = true
        HttpBackend.forceOffline = false
    }

    // ------------------------------------------------------------------ helpers

    private val vm get() = rule.activity.vm
    private fun settle(ms: Long = 400) { rule.waitForIdle(); Thread.sleep(ms); rule.waitForIdle() }
    private fun tag(t: String) = rule.onNodeWithTag(t)
    private fun has(t: String) = rule.onAllNodesWithTag(t).fetchSemanticsNodes().isNotEmpty()
    private fun seesText(t: String) = rule.onAllNodesWithText(t, substring = true).fetchSemanticsNodes().isNotEmpty()
    private fun waitTag(t: String, ms: Long = 20_000) = rule.waitUntil(ms) { has(t) }
    private fun waitText(t: String, ms: Long = 20_000) = rule.waitUntil(ms) { seesText(t) }

    /** Presses through the click action: immune to layout moving while the keyboard closes. */
    private fun press(t: String) {
        waitTag(t)
        runCatching { tag(t).performScrollTo() }
        settle(150)
        tag(t).performSemanticsAction(SemanticsActions.OnClick)
        settle(250)
    }

    private fun keys(s: String) = s.forEach { c ->
        press(if (c == '-') "key:-" else "key:$c")
    }

    private fun type(t: String, text: String) {
        waitTag(t)
        tag(t).performTextClearance()
        tag(t).performTextInput(text)
        settle(200)
    }

    private fun shot(name: String) {
        settle(600)
        val bmp = inst.uiAutomation.takeScreenshot() ?: return
        val dir = File(inst.targetContext.getExternalFilesDir(null), "shots").apply { mkdirs() }
        FileOutputStream(File(dir, "$name.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun waitSynced(ms: Long = 40_000) {
        settle()
        rule.waitUntil(ms) { vm.data.value.pending.isEmpty() && !vm.repo.syncing.value && vm.data.value.lastSyncAt > 0 }
        settle()
    }

    private fun http(path: String, body: String? = null): String {
        val c = URL(HOST + path).openConnection() as HttpURLConnection
        if (body != null) {
            c.requestMethod = "POST"
            c.doOutput = true
            c.outputStream.use { it.write(body.toByteArray()) }
        }
        return c.inputStream.bufferedReader().use { it.readText() }.also { c.disconnect() }
    }

    private fun sheet() = JSONObject(http("/debug/sheet"))
    private fun tab(name: String): List<JSONObject> =
        sheet().getJSONObject("tabs").optJSONArray(name)?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } } ?: emptyList()

    /** Nobody using Pie ever sees anything about a Sheet. */
    private fun noSheetWords() {
        settle(200)
        val hits = rule.onAllNodesWithText("sheet", substring = true, ignoreCase = true).fetchSemanticsNodes()
        assertTrue("the word Sheet is on screen", hits.isEmpty())
    }

    private fun listTo(rowTag: String) {
        runCatching { tag("historyList").performScrollToNode(hasTestTag(rowTag)) }
        settle(200)
    }

    // ------------------------------------------------------------------ flows

    @Test
    fun a_firstRunIsJustEmailAndPassword() {
        http("/debug/reset", "{}")
        waitTag("email")
        assertFalse("no link to type", has("link"))
        noSheetWords()
        shot("01-sign-in")
        type("email", "shreyas")
        type("password", "012345")
        press("continue")
        waitText("Type your full email address")
        type("email", "Shreyas@Gmail.com ")
        shot("02-typed")
        press("continue")
        waitTag("createYes")
        tag("create:text").assertTextContains("Make a Pie account for shreyas@gmail.com?", substring = true)
        noSheetWords()
        shot("03-new-to-pie")
        press("createYes")
        waitTag("keypad", 30_000)
        waitSynced()
        val people = tab("People")
        assertEquals(1, people.size)
        assertEquals(ME, people[0].getString("Email"))
        assertTrue("password is stored scrambled, never readable", people[0].getString("Password").startsWith("pie1$") && !people[0].getString("Password").contains("012345"))
        assertEquals(ME, vm.data.value.email)
        tag("hello").assertTextEquals("Hi, Shreyas")
        noSheetWords()
        shot("04-add-screen")
    }

    @Test
    fun b_expenseShowsWordsAndReadsBackBeforeSaving() {
        waitTag("keypad")
        keys("1250")
        tag("amount").assertTextEquals("₹1,250")
        tag("amountWords").assertTextEquals("One thousand two hundred fifty rupees")
        tag("save").assertTextContains("Pick a category")
        press("cat:Groceries")
        press("pay:UPI")
        tag("save").assertTextContains("Save ₹1,250 · Groceries · UPI")
        shot("05-ready-to-save")
        press("save")
        waitText("Saved ₹1,250")
        shot("06-saved")
        waitSynced()
        val rows = tab(ME)
        assertEquals(1, rows.size)
        assertEquals(1250.0, rows[0].getDouble("Amount"), 0.001)
        assertEquals("Groceries", rows[0].getString("Category"))
        assertEquals("UPI", rows[0].getString("Paid via"))
        assertEquals("Expense", rows[0].getString("Type"))
        assertEquals(ME, rows[0].getString("Person"))
        tag("amount").assertTextEquals("₹0")
        tag("todayLine").assertTextEquals("Today: spent ₹1,250 · 1 entry")
    }

    @Test
    fun c_calculatorAndABigIncomeGetsASecondLook() {
        waitTag("keypad")
        keys("120+45")
        tag("amountExpr").assertTextEquals("120 + 45")
        tag("amount").assertTextEquals("= ₹165")
        press("cat:Milk")
        press("pay:Cash")
        press("save")
        waitText("Saved ₹165")
        press("kind:Income")
        keys("50000")
        press("cat:Salary")
        tag("save").assertTextContains("Save ₹50,000 · Salary · Bank")
        press("save")
        waitTag("bigYes")
        tag("big:text").assertTextContains("Fifty thousand rupees", substring = true)
        shot("07-big-amount-check")
        press("bigYes")
        waitSynced()
        val rows = tab(ME)
        assertEquals(3, rows.size)
        val salary = rows.single { it.getString("Category") == "Salary" }
        assertEquals("Income", salary.getString("Type"))
        assertEquals(50000.0, salary.getDouble("Amount"), 0.001)
        assertEquals("Bank", salary.getString("Paid via"))
        assertEquals(165.0, rows.single { it.getString("Category") == "Milk" }.getDouble("Amount"), 0.001)
        press("kind:Expense")
    }

    @Test
    fun d_aDoubleTapIsCaught() {
        waitTag("keypad")
        keys("250")
        press("cat:Groceries")
        press("save")
        waitText("Saved ₹250")
        keys("250")
        press("cat:Groceries")
        press("save")
        waitTag("twinYes")
        shot("08-double-tap-check")
        press("twinNo")
        tag("amount").assertTextEquals("₹250")
        press("key:clear")
        tag("amount").assertTextEquals("₹0")
        waitSynced()
        assertEquals(4, tab(ME).size)
    }

    @Test
    fun e_historyTotalsEditAndDelete() {
        waitTag("keypad")
        waitSynced()
        press("nav:history")
        waitTag("historyList")
        noSheetWords()
        tag("totalSpent").assertTextEquals("₹1,665")
        tag("totalReceived").assertTextEquals("₹50,000")
        tag("totalLeft").assertTextEquals("₹48,335")
        shot("09-history")

        val big = vm.data.value.entries.first { it.paise == 125000L }.id
        listTo("row:$big")
        press("row:$big")
        waitTag("delete")
        tag("amount").assertTextEquals("₹1,250")
        press("key:clear")
        keys("1300")
        tag("save").assertTextContains("Save changes · ₹1,300 · Groceries · UPI")
        shot("10-edit")
        press("save")
        waitText("Changes saved")
        waitSynced()
        assertEquals(1300.0, tab(ME).single { it.getString("ID") == big }.getDouble("Amount"), 0.001)

        val milk = vm.data.value.entries.first { it.category == "Milk" }.id
        listTo("row:$milk")
        press("row:$milk")
        press("delete")
        waitTag("deleteYes")
        shot("11-delete-check")
        press("deleteYes")
        waitText("Deleted ₹165")
        waitSynced()
        assertTrue(tab(ME).none { it.getString("ID") == milk })
        tag("totalSpent").assertTextEquals("₹1,550")
    }

    @Test
    fun f_offlineEntriesWaitOnThePhoneThenGoUp() {
        waitTag("keypad")
        waitSynced()
        HttpBackend.forceOffline = true
        keys("99")
        press("cat:Fuel")
        press("save")
        waitText("Saved ₹99")
        rule.waitUntil(20_000) { !vm.repo.syncing.value && vm.data.value.lastError != null }
        assertEquals(1, vm.data.value.pending.size)
        tag("sync").assertTextEquals("⏳ 1 to upload")
        shot("12-offline-saved-on-phone")
        val fuel = vm.data.value.pending.single().id
        press("nav:history")
        listTo("row:$fuel")
        // the mark sits inside the row, which reads as one item, so look in the unmerged tree
        rule.waitUntil(20_000) { rule.onAllNodesWithTag("pending:$fuel", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        shot("13-offline-history")
        assertTrue(tab(ME).none { it.getString("ID") == fuel })
        HttpBackend.forceOffline = false
        press("refresh")
        waitSynced()
        assertEquals(99.0, tab(ME).single { it.getString("ID") == fuel }.getDouble("Amount"), 0.001)
    }

    @Test
    fun g_theSheetIsTheTruthAndAChangedPasswordAsksAgain() {
        waitTag("keypad")
        waitSynced()
        val fuel = vm.data.value.entries.first { it.category == "Fuel" }.id
        http("/debug/cell", JSONObject(mapOf("tab" to ME, "id" to fuel, "column" to "Amount", "value" to 109)).toString())
        val row = JSONArray(listOf(LocalDate.now().toString(), "", "Expense", 40, "Tea", "Cash", "typed by the owner"))
        http("/debug/row", JSONObject().put("tab", ME).put("values", row).toString())
        press("nav:history")
        press("refresh")
        waitSynced()
        rule.waitUntil(10_000) { vm.data.value.entries.any { it.category == "Tea" } }
        assertEquals(10900L, vm.data.value.entries.first { it.id == fuel }.paise)
        assertEquals(4000L, vm.data.value.entries.first { it.category == "Tea" }.paise)
        shot("14-sheet-edits-show-up")

        http("/debug/password", JSONObject(mapOf("email" to ME, "password" to "4321")).toString())
        press("refresh")
        waitTag("reloginOpen")
        noSheetWords()
        shot("15-password-changed")
        press("reloginOpen")
        waitTag("reloginEmail")
        noSheetWords()
        type("reloginPassword", "1111")
        press("reloginGo")
        waitTag("reloginError")
        type("reloginPassword", "4321")
        press("reloginGo")
        rule.waitUntil(20_000) { !vm.data.value.needsLogin }
        waitSynced()
        assertEquals("4321", vm.data.value.password)
        assertFalse(has("reloginOpen"))
    }

    @Test
    fun h_aSecondPersonGetsTheirOwnTabAndShreyasComesBack() {
        waitTag("keypad")
        press("nav:settings")
        waitTag("logout")
        tag("me").assertTextEquals(ME)
        noSheetWords()
        shot("16-settings")
        press("logout")
        waitTag("logoutYes")
        noSheetWords()
        press("logoutYes")
        waitTag("email")
        type("email", "dilip@gmail.com")
        type("password", "baba12")
        press("continue")
        waitTag("createYes")
        press("createYes")
        waitTag("keypad", 30_000)
        waitSynced()
        keys("500")
        press("cat:Medical")
        press("pay:Cash")
        press("save")
        waitText("Saved ₹500")
        waitSynced()
        val s = sheet()
        val order = s.getJSONArray("order").let { a -> (0 until a.length()).map { a.getString(it) } }
        assertEquals(listOf("People", "All", ME, "dilip@gmail.com"), order)
        assertEquals(1, tab("dilip@gmail.com").size)
        assertEquals("dilip@gmail.com", tab("dilip@gmail.com")[0].getString("Person"))
        assertTrue(s.getJSONObject("formulas").getJSONObject("All").getString("2,1").contains("{'shreyas@gmail.com'!A2:J;'dilip@gmail.com'!A2:J}"))

        press("nav:settings")
        press("logout")
        press("logoutYes")
        waitTag("email")
        type("email", "shreyas@gmail.com")
        type("password", "0000")
        press("continue")
        waitText("Wrong password for shreyas@gmail.com")
        shot("17-wrong-password")
        type("password", "4321")
        press("continue")
        waitTag("keypad", 30_000)
        waitSynced()
        assertEquals(tab(ME).size, vm.data.value.entries.size)
        assertTrue(vm.data.value.entries.none { it.category == "Medical" })
        press("nav:history")
        shot("18-shreyas-again")
    }

    @Test
    fun i_shortcutsOpenTheRightScreen() {
        waitTag("keypad")
        val ctx = inst.targetContext
        val ids = ctx.getSystemService(ShortcutManager::class.java).manifestShortcuts.map { it.id }.toSet()
        assertEquals(setOf("add_expense", "add_income", "history"), ids)
        // the same handler runs for a shortcut whether Pie was closed (onCreate) or open (onNewIntent)
        rule.runOnUiThread { rule.activity.handle(Intent(Shortcuts.ADD_INCOME)) }
        rule.waitUntil(10_000) { vm.form.kind == Kind.INCOME }
        shot("19-shortcut-add-income")
        rule.runOnUiThread { rule.activity.handle(Intent(Shortcuts.HISTORY)) }
        waitTag("historyList")
        press("back")
        press("kind:Expense")
    }

    @Test
    fun j_customCategoriesAndRestart() {
        waitTag("keypad")
        assertTrue(vm.data.value.loggedIn)
        assertEquals(ME, vm.data.value.email)
        press("cat:new")
        waitTag("newCat:text")
        type("newCat:text", "Chai")
        press("newCat:ok")
        waitTag("cat:Chai")
        keys("20")
        tag("save").assertTextContains("Save ₹20 · Chai", substring = true)
        press("save")
        waitText("Saved ₹20")
        waitSynced()
        assertTrue(tab(ME).any { it.getString("Category") == "Chai" && it.getDouble("Amount") == 20.0 })
        rule.activityRule.scenario.recreate()
        waitTag("keypad")
        assertTrue(vm.data.value.expenseCats.any { it.name == "Chai" })
        // the reminder stays quiet on a day with entries
        assertTrue(com.shreyas.pie.core.Stats.loggedOn(vm.data.value.entries, LocalDate.now(), java.time.ZoneId.systemDefault()))
        shot("20-custom-category")
    }

    @Test
    fun k_cardBillsAreRemindersOnly() {
        waitTag("keypad")
        assertTrue(vm.data.value.loggedIn)
        val entriesBefore = vm.data.value.entries.size
        press("nav:settings")
        press("openCards")
        waitTag("cards")
        waitTag("noCards")

        // A bill made 10 days ago and due in 2 days.
        val today = LocalDate.now()
        val billDay = today.minusDays(10).dayOfMonth
        val dueDay = today.plusDays(2).dayOfMonth
        press("addCard")
        type("cardForm:name", "Axis MY Zone")
        type("cardForm:bill", billDay.toString())
        type("cardForm:due", dueDay.toString())
        press("cardForm:ok")
        waitTag("card:Axis MY Zone")
        tag("cardState:Axis MY Zone").assertTextContains("In 2 days")
        val card = vm.data.value.cards.single()
        assertEquals(today.plusDays(2), com.shreyas.pie.core.Bills.status(card, emptyList(), today).due)
        // On the due day the morning check would nudge.
        assertEquals(listOf("Axis MY Zone: due today"), BillReminder.linesFor(vm.data.value, today.plusDays(2)))
        shot("21-card-bills")

        // The Add screen shows a quiet line until it's ticked.
        rule.runOnIdle { vm.tab = Tab.ADD }
        waitTag("billBanner")
        shot("22-bill-banner")
        press("billBanner")
        waitTag("cards")

        // Ticking it paid with the amount adds nothing to spending.
        press("cardPaid:Axis MY Zone")
        type("payForm:amount", "12345.50")
        type("payForm:note", "paid in full")
        press("payForm:ok")
        rule.waitUntil(5_000) { vm.data.value.billsPaid.size == 1 }
        assertEquals(1234550L, vm.data.value.billsPaid.single().paise)
        assertEquals("a paid bill is never logged as spending", entriesBefore, vm.data.value.entries.size)
        waitTag("cardUndo:Axis MY Zone")
        tag("cardState:Axis MY Zone").assertTextContains("Paid")
        assertTrue(BillReminder.linesFor(vm.data.value, today.plusDays(2)).isEmpty())
        shot("23-card-paid")
        rule.runOnIdle { vm.tab = Tab.ADD }
        settle()
        assertTrue("no banner once it's paid", !has("billBanner"))

        // It survives a restart, then goes when removed.
        rule.activityRule.scenario.recreate()
        waitTag("keypad")
        assertEquals(1, vm.data.value.cards.size)
        rule.runOnIdle { vm.tab = Tab.CARDS }
        press("cardRemove:Axis MY Zone")
        press("cardRemove:ok")
        waitTag("noCards")
        assertTrue(vm.data.value.cards.isEmpty() && vm.data.value.billsPaid.isEmpty())
        noSheetWords()
    }

    companion object {
        const val HOST = "http://10.0.2.2:8080"
        const val ME = "shreyas@gmail.com"

        // before the rule opens the app, so even its first sync on opening can reach the local Sheet
        init {
            HttpBackend.allowHttp = true
        }
    }
}
