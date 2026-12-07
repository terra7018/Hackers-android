package com.terra7018.hackers

import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test

class MainActivityTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test
    fun ignoresInvalidSavedStateDefaultsAndRecreatesSearchScreen() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val intent = Intent(context, MainActivity::class.java)
            .putExtra("searchQuery", 42)
            .putExtra("newestFirst", "true")
            .putExtra("discussionId", "1")
            .putExtra("showBookmarks", "true")

        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            compose.onNodeWithText("Hackers").assertIsDisplayed()
            compose.onNodeWithContentDescription("Search").performClick()
            compose.onNodeWithText("Popular").assertIsSelected()
            compose.onNodeWithText("Search Hacker News stories by keyword.").assertIsDisplayed()

            scenario.recreate()

            compose.onNodeWithText("Popular").assertIsSelected()
            compose.onNodeWithText("Search Hacker News stories by keyword.").assertIsDisplayed()
        }
    }
}
