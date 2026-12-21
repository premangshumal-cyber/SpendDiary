package diary

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.*
import org.junit.Assert.assertEquals

class MigrationTest {
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(),DiaryDb::class.java)
    @Test fun preservesLedger() {
        helper.createDatabase("old-test.db",1).apply {
            execSQL("INSERT INTO Expense VALUES('old','2024-02-29','Food','',10,'Cash','চা',1,1)")
            close()
        }
        helper.runMigrationsAndValidate("old-test.db",2,true).apply {
            query("SELECT note,paise FROM Expense WHERE id='old'").use {
                check(it.moveToFirst())
                assertEquals("চা",it.getString(0))
                assertEquals(10L,it.getLong(1))
            }
            close()
        }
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
