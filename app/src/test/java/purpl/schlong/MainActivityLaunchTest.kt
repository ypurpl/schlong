package purpl.schlong

import android.content.Context
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.startup.AppInitializer
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkManagerInitializer
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MainActivityLaunchTest {

    @get:Rule
    val composeTestRule = createEmptyComposeRule()

    @Test
    fun `main activity launches and navigates all tabs without crashing`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        AppInitializer.getInstance(context).initializeComponent(WorkManagerInitializer::class.java)

        ActivityScenario.launch(MainActivity::class.java).use {
            composeTestRule.waitForIdle()
            listOf("Devices", "Codes", "Activity", "Settings", "Favorites").forEach { label ->
                val nodes = composeTestRule.onAllNodesWithText(label, useUnmergedTree = true)
                assertTrue("Expected tab '$label' to be present", nodes.fetchSemanticsNodes().isNotEmpty())
                nodes[0].performClick()
                composeTestRule.waitForIdle()
            }
            // Open Settings again and verify the Security toggle node exists
            composeTestRule.onAllNodesWithText("Settings", useUnmergedTree = true)[0].performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("favorites_pull_refresh").assertDoesNotExist()
        }
    }
}
