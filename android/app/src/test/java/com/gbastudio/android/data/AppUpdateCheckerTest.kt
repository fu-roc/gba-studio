package com.gbastudio.android.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

class AppUpdateCheckerTest {

    @Test
    fun `compareVersions and isNewerVersion handle semver numerically and strip prefixes`() {
        assertTrue(AppUpdateChecker.compareVersions("1.10.0", "1.2.0") > 0)
        assertTrue(AppUpdateChecker.compareVersions("1.2.0", "1.10.0") < 0)
        assertEquals(0, AppUpdateChecker.compareVersions("1.1.0", "1.1"))
        assertEquals(0, AppUpdateChecker.compareVersions("android-v1.2.0", "v1.2.0"))
        assertTrue(AppUpdateChecker.compareVersions("android-v1.2.0", "1.1.0") > 0)
        assertTrue(AppUpdateChecker.compareVersions("1.2.0", "1.2.0-rc.1") > 0)

        assertTrue(AppUpdateChecker.isNewerVersion("android-v1.2.0", "1.1.0"))
        assertTrue(AppUpdateChecker.isNewerVersion("1.10.0", "1.2.0"))
        assertFalse(AppUpdateChecker.isNewerVersion("1.1.0", "1.1"))
        assertFalse(AppUpdateChecker.isNewerVersion("1.0.9", "1.1.0"))
        assertFalse(AppUpdateChecker.isNewerVersion("not-a-version", "1.1.0"))
        assertFalse(AppUpdateChecker.isNewerVersion("1.2.0", "bad"))
    }

    @Test
    fun `isAllowedUpdateUrl allows only trusted GitHub HTTPS endpoints`() {
        assertTrue(
            AppUpdateChecker.isAllowedUpdateUrl(
                "https://github.com/fu-roc/gba-studio/releases/tag/android-v1.2.0",
            ),
        )
        assertTrue(
            AppUpdateChecker.isAllowedUpdateUrl(
                "https://github.com/fu-roc/gba-studio/releases/download/android-v1.2.0/GBA-Studio-android-v1.2.0-arm64.apk",
            ),
        )
        assertTrue(
            AppUpdateChecker.isAllowedUpdateUrl(
                "https://objects.githubusercontent.com/github-production-release-asset-2e65be/999?X-Amz-Signature=abc",
            ),
        )
        assertTrue(
            AppUpdateChecker.isAllowedUpdateUrl(
                "https://release-assets.githubusercontent.com/github-production-release-asset/12345",
            ),
        )

        // Unsafe scheme, host, repo path, credentials, or traversal must be rejected.
        assertFalse(AppUpdateChecker.isAllowedUpdateUrl("http://github.com/fu-roc/gba-studio/releases/tag/android-v1.2.0"))
        assertFalse(AppUpdateChecker.isAllowedUpdateUrl("https://evil.com/fu-roc/gba-studio/app.apk"))
        assertFalse(AppUpdateChecker.isAllowedUpdateUrl("https://github.com.evil.com/fu-roc/gba-studio/app.apk"))
        assertFalse(AppUpdateChecker.isAllowedUpdateUrl("https://github.com/other/gba-studio/releases/tag/android-v1.2.0"))
        assertFalse(AppUpdateChecker.isAllowedUpdateUrl("https://github.com/fu-roc/gba-studio/../../other/repo/app.apk"))
        assertFalse(AppUpdateChecker.isAllowedUpdateUrl("https://github.com/fu-roc/gba-studio/%2e%2e/%2e%2e/other/repo"))
        assertFalse(AppUpdateChecker.isAllowedUpdateUrl("https://github.com@evil.com/fu-roc/gba-studio/app.apk"))
        assertFalse(AppUpdateChecker.isAllowedUpdateUrl("https://github.com:8443/fu-roc/gba-studio/releases"))
        assertFalse(AppUpdateChecker.isAllowedUpdateUrl("javascript:alert(1)"))
        assertFalse(AppUpdateChecker.isAllowedUpdateUrl(""))
    }

