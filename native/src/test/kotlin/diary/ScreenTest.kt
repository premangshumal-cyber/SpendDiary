package diary

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.inspector.WindowInspector
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.lifecycle.ViewModelProvider
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*
import java.io.File
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35], qualifiers="w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreenTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private fun waitLabel(text: String) {
        rule.waitUntil(20000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }
    private fun click(vararg texts: String) {
        for (text in texts) rule.onNodeWithText(text).performScrollTo().performClick()
    }
    private fun picture(name: String,dialog: Boolean = false) {
        rule.waitForIdle()
        val b = rule.runOnIdle {
            val root = if (dialog) WindowInspector.getGlobalWindowViews().last() else rule.activity.window.decorView
            Bitmap.createBitmap(root.width,root.height,Bitmap.Config.ARGB_8888).also { root.draw(Canvas(it)) }
        }
        val dir = File("build/evidence").apply { mkdirs() }
        File(dir,"$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG,100,it) }
    }

    @Test fun accountDismissalKeepsDraft() {
        waitLabel("New expense")
        click("5")
        rule.onNodeWithContentDescription("Diary account").performClick()
        waitLabel("Sign in with Google")
        click("Continue without signing in")
        waitLabel("Save ₹5")
    }

    @Test fun resumeAndSaveOnlyOnce() {
        waitLabel("New expense")
        val model = ViewModelProvider(rule.activity)[DiaryModel::class.java]
        click("7","Food","Double-tap a category to add its type")
        waitLabel("Lunch")
        rule.onNodeWithContentDescription("Or type your own").performTextInput("Tea stall")
        click("Done")
        waitLabel("Food › Tea stall")
        click("Food › Tea stall","Skip, keep just Food","Cash")
        rule.onNodeWithText("Double-tap a category to add its type").assertExists()
        rule.onNodeWithContentDescription("Add a note").performTextInput("Station")
        val scenario = rule.activityRule.scenario
        scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        scenario.recreate()
        waitLabel("Save ₹7")
        rule.onNodeWithText("Station").assertExists()
        rule.runOnIdle {
            val prior = model.state.value
            model.export(null, false)
            model.export(null, true)
            model.read(null)
            Assert.assertEquals(prior, model.state.value)
            model.save()
            model.save()
        }
        waitLabel("Save ₹0")
        click("Summary")
        waitLabel("Food")
        rule.onAllNodesWithText("₹7").assertCountEquals(4)
        click("See all")
        waitLabel("Station")
        rule.onAllNodesWithText("Edit").assertCountEquals(1)
    }

    @Test fun referenceSummary() {
        waitLabel("New expense")
        val model = ViewModelProvider(rule.activity)[DiaryModel::class.java]
        val ctx = rule.activity.application
        kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) {
            DiaryDb.open(ctx).useTestDb { db ->
                val repo = Repository(db)
                repo.restore(repo.preview(javaClass.getResourceAsStream("/summary-v1.json")!!))
            }
        }
        rule.runOnIdle { model.today(LocalDate.of(2026,12,21)) }
        click("Summary")
        waitLabel("₹12,350")
        rule.onNodeWithText("Today · Saving").assertExists()
        rule.onNodeWithText("Yesterday · Credit Card").assertExists()
        picture("summary")
    }

    @Test fun formSheetSummaryHistory() {
        waitLabel("New expense")
        val model = ViewModelProvider(rule.activity)[DiaryModel::class.java]
        rule.runOnIdle { model.today(LocalDate.of(2026,12,21)) }
        click("2","5","0","Food","Saving")
        picture("entry")
        click("Double-tap a category to add its type")
        waitLabel("Lunch")
        click("Lunch")
        picture("types",true)
        click("Done")
        waitLabel("Food › Lunch")
        click("Summary")
        waitLabel("No expenses this month")
        rule.onNodeWithContentDescription("Back").performClick()
        rule.onNodeWithText("Save ₹250").assertExists()
        click("Save ₹250")
        waitLabel("Save ₹0")
        click("Summary")
        waitLabel("Food › Lunch")
        click("See all")
        waitLabel("Edit")
        click("Edit","Travel")
        rule.onNodeWithText("Double-tap a category to add its type").assertExists()
        click("Save ₹250")
        waitLabel("Delete")
        click("Delete","Cancel","Delete","Delete expense")
        waitLabel("No expenses this month")
    }

    @Test fun privateReportsAndPolicy() {
        waitLabel("New expense")
        click("9","Travel","Cash","Save ₹9")
        waitLabel("Save ₹0")
        click("Summary")
        waitLabel("₹9")
        rule.onNodeWithContentDescription("Privacy and security").performClick()
        waitLabel("Hide amounts in reports")
        click("Hide amounts in reports","Block screenshots and recording")
        val secure = android.view.WindowManager.LayoutParams.FLAG_SECURE
        rule.runOnIdle { Assert.assertTrue(rule.activity.window.attributes.flags and secure != 0) }
        click("Privacy policy")
        waitLabel("SpendDiary for Android · 22 December 2026")
        click("Cancel")
        waitLabel("••••")
        rule.onAllNodesWithText("₹9").assertCountEquals(0)
        rule.onNodeWithContentDescription("Privacy and security").performClick()
        click("Allow screenshots","Show amounts","Cancel")
        waitLabel("₹9")
    }

    @Test fun lockedStartNeverShowsEntryOrSummary() {
        waitLabel("New expense")
        val prefs = rule.activity.getSharedPreferences("screen",0)
        prefs.edit().putBoolean("lock",true).commit()
        try {
            rule.activityRule.scenario.recreate()
            waitLabel("Your diary is locked")
            rule.onNodeWithText("New expense").assertDoesNotExist()
            rule.onNodeWithText("Summary").assertDoesNotExist()
            rule.onNodeWithText("Unlock").assertIsDisplayed()
        } finally { prefs.edit().clear().commit() }
    }
}
