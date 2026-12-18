package com.webguard.parental

import com.webguard.parental.update.GitHubUpdater
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubUpdaterTest {

    @Test
    fun detectsNewerRemoteSemanticVersions() {
        assertTrue(GitHubUpdater.isRemoteNewer("1.7.0", "v1.7.1"))
        assertTrue(GitHubUpdater.isRemoteNewer("1.7.0", "v1.8.0"))
        assertTrue(GitHubUpdater.isRemoteNewer("1.7.0", "2.0.0"))
        assertTrue(GitHubUpdater.isRemoteNewer("1.9.0", "v1.10.0"))
        assertTrue(GitHubUpdater.isRemoteNewer("1.7", "v1.7.1"))
    }

    @Test
    fun returnsFalseWhenAlreadyCurrentOrOlder() {
        assertFalse(GitHubUpdater.isRemoteNewer("1.7.0", "v1.7.0"))
        assertFalse(GitHubUpdater.isRemoteNewer("1.7.0", "1.7.0"))
        assertFalse(GitHubUpdater.isRemoteNewer("1.7.0", "v1.6.9"))
        assertFalse(GitHubUpdater.isRemoteNewer("1.10.0", "v1.9.5"))
        assertFalse(GitHubUpdater.isRemoteNewer("2.0.0", "v1.99.99"))
    }
}
