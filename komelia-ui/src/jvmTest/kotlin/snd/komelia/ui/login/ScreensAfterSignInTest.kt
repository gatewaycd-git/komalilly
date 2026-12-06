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
    fun `after logging out on a phone Settings is open again, under Home`() {
        val screens = screensAfterSignIn(PlatformType.MOBILE, reopenAccounts = true)

        assertEquals(2, screens.size)
        assertIs<MainScreen>(screens[0])
        assertIs<MobileSettingsScreen>(screens[1])
    }

    @Test
    fun `after logging out on a desktop Settings is open again, under Home`() {
        val screens = screensAfterSignIn(PlatformType.DESKTOP, reopenAccounts = true)

        assertIs<MainScreen>(screens[0])
        assertIs<SettingsScreen>(screens[1])
    }
}
