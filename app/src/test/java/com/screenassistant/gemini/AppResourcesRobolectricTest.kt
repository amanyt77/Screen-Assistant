package com.screenassistant.gemini

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppResourcesRobolectricTest {

    @Test
    fun `app identity and resources match com screenassistant gemini`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Gemini Screen Assistant", context.getString(R.string.app_name))
        assertEquals("com.screenassistant.gemini", BuildConfig.APPLICATION_ID)
    }
}