    @Test
    fun `parseLatestAndroidRelease filters out windows, drafts, prereleases and unescapes notes`() {
        val json = """
            [
              {
                "tag_name": "v1.9.0",
                "name": "GBA Studio Desktop 1.9.0",
                "body": "Windows release only",
                "draft": false,
                "prerelease": false,
                "html_url": "https://github.com/fu-roc/gba-studio/releases/tag/v1.9.0",
                "published_at": "2026-12-20T10:00:00Z",
                "assets": [
                  {
                    "name": "GBA-Studio-Setup-1.9.0.exe",
                    "size": 85000000,
                    "browser_download_url": "https://github.com/fu-roc/gba-studio/releases/download/v1.9.0/GBA-Studio-Setup-1.9.0.exe"
                  }
                ]
              },
              {
                "tag_name": "android-v2.0.0",
                "name": "Draft Android 2.0.0",
                "body": "Draft",
                "draft": true,
                "prerelease": false,
                "html_url": "https://github.com/fu-roc/gba-studio/releases/tag/android-v2.0.0",
                "assets": []
              },
              {
                "tag_name": "android-v1.5.0",
                "name": "Beta Android 1.5.0",
                "body": "Prerelease",
                "draft": false,
                "prerelease": true,
                "html_url": "https://github.com/fu-roc/gba-studio/releases/tag/android-v1.5.0",
                "assets": []
              },
              {
                "tag_name": "android-v1.1.0",
                "name": "GBA Studio Android v1.1.0",
                "body": "Older Android release",
                "draft": false,
                "prerelease": false,
                "html_url": "https://github.com/fu-roc/gba-studio/releases/tag/android-v1.1.0",
                "published_at": "2026-11-01T08:00:00Z",
                "assets": [
                  {
                    "name": "GBA-Studio-android-v1.1.0-arm64.apk",
                    "size": 11000000,
                    "browser_download_url": "https://github.com/fu-roc/gba-studio/releases/download/android-v1.1.0/GBA-Studio-android-v1.1.0-arm64.apk"
                  }
                ]
              },
              {
                "tag_name": "android-v1.2.0",
                "name": "GBA Studio Android v1.2.0",
                "body": "Line 1\nLine 2 \u2192 \"Pocket Deck\"\r\n\t\\path\/ok \u4E2D\u6587",
                "draft": false,
                "prerelease": false,
                "html_url": "https://github.com/fu-roc/gba-studio/releases/tag/android-v1.2.0",
                "published_at": "2026-12-24T12:30:00Z",
                "assets": [
                  {
                    "name": "GBA-Studio-android-v1.2.0-emulator.apk",
                    "size": 14111222,
                    "browser_download_url": "https://github.com/fu-roc/gba-studio/releases/download/android-v1.2.0/GBA-Studio-android-v1.2.0-emulator.apk"
                  },
                  {
                    "name": "GBA-Studio-android-v1.2.0-arm64.apk",
                    "size": 13456789,
                    "browser_download_url": "https://github.com/fu-roc/gba-studio/releases/download/android-v1.2.0/GBA-Studio-android-v1.2.0-arm64.apk"
                  }
                ]
              }
            ]
        """.trimIndent()

        val arm64 = AppUpdateChecker.parseLatestAndroidRelease(json, preferredAbis = listOf("arm64-v8a", "armeabi-v7a"))
        assertNotNull(arm64)
        assertEquals("android-v1.2.0", arm64!!.tagName)
        assertEquals("1.2.0", arm64.versionName)
        assertEquals("GBA Studio Android v1.2.0", arm64.title)
        assertEquals("Line 1\nLine 2 → \"Pocket Deck\"\r\n\t\\path/ok 中文", arm64.notes)
        assertEquals("GBA-Studio-android-v1.2.0-arm64.apk", arm64.apkName)
        assertEquals(13456789L, arm64.apkSizeBytes)
        assertEquals("2026-12-24T12:30:00Z", arm64.publishedAt)

        val x86 = AppUpdateChecker.parseLatestAndroidRelease(json, preferredAbis = listOf("x86_64"))
        assertNotNull(x86)
        assertEquals("GBA-Studio-android-v1.2.0-emulator.apk", x86!!.apkName)
        assertEquals(14111222L, x86.apkSizeBytes)
    }

