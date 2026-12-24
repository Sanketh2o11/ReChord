package com.music.bitchord.auth

import android.content.Context
import android.content.SharedPreferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.music.bitchord.data.settings.AppSettings
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The one-time Discord sign-out for sign-ins saved by builds that identified as the
 * Android app. "Next launch" is [AppSettings.reload], which runs the same read as
 * start-up; the process itself is not restarted. Fake tokens, Discord presence off.
 */
@RunWith(AndroidJUnit4::class)
class DiscordOneTimeSignOutTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val secrets: SharedPreferences
        get() = EncryptedPrefs.open(context, "bitchord_auth", "bitchord_auth_plain")
    private val settings: SharedPreferences
        get() = context.getSharedPreferences("bitchord_settings", Context.MODE_PRIVATE)
    private val auth by lazy { AuthStore(context) }

    private var rpcWasEnabled = true
    private lateinit var savedSecrets: Map<String, Any?>
    private lateinit var savedSettings: Map<String, Any?>

    @Before
    fun remember() {
        rpcWasEnabled = AppSettings.discordRpcEnabled.value
        savedSecrets = SECRET_KEYS.associateWith { secrets.all[it] }
        savedSettings = ACCOUNT_KEYS.associateWith { settings.all[it] }
        onMain { AppSettings.setDiscordRpcEnabled(false) }
    }

    @After
    fun restore() {
        put(secrets, savedSecrets)
        put(settings, savedSettings)
        nextLaunch()
        onMain { AppSettings.setDiscordRpcEnabled(rpcWasEnabled) }
    }

    @Test
    fun anOldSignInIsDroppedOnceAndAFreshOneStays() {
        // What an older build left behind: a token with no web-identity mark.
        assertTrue(
            secrets.edit().putString("discord_token", "qa-old-build-token")
                .remove("discord_token_web_identity").commit(),
        )
        onMain { AppSettings.setDiscordAccount("qa-old", "QA Old", "qa-avatar") }

        nextLaunch()

        assertNull(auth.discordToken)
        assertEquals("", AppSettings.discordToken.value)
        assertEquals("", AppSettings.discordUsername.value)
        ACCOUNT_KEYS.forEach { assertFalse("$it survived the sign-out", settings.contains(it)) }

        // Nothing left to drop: a second launch leaves account details alone.
        onMain { AppSettings.setDiscordAccount("qa-later", "QA Later", null) }
        nextLaunch()
        assertEquals("qa-later", AppSettings.discordUsername.value)

        // Signing in again on this build is not signed out, however often the app starts.
        onMain {
            AppSettings.setDiscordToken("qa-fresh-token")
            AppSettings.setDiscordAccount("qa-new", "QA New", null)
        }
        repeat(3) {
            nextLaunch()
            assertEquals("qa-fresh-token", auth.discordToken)
            assertEquals("qa-fresh-token", AppSettings.discordToken.value)
            assertEquals("qa-new", AppSettings.discordUsername.value)
        }
        assertTrue(auth.discordTokenHasWebIdentity)
    }

    private fun onMain(block: () -> Unit) = instrumentation.runOnMainSync(block)

    private fun nextLaunch() {
        onMain { AppSettings.reload() }
        instrumentation.waitForIdleSync() // the WebView clear is posted to the main thread
    }

    private fun put(prefs: SharedPreferences, values: Map<String, Any?>) {
        val edit = prefs.edit()
        values.forEach { (key, value) ->
            when (value) {
                is String -> edit.putString(key, value)
                is Boolean -> edit.putBoolean(key, value)
                else -> edit.remove(key)
            }
        }
        edit.commit()
    }

    private companion object {
        val SECRET_KEYS = listOf("discord_token", "discord_token_web_identity")
        val ACCOUNT_KEYS = listOf("discord_username", "discord_name", "discord_avatar")
    }
}
