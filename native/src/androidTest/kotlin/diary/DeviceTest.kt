package diary

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.room.Room
import org.json.JSONObject
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.*
import org.junit.Assert.assertEquals

class MigrationTest {
    @Test fun preservesLedger() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val ctx = inst.targetContext
        val name = "test-${System.nanoTime()}.db"
        val raw = inst.context.assets.open("diary.DiaryDb/1.json").bufferedReader().use { it.readText() }
        val tables = JSONObject(raw).getJSONObject("database").getJSONArray("entities")
        ctx.openOrCreateDatabase(name,0,null).use { db ->
            for (i in 0 until tables.length()) {
                val table = tables.getJSONObject(i)
                fun execute(query: String) = db.execSQL(query.replace("\${TABLE_NAME}",table.getString("tableName")))
                execute(table.getString("createSql"))
                val indices = table.optJSONArray("indices") ?: continue
                for (j in 0 until indices.length()) execute(indices.getJSONObject(j).getString("createSql"))
            }
            db.execSQL("INSERT INTO Expense VALUES('old','2024-02-29','Food','',10,'Cash','চা',1,1)")
            db.version = 1
        }
        val db = Room.databaseBuilder(ctx,DiaryDb::class.java,name).build()
        try {
            assertEquals("চা",db.ledger().find("old")?.note)
            assertEquals(10L,db.ledger().find("old")?.paise)
            assertEquals(2,db.openHelper.readableDatabase.version)
        } finally { db.close() }
    }
}

class DeviceTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    @Test fun durableEntry() {
        fun waitFor(text: String) = rule.waitUntil(30000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        waitFor("Food")
        rule.onNodeWithText("Food").performTouchInput { doubleClick() }
        waitFor("Lunch")
        for (title in listOf("Lunch","Done","2","5","0","Saving","Save ₹250")) {
            rule.onNodeWithText(title).performScrollTo().performClick()
        }
        waitFor("Save ₹0")
        rule.activityRule.scenario.recreate()
        waitFor("Summary")
        rule.onNodeWithText("Summary").performScrollTo().performClick()
        waitFor("Food › Lunch")
    }
}