    @Test
    fun `parseLatestAndroidRelease falls back to apk release when no android-v tag exists and rejects unsafe urls`() {
        val fallbackJson = """
            [
              {
                "tag_name": "v2.0.0",
                "name": "Windows Only 2.0.0",
                "draft": false,
                "prerelease": false,
                "html_url": "https://github.com/fu-roc/gba-studio/releases/tag/v2.0.0",
                "assets": [
                  {
                    "name": "GBA-Studio-2.0.0.exe",
                    "size": 50000000,
                    "browser_download_url": "https://github.com/fu-roc/gba-studio/releases/download/v2.0.0/GBA-Studio-2.0.0.exe"
                  }
                ]
              },
              {
                "tag_name": "v1.3.0",
                "name": "Unified Release 1.3.0",
                "draft": false,
                "prerelease": false,
                "html_url": "https://github.com/fu-roc/gba-studio/releases/tag/v1.3.0",
                "assets": [
                  {
                    "name": "gba-studio-universal.apk",
                    "size": 12000000,
                    "browser_download_url": "https://github.com/fu-roc/gba-studio/releases/download/v1.3.0/gba-studio-universal.apk"
                  }
                ]
              }
            ]
        """.trimIndent()
        val fallback = AppUpdateChecker.parseLatestAndroidRelease(fallbackJson)
        assertNotNull(fallback)
        assertEquals("1.3.0", fallback!!.versionName)
        assertEquals("gba-studio-universal.apk", fallback.apkName)

        val unsafeUrlsJson = """
            [
              {
                "tag_name": "android-v3.0.0",
                "draft": false,
                "prerelease": false,
                "html_url": "http://evil.example/fake",
                "assets": []
              },
              {
                "tag_name": "android-v1.4.0",
                "draft": false,
                "prerelease": false,
                "html_url": "https://github.com/fu-roc/gba-studio/releases/tag/android-v1.4.0",
                "assets": [
                  {
                    "name": "GBA-Studio-arm64.apk",
                    "size": 9999999,
                    "browser_download_url": "http://evil.example/malware.apk"
                  }
                ]
              }
            ]
        """.trimIndent()
        val safeOnly = AppUpdateChecker.parseLatestAndroidRelease(unsafeUrlsJson)
        assertNotNull(safeOnly)
        assertEquals("1.4.0", safeOnly!!.versionName)
        assertNull(safeOnly.apkUrl)
        assertNull(safeOnly.apkName)
        assertNull(safeOnly.apkSizeBytes)

        assertNull(AppUpdateChecker.parseLatestAndroidRelease("{invalid json"))
        assertNull(AppUpdateChecker.parseLatestAndroidRelease("[]"))
    }

    @Test
    fun `checkForUpdates handles silent and manual state transitions cleanly`() = runBlocking {
        val releaseJson = """
            [
              {
                "tag_name": "android-v1.2.0",
                "name": "v1.2.0",
                "body": "Bug fixes",
                "draft": false,
                "prerelease": false,
                "html_url": "https://github.com/fu-roc/gba-studio/releases/tag/android-v1.2.0",
                "assets": [
                  {
                    "name": "GBA-Studio-android-v1.2.0-arm64.apk",
                    "size": 12345678,
                    "browser_download_url": "https://github.com/fu-roc/gba-studio/releases/download/android-v1.2.0/GBA-Studio-android-v1.2.0-arm64.apk"
                  }
                ]
              }
            ]
        """.trimIndent()

        var shouldFail = true
        val checker = AppUpdateChecker(
            currentVersion = "1.1.0",
            supportedAbis = listOf("arm64-v8a"),
            fetcher = {
                if (shouldFail) throw IOException("offline")
                releaseJson
            },
            clockMs = { 123456789L },
        )

        // Silent failure from Idle stays Idle (never disturbs user with Error).
        val silentFail = checker.checkForUpdates(silent = true)
        assertEquals(UpdateCheckState.Idle, silentFail)
        assertEquals(UpdateCheckState.Idle, checker.state.value)

        // Manual failure reports Error.
        val manualFail = checker.checkForUpdates(silent = false)
        assertTrue(manualFail is UpdateCheckState.Error)
        assertTrue((manualFail as UpdateCheckState.Error).isNetworkError)

        // Recovery finds Available update.
        shouldFail = false
        val found = checker.checkForUpdates(silent = false)
        assertTrue(found is UpdateCheckState.Available)
        assertEquals("1.1.0", (found as UpdateCheckState.Available).currentVersion)
        assertEquals("1.2.0", found.release.versionName)

        // Subsequent silent failure must NOT overwrite an already discovered Available state.
        shouldFail = true
        val silentAfterAvailable = checker.checkForUpdates(silent = true)
        assertEquals(found, silentAfterAvailable)
        assertEquals(found, checker.state.value)

        // Up-to-date check when current version matches latest release.
        val upToDateChecker = AppUpdateChecker(
            currentVersion = "1.2.0",
            supportedAbis = listOf("arm64-v8a"),
            fetcher = { releaseJson },
            clockMs = { 987654321L },
        )
        val upToDate = upToDateChecker.checkForUpdates(silent = false)
        assertEquals(UpdateCheckState.UpToDate("1.2.0", 987654321L), upToDate)
    }

