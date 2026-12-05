package dev.diptyk.launcher.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AppUpdateCheckerTest {

    @Test
    fun `SemVer comparison accurately detects newer versions`() {
        assertTrue(AppUpdateChecker.isNewer("v0.4.0", "0.3.0"))
        assertTrue(AppUpdateChecker.isNewer("v1.0.0", "0.9.9"))
        assertTrue(AppUpdateChecker.isNewer("0.3.1", "0.3.0"))
        assertFalse(AppUpdateChecker.isNewer("v0.3.0", "0.3.0"))
        assertFalse(AppUpdateChecker.isNewer("v0.2.0", "0.3.0"))
    }

    @Test
    fun `validates trusted GitHub APK download URLs`() {
        assertTrue(AppUpdateChecker.isTrustedApkUrl("https://github.com/taurinese/diptyk/releases/download/v0.4.0/app.apk"))
        assertTrue(AppUpdateChecker.isTrustedApkUrl("https://objects.githubusercontent.com/abc/app.apk"))
        assertFalse(AppUpdateChecker.isTrustedApkUrl("http://evil.example.com/app.apk"))
        assertFalse(AppUpdateChecker.isTrustedApkUrl("https://evil.example.com/app.apk"))
    }

    @Test
    fun `checkForUpdate handles 404, up-to-date, and update-available responses`() {
        val noReleaseChecker = AppUpdateChecker(fetcher = { 404 to null })
        assertEquals(UpdateCheckResult.NoReleasePublished, noReleaseChecker.checkForUpdate("0.3.0"))

        val releaseJson = """
            {
              "tag_name": "v0.4.0",
              "html_url": "https://github.com/taurinese/diptyk/releases/tag/v0.4.0",
              "assets": [
                {
                  "name": "diptyk-v0.4.0.apk",
                  "browser_download_url": "https://github.com/taurinese/diptyk/releases/download/v0.4.0/diptyk-v0.4.0.apk"
                }
              ]
            }
        """.trimIndent()

        val checker = AppUpdateChecker(fetcher = { 200 to releaseJson })
        val available = checker.checkForUpdate("0.3.0")
        assertTrue(available is UpdateCheckResult.UpdateAvailable)
        assertEquals("v0.4.0", (available as UpdateCheckResult.UpdateAvailable).release.tagName)

        val upToDate = checker.checkForUpdate("0.4.0")
        assertEquals(UpdateCheckResult.UpToDate("0.4.0"), upToDate)
    }
}
