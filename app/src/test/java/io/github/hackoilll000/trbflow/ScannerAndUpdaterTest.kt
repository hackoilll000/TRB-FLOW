package io.github.hackoilll000.trbflow

import io.github.hackoilll000.trbflow.domain.remote.GitHubUpdateChecker
import io.github.hackoilll000.trbflow.domain.scanner.RepoHost
import io.github.hackoilll000.trbflow.domain.scanner.UniversalRepoScanner
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScannerAndUpdaterTest {

    @Test
    fun `semver comparison identifies updates accurately`() {
        assertTrue(GitHubUpdateChecker.compareSemVer("1.2.0", "1.0") > 0)
        assertEquals(0, GitHubUpdateChecker.compareSemVer("v1.0", "1.0"))
        assertTrue(GitHubUpdateChecker.compareSemVer("1.0.0", "1.1.0") < 0)
    }

    @Test
    fun `universal repo scanner parses github gitlab and codeberg hosts`() {
        val scanner = UniversalRepoScanner(OkHttpClient())
        val gh = scanner.parseRepoCoordinates("https://github.com/hackoilll000/TRB-Flow")
        val gl = scanner.parseRepoCoordinates("https://gitlab.com/org/proj")
        val cb = scanner.parseRepoCoordinates("https://codeberg.org/user/repo")
        assertEquals(RepoHost.GITHUB, gh.host)
        assertEquals("hackoilll000", gh.owner)
        assertEquals(RepoHost.GITLAB, gl.host)
        assertEquals(RepoHost.CODEBERG, cb.host)
    }
}
