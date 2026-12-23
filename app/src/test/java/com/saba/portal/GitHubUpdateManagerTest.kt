package com.saba.portal

import com.saba.portal.update.GitHubUpdateManager
import org.junit.Assert.*
import org.junit.Test

class GitHubUpdateManagerTest {

    @Test
    fun comparesSemanticVersionsCorrectly() {
        assertEquals("1.2.3", GitHubUpdateManager.normalizeVersion("v1.2.3"))
        assertTrue(GitHubUpdateManager.isNewerVersion("1.0.1", "1.0.0"))
        assertTrue(GitHubUpdateManager.isNewerVersion("2.0.0", "1.9.9"))
        assertFalse(GitHubUpdateManager.isNewerVersion("1.0.0", "1.0.0"))
        assertFalse(GitHubUpdateManager.isNewerVersion("1.0.0", "1.0.1"))
    }

    @Test
    fun extractsTagFromRedirectLocation() {
        assertEquals(
            "v1.2.0",
            GitHubUpdateManager.extractTagFromLocation("https://github.com/Hussamobeed/Heranportal/releases/tag/v1.2.0")
        )
        assertEquals(
            "v2.0.1",
            GitHubUpdateManager.extractTagFromLocation("/Hussamobeed/Heranportal/releases/tag/v2.0.1?foo=bar")
        )
        assertNull(
            GitHubUpdateManager.extractTagFromLocation("https://github.com/Hussamobeed/Heranportal/releases")
        )
        assertNull(GitHubUpdateManager.extractTagFromLocation(null))
    }

    @Test
    fun extractsApkDownloadUrlFromExpandedAssetsHtml() {
        val relativeHtml = """
            <div><a href="/Hussamobeed/Heranportal/releases/download/v1.2.0/app-release.apk">app-release.apk</a></div>
        """.trimIndent()
        assertEquals(
            "https://github.com/Hussamobeed/Heranportal/releases/download/v1.2.0/app-release.apk",
            GitHubUpdateManager.extractApkDownloadUrlFromHtml(relativeHtml)
        )

        val absoluteHtml = """
            <a href="https://github.com/Hussamobeed/Heranportal/releases/download/v1.2.0/Heranportal.apk">dl</a>
        """.trimIndent()
        assertEquals(
            "https://github.com/Hussamobeed/Heranportal/releases/download/v1.2.0/Heranportal.apk",
            GitHubUpdateManager.extractApkDownloadUrlFromHtml(absoluteHtml)
        )

        assertNull(GitHubUpdateManager.extractApkDownloadUrlFromHtml("<a href=\"/releases/tag/v1.2.0\">tag</a>"))
    }
}
