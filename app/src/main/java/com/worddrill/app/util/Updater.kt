package com.worddrill.app.util

import android.content.Context
import com.worddrill.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URL
import javax.net.ssl.HttpsURLConnection

internal object Updater {
    const val APP = "io.github.liuminxin45.worddrill.stable"
    const val REPO = "liuminxin45/worddrill"
    const val FEED = "https://api.github.com/repos/$REPO/releases/latest"
    private const val ROOT = "https://github.com/$REPO/releases"
    private const val PERIOD = 24L * 60 * 60 * 1000
    data class Release(val code: Int, val version: String, val size: Long, val sha: String) {
        val url get() = "$ROOT/download/v$version/WordDrill-$code.apk"
    }

    // Read GitHub's release metadata directly. Never use a mirror, a body link or an upstream manifest.
    fun parse(body: String): Release {
        val json = JSONObject(body)
        require(!json.getBoolean("draft") && !json.getBoolean("prerelease"))
        val tag = json.getString("tag_name")
        require(Regex("""v[0-9]{1,6}\.[0-9]{1,6}\.[0-9]{1,6}""").matches(tag))
        require(json.getString("html_url") == "$ROOT/tag/$tag")
        val assets = json.getJSONArray("assets")
        val apk = (0 until assets.length()).map { assets.getJSONObject(it) }
            .single { it.getString("name").endsWith(".apk") }
        val code = requireNotNull(Regex("""WordDrill-([1-9][0-9]{0,9})\.apk""")
            .matchEntire(apk.getString("name"))).groupValues[1].toInt()
        val size = apk.getLong("size")
        val digest = apk.getString("digest")
        require(apk.getString("state") == "uploaded" && size in 1L..100_000_000L)
        require(digest.matches(Regex("sha256:[0-9a-f]{64}")))
        val result = Release(code, tag.drop(1), size, digest.substringAfter(':'))
        require(apk.getString("browser_download_url") == result.url)
        return result
    }

    private fun storage(ctx: Context) = ctx.getSharedPreferences("stable-updates", Context.MODE_PRIVATE)
    fun available(ctx: Context): Boolean =
        ctx.packageName == APP && storage(ctx).getInt("new", 0) > BuildConfig.VERSION_CODE

    fun due(ctx: Context, now: Long = System.currentTimeMillis()): Boolean {
        val last = storage(ctx).getLong("last", 0L)
        return ctx.packageName == APP && (last == 0L || now < last || now - last >= PERIOD)
    }

    suspend fun check(ctx: Context): Release? = withContext(Dispatchers.IO) {
        kotlin.check(ctx.packageName == APP)
        val prefs = storage(ctx)
        prefs.edit().putLong("last", System.currentTimeMillis()).apply()
        val conn = URL(FEED).openConnection() as HttpsURLConnection
        try {
            conn.connectTimeout = 7000
            conn.readTimeout = 9000
            conn.instanceFollowRedirects = false
            conn.useCaches = false
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            conn.setRequestProperty("User-Agent", "WordDrill")
            kotlin.check(conn.responseCode == 200)
            val body = conn.inputStream.bufferedReader().use { input ->
                val buf = CharArray(4096)
                buildString {
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        require(length + n <= 262144)
                        append(buf, 0, n)
                    }
                }
            }
            val release = parse(body)
            prefs.edit().putInt("new", release.code).apply()
            release.takeIf { it.code > BuildConfig.VERSION_CODE }
        } finally {
            conn.disconnect()
        }
    }
}
