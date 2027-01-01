package com.worddrill.app.util

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

internal object ApkDownloader {
    private val lock = Mutex()
    internal fun allowedAsset(url: URL) = url.protocol == "https" && url.port == -1 &&
        url.userInfo == null && url.host in setOf("release-assets.githubusercontent.com", "objects.githubusercontent.com")

    suspend fun fetch(ctx: Context, release: Updater.Release, progress: (Int) -> Unit): File =
        withContext(Dispatchers.IO) {
            lock.withLock {
                require(ctx.packageName == Updater.APP && release.code > com.worddrill.app.BuildConfig.VERSION_CODE)
                val dir = File(ctx.cacheDir, "updates").apply { mkdirs() }
                val out = File(dir, "${release.sha}.apk")
                if (out.exists() && ApkInstaller.valid(ctx, out, release)) return@withLock out
                dir.listFiles()?.forEach { if (it.isFile) it.delete() }
                val tmp = File.createTempFile("apk", ".part", dir)
                var url = URL(release.url)
                try {
                    for (hop in 0..3) {
                        val c = url.openConnection() as HttpsURLConnection
                        try {
                            c.connectTimeout = 12000
                            c.readTimeout = 20000
                            c.instanceFollowRedirects = false
                            c.setRequestProperty("Accept-Encoding", "identity")
                            c.setRequestProperty("User-Agent", "WordDrill")
                            val status = c.responseCode
                            if (status in setOf(301,302,303,307,308)) {
                                url = URL(c.getHeaderField("Location"))
                                require(allowedAsset(url))
                                continue
                            }
                            check(status == 200)
                            val hash = MessageDigest.getInstance("SHA-256")
                            var count = 0L
                            var last = -1
                            c.inputStream.use { input ->
                                tmp.outputStream().use { sink ->
                                    val buffer = ByteArray(65536)
                                    while (true) {
                                        ensureActive()
                                        val n = input.read(buffer)
                                        if (n < 0) break
                                        count += n
                                        require(count <= release.size)
                                        sink.write(buffer, 0, n)
                                        hash.update(buffer, 0, n)
                                        val pct = (100 * count / release.size).toInt()
                                        if (pct != last) { progress(pct); last = pct }
                                    }
                                }
                            }
                            check(count == release.size && ApkInstaller.hex(hash.digest()) == release.sha)
                            check(tmp.renameTo(out))
                            if (!ApkInstaller.valid(ctx, out, release)) {
                                out.delete()
                                error("Invalid package")
                            }
                            return@withLock out
                        } finally { c.disconnect() }
                    }
                    error("Too many redirects")
                } finally { tmp.delete() }
            }
        }
}
