package diary

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LayoutTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private fun exercise() {
        rule.waitUntil(20000) { rule.onAllNodesWithText("Education").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Education").performScrollTo().performTouchInput { longClick() }
        rule.waitUntil(10000) { rule.onAllNodesWithText("Books").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Books").performScrollTo().performClick()
        rule.onNodeWithText("Done").performScrollTo().performClick()
        rule.onNodeWithText("Education › Books").assertExists()
        rule.onNodeWithText("Cash").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Summary").performScrollTo().performClick()
        rule.onNodeWithText("Backup & restore").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Export to Excel").performScrollTo().assertIsDisplayed()
    }
    @Test @Config(qualifiers="w320dp-h600dp-xhdpi") fun narrow() = exercise()
    @Test @Config(qualifiers="w360dp-h740dp-night-xhdpi") fun darkSystem() = exercise()
    @Test @Config(qualifiers="w430dp-h920dp-xhdpi") fun wide() = exercise()
}
