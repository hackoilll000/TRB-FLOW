package com.example

import com.example.core.diagnostics.DevicePerformanceProfileSelector
import com.example.core.diagnostics.PerformanceTier
import com.example.core.security.AppIntegrityGuard
import com.example.core.security.IntegrityStatus
import com.example.domain.remote.GitHubUpdateChecker
import com.example.domain.scanner.PackageSourceKind
import com.example.domain.scanner.RepoHost
import com.example.domain.scanner.TargetPlatform
import com.example.domain.scanner.UniversalRepoScanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IntegrityAndUniversalScannerTest {

    @Test
    fun `integrity guard handles unpinned dev verified and tamper states`() {
        val sampleHash = "a1b2c3d4e5f6"
        assertEquals(
            IntegrityStatus.UNPINNED_DEV,
            AppIntegrityGuard.evaluateFingerprint(sampleHash, "").status,
        )
        assertEquals(
            IntegrityStatus.VERIFIED,
            AppIntegrityGuard.evaluateFingerprint("AA:BB:CC:11", "aabbcc11").status,
        )
        val tampered = AppIntegrityGuard.evaluateFingerprint("deadbeef", "aabbcc11")
        assertEquals(IntegrityStatus.TAMPER_DETECTED, tampered.status)
        assertTrue(tampered.message.contains("modify this app or cheat"))
    }

    @Test
    fun `device performance profiler classifies low balanced and high end tiers`() {
        assertEquals(PerformanceTier.LOW_END, DevicePerformanceProfileSelector.classify(2800, 4).tier)
        assertEquals(PerformanceTier.LOW_END, DevicePerformanceProfileSelector.classify(6000, 8, isLowRamDevice = true).tier)
        assertEquals(PerformanceTier.BALANCED, DevicePerformanceProfileSelector.classify(5800, 8).tier)
        assertEquals(PerformanceTier.HIGH_END, DevicePerformanceProfileSelector.classify(11500, 8).tier)
    }

    @Test
    fun `universal repo scanner parses github gitlab codeberg and rejects invalid urls`() {
        val gh = UniversalRepoScanner.parseRepoUrl("https://github.com/owner/freefall.git")
        assertNotNull(gh)
        assertEquals(RepoHost.GITHUB, gh?.host)
        assertEquals("owner/freefall", gh?.slug)

        val short = UniversalRepoScanner.parseRepoUrl("ayush/freefall")
        assertEquals(RepoHost.GITHUB, short?.host)

        val gl = UniversalRepoScanner.parseRepoUrl("https://gitlab.com/group/app")
        assertEquals(RepoHost.GITLAB, gl?.host)

        val cb = UniversalRepoScanner.parseRepoUrl("https://codeberg.org/dev/tool")
        assertEquals(RepoHost.CODEBERG, cb?.host)

        assertNull(UniversalRepoScanner.parseRepoUrl("https://example.com/only"))
        assertNull(UniversalRepoScanner.parseRepoUrl(""))
    }

    @Test
    fun `universal repo scanner classifies android windows linux macos and build artifacts`() {
        val apk = UniversalRepoScanner.classifyPackage(
            fileName = "freefall-arm64-v8a-release.apk",
            path = "app/build/outputs/apk/release/freefall-arm64-v8a-release.apk",
            branchOrTag = "main",
            sizeBytes = 50_000_000L,
            downloadUrl = "https://raw.githubusercontent.com/a/b/main/freefall.apk",
            sourceKind = PackageSourceKind.REPO_TREE,
        )
        assertNotNull(apk)
        assertEquals(TargetPlatform.ANDROID, apk?.platform)
        assertEquals("arm64-v8a", apk?.archHint)
        assertEquals("release", apk?.buildTypeHint)
        assertTrue(apk?.isDirectlyInstallable == true)

        val aab = UniversalRepoScanner.classifyPackage(
            fileName = "app-release.aab",
            path = "app-release.aab",
            branchOrTag = "v1.0",
            sizeBytes = 10_000L,
            downloadUrl = "https://github.com/a/b/releases/download/v1.0/app-release.aab",
            sourceKind = PackageSourceKind.RELEASE,
        )
        assertEquals(TargetPlatform.ANDROID, aab?.platform)
        assertFalse(aab?.isDirectlyInstallable == true)

        assertEquals(
            TargetPlatform.WINDOWS,
            UniversalRepoScanner.classifyPackage("setup-x64.exe", "setup-x64.exe", "v1", 100L, "https://example.com/s.exe", PackageSourceKind.RELEASE)?.platform,
        )
        assertEquals(
            TargetPlatform.LINUX,
            UniversalRepoScanner.classifyPackage("app.AppImage", "app.AppImage", "v1", 100L, "https://example.com/a", PackageSourceKind.RELEASE)?.platform,
        )
        assertEquals(
            TargetPlatform.MACOS,
            UniversalRepoScanner.classifyPackage("app.dmg", "app.dmg", "v1", 100L, "https://example.com/a.dmg", PackageSourceKind.RELEASE)?.platform,
        )
        assertNull(
            UniversalRepoScanner.classifyPackage("README.md", "README.md", "main", 100L, "https://example.com/README.md", PackageSourceKind.REPO_TREE),
        )
    }

    @Test
    fun `github update checker compares semver tags accurately`() {
        assertTrue(GitHubUpdateChecker.isNewerVersion("v1.1.0", "1.0"))
        assertTrue(GitHubUpdateChecker.isNewerVersion("2.0", "1.9.9"))
        assertFalse(GitHubUpdateChecker.isNewerVersion("v1.0.0", "1.0"))
        assertFalse(GitHubUpdateChecker.isNewerVersion("v0.9.5", "1.0"))
    }
}
