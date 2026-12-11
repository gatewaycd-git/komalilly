// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.login

import snd.komelia.ui.MainScreen
import snd.komelia.ui.platform.PlatformType
import snd.komelia.ui.settings.MobileSettingsScreen
import snd.komelia.ui.settings.SettingsScreen
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** Logging out of the server shown, with another still signed in, lands on Accounts & libraries again (user, 6 Dec). */
class ScreensAfterSignInTest {
    @Test
    fun `a sign-in lands on Home`() {
        val screens = screensAfterSignIn(PlatformType.MOBILE, reopenAccounts = false)

        assertIs<MainScreen>(screens.single())
    }

    @Test
    fun `after logging out on a phone the Settings tab is open again`() {
        val screens = screensAfterSignIn(PlatformType.MOBILE, reopenAccounts = true)

        // Settings is a tab inside the app (10 Dec): it opens there, with the bottom bar, not over it
        val main = assertIs<MainScreen>(screens.single())
        assertIs<MobileSettingsScreen>(main.defaultScreen)
    }

    @Test
    fun `after logging out on a desktop Settings is open again, under Home`() {
        val screens = screensAfterSignIn(PlatformType.DESKTOP, reopenAccounts = true)

        assertIs<MainScreen>(screens[0])
        assertIs<SettingsScreen>(screens[1])
    }
}
