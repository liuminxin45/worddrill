package com.worddrill.app.util

import com.worddrill.app.BuildConfig
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.URL

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ForkUpdateTest {
    private val root = "https://github.com/liuminxin45/worddrill/releases"
    private val good = """{"html_url":"$root/tag/v3.4.1","tag_name":"v3.4.1","draft":false,"prerelease":false,
       "assets":[{"name":"WordDrill-222.apk","state":"uploaded","size":12345,
       "digest":"sha256:${"a".repeat(64)}","browser_download_url":"$root/download/v3.4.1/WordDrill-222.apk"}]}"""
    @Test fun readsOnlyOwnerRelease() {
        assertEquals("https://api.github.com/repos/liuminxin45/worddrill/releases/latest", Updater.FEED)
        assertEquals("", BuildConfig.TTS_ENGINE_MANIFEST)
        assertEquals("", BuildConfig.SMART_PARSE_URL)
        val info = Updater.parse(good)
        assertEquals(222, info.code)
        assertEquals("3.4.1", info.version)
        assertEquals("$root/download/v3.4.1/WordDrill-222.apk", info.url)
    }
    @Test fun rejectsUpstreamOrUnrelatedPackage() {
        listOf(good.replace("liuminxin45","SpeakerC"),good.replace("$root/download","https://example.org"),
            good.replace("222.apk","preview.apk"),good.replace("download/v3","download/v4"),
            good.replace("false","true"),good.replace("sha256:","md5:"),good.replace("12345","100000001"),
            good.replace("uploaded","open"),"""{"versionCode":999,"url":"https://example.org/a.apk"}"""
        ).forEach { assertTrue(runCatching { Updater.parse(it) }.isFailure) }
    }
    @Test fun onlyGithubAssetRedirects() {
        assertTrue(ApkDownloader.allowedAsset(URL("https://release-assets.githubusercontent.com/x")))
        listOf("http://objects.githubusercontent.com/x","https://objects.githubusercontent.com.evil.test",
            "https://objects.githubusercontent.com@evil.test/", "https://github.com/SpeakerC/worddrill",
            "https://objects.githubusercontent.com:8888/").forEach { assertFalse(ApkDownloader.allowedAsset(URL(it))) }
    }
}
