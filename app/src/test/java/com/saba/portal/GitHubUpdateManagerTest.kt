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
}
