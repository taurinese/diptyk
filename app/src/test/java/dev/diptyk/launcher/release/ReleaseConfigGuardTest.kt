package dev.diptyk.launcher.release

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class ReleaseConfigGuardTest {

    private fun repoRoot(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".").canonicalFile
        return when {
            File(cwd, "app/build.gradle.kts").isFile -> cwd
            File(cwd, "build.gradle.kts").isFile && cwd.parentFile?.let { File(it, ".github/workflows/release.yml").isFile } == true ->
                checkNotNull(cwd.parentFile)
            else -> error("Unable to locate repository root from ${cwd.absolutePath}")
        }
    }

    @Test
    fun `app build gradle keeps package identity, version, and fail-closed external release signing`() {
        val text = File(repoRoot(), "app/build.gradle.kts").readText()

        assertTrue(Regex("""applicationId\s*=\s*"dev\.diptyk\.launcher"""").containsMatchIn(text))
        assertTrue(Regex("""versionCode\s*=\s*[1-9]\d*\b""").containsMatchIn(text))
        assertTrue(Regex("""versionName\s*=\s*"\d+\.\d+\.\d+"""").containsMatchIn(text))

        listOf(
            "DIPTYK_RELEASE_STORE_FILE",
            "DIPTYK_RELEASE_STORE_PASSWORD",
            "DIPTYK_RELEASE_KEY_ALIAS",
            "DIPTYK_RELEASE_KEY_PASSWORD",
            "verifyReleaseSigningConfig",
            "isDebuggable = false",
        ).forEach { expected ->
            assertTrue(text.contains(expected), "app/build.gradle.kts must contain $expected")
        }

        assertFalse(
            Regex("""release\s*\{[^}]*signingConfigs\.(?:getByName\("debug"\)|named\("debug"\)|debug)""")
                .containsMatchIn(text),
            "Release buildType must never fall back to debug signing",
        )
    }

    @Test
    fun `release workflow is manual-only and builds verified release APK after tests`() {
        val text = File(repoRoot(), ".github/workflows/release.yml").readText()

        assertTrue(text.contains("workflow_dispatch:"))
        assertTrue(text.contains("draft: true"))
        assertTrue(text.contains("persist-credentials: false"))
        assertTrue(text.indexOf("git rev-parse origin/main") in 0 until text.indexOf("release_guard.py check-tag"))
        assertFalse(text.contains("inputs.draft"))
        assertTrue(text.contains("ref: refs/tags/\${{ inputs.tag }}"))
        assertTrue(text.contains("./gradlew testDebugUnitTest"))
        assertTrue(text.contains("./gradlew assembleRelease"))
        assertTrue(text.contains("release_guard.py check-tag"))
        assertTrue(text.contains("release_guard.py check-signing-env --mode ci"))
        assertTrue(text.contains("release_guard.py verify-apk"))
        assertTrue(text.contains("--require-cert-pin"))
        assertFalse(text.contains("./gradlew assembleDebug"), "Release workflow must never build debug APK")
        assertFalse(text.contains("app/build/outputs/apk/debug"), "Release workflow must never publish debug APK")
    }
}