    @Test
    fun `captive portal HTML and malformed payloads report Error instead of UpToDate and preserve UpToDate on silent failure`() = runBlocking {
        var payload = "<html><body>Captive Portal Login</body></html>"
        var failNetwork = false
        val checker = AppUpdateChecker(
            currentVersion = "1.1.0",
            supportedAbis = listOf("arm64-v8a"),
            fetcher = {
                if (failNetwork) throw IOException("timeout")
                payload
            },
            clockMs = { 555_000L },
        )

        // Silent check behind captive portal must NOT cache a bogus UpToDate.
        assertEquals(UpdateCheckState.Idle, checker.checkForUpdates(silent = true))
        assertEquals(UpdateCheckState.Idle, checker.state.value)

        // Manual check behind captive portal must report Error.
        val htmlError = checker.checkForUpdates(silent = false)
        assertTrue(htmlError is UpdateCheckState.Error)
        assertTrue((htmlError as UpdateCheckState.Error).isNetworkError)

        // Non-array JSON object (e.g. GitHub rate limit error payload) also reports Error.
        payload = """{"message":"API rate limit exceeded"}"""
        val objectError = checker.checkForUpdates(silent = false)
        assertTrue(objectError is UpdateCheckState.Error)

        // Valid empty JSON array reports UpToDate.
        payload = "[]"
        val upToDate = checker.checkForUpdates(silent = false)
        assertEquals(UpdateCheckState.UpToDate("1.1.0", 555_000L), upToDate)

        // Subsequent silent failure must preserve UpToDate rather than resetting to Idle.
        failNetwork = true
        assertEquals(upToDate, checker.checkForUpdates(silent = true))
        assertEquals(upToDate, checker.state.value)
    }

    @Test
    fun `manual check joins in-flight silent check without duplicate fetch`() = runBlocking {
        val releaseJson = """
            [
              {
                "tag_name": "android-v1.3.0",
                "name": "GBA Studio Android v1.3.0",
                "body": "Faster sync",
                "draft": false,
                "prerelease": false,
                "html_url": "https://github.com/fu-roc/gba-studio/releases/tag/android-v1.3.0",
                "assets": []
              }
            ]
        """.trimIndent()

        val fetchCalls = AtomicInteger(0)
        val fetchStarted = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<String>()
        val checker = AppUpdateChecker(
            currentVersion = "1.1.0",
            supportedAbis = listOf("arm64-v8a"),
            fetcher = {
                fetchCalls.incrementAndGet()
                fetchStarted.complete(Unit)
                gate.await()
            },
        )

        val silentJob = async { checker.checkForUpdates(silent = true) }
        fetchStarted.await()
        assertEquals(UpdateCheckState.Idle, checker.state.value)

        val manualJob = async { checker.checkForUpdates(silent = false) }
        // Manual joiner immediately upgrades visible state to Checking.
        assertEquals(UpdateCheckState.Checking, checker.state.first { it is UpdateCheckState.Checking })

        gate.complete(releaseJson)
        val silentResult = silentJob.await()
        val manualResult = manualJob.await()

        assertEquals(1, fetchCalls.get())
        assertTrue(manualResult is UpdateCheckState.Available)
        assertEquals("1.3.0", (manualResult as UpdateCheckState.Available).release.versionName)
        assertEquals(manualResult, silentResult)
        assertEquals(manualResult, checker.state.value)
    }

    @Test
    fun `manual check joining a failing silent check surfaces Error with single fetch`() = runBlocking {
        val fetchCalls = AtomicInteger(0)
        val fetchStarted = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        val checker = AppUpdateChecker(
            currentVersion = "1.1.0",
            supportedAbis = listOf("arm64-v8a"),
            fetcher = {
                fetchCalls.incrementAndGet()
                fetchStarted.complete(Unit)
                gate.await()
                throw IOException("connection reset")
            },
        )

        val silentJob = async { checker.checkForUpdates(silent = true) }
        fetchStarted.await()

        val manualJob = async { checker.checkForUpdates(silent = false) }
        assertEquals(UpdateCheckState.Checking, checker.state.first { it is UpdateCheckState.Checking })

        gate.complete(Unit)
        val manualResult = manualJob.await()
        silentJob.await()

        assertEquals(1, fetchCalls.get())
        assertTrue(manualResult is UpdateCheckState.Error)
        assertTrue((manualResult as UpdateCheckState.Error).isNetworkError)
        assertEquals(manualResult, checker.state.value)
    }

    @Test
    fun `rejects signed unicode escapes such as u-001 and u+001`() = runBlocking {
        val badNegative = """
            [
              {
                "tag_name": "android-v1.2.0",
                "body": "bad \u-001 escape",
                "draft": false,
                "prerelease": false,
                "html_url": "https://github.com/fu-roc/gba-studio/releases/tag/android-v1.2.0",
                "assets": []
              }
            ]
        """.trimIndent()
        val badPositive = badNegative.replace("\\u-001", "\\u+001")

        assertNull(AppUpdateChecker.parseLatestAndroidRelease(badNegative))
        assertNull(AppUpdateChecker.parseLatestAndroidRelease(badPositive))

        val checker = AppUpdateChecker(
            currentVersion = "1.1.0",
            supportedAbis = listOf("arm64-v8a"),
            fetcher = { badNegative },
        )
        assertTrue(checker.checkForUpdates(silent = false) is UpdateCheckState.Error)
    }
}
