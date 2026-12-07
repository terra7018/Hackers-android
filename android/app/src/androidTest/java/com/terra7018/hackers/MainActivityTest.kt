package com.terra7018.hackers

import android.content.Intent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.AnnotatedString
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test

class MainActivityTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test
    fun ignoresWellTypedSearchDefaultsFromLaunchIntent() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val intent = Intent(context, MainActivity::class.java)
            .putExtra("searchQuery", "not a user query")
            .putExtra("newestFirst", true)

        ActivityScenario.launch<MainActivity>(intent).use {
            compose.onNodeWithContentDescription("Search").performClick()
            compose.onNodeWithText("Popular").assertIsSelected()
            compose.onNode(hasSetTextAction())
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("")))
            compose.onNodeWithText("Search Hacker News stories by keyword.").assertIsDisplayed()
        }
    }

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
