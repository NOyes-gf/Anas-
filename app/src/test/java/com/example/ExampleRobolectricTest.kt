package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `app name matches NearChat`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("NearChat", context.getString(R.string.app_name))
    }

    @Test
    fun `home tabs navigate between Chats Nearby and Profile`() {
        composeRule.waitForIdle()
        composeRule.onNodeWithText("NearChat").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_nearby").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_tab_profile").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("edit_profile_name_button").assertIsDisplayed()
    }
}
