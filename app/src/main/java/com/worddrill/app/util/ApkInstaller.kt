package com.worddrill.app.util

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.worddrill.app.BuildConfig
import java.io.File
import java.security.MessageDigest

internal object ApkInstaller {
    fun needsGrant(ctx: Context) = Build.VERSION.SDK_INT >= 26 && !ctx.packageManager.canRequestPackageInstalls()
    fun settings(ctx: Context) = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
    fun open(ctx: Context, file: File) {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
        ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }
    fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it.toInt() and 255) }

    @Suppress("DEPRECATION")
    private fun signer(info: PackageInfo) = if (Build.VERSION.SDK_INT >= 28)
        info.signingInfo?.apkContentsSigners?.singleOrNull() else info.signatures?.singleOrNull()

    @Suppress("DEPRECATION")
    fun valid(ctx: Context, file: File, release: Updater.Release): Boolean {
        if (!file.isFile || file.length() != release.size || ctx.packageName != Updater.APP) return false
        val hash = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(65536)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                hash.update(buf, 0, n)
            }
        }
        if (hex(hash.digest()) != release.sha) return false
        val pm = ctx.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val incoming = pm.getPackageArchiveInfo(file.absolutePath, flags) ?: return false
        val current = pm.getPackageInfo(ctx.packageName, flags)
        val code = if (Build.VERSION.SDK_INT >= 28) incoming.longVersionCode else incoming.versionCode.toLong()
        val installedSigner = signer(current) ?: return false
        return incoming.packageName == ctx.packageName && code == release.code.toLong() &&
            code > BuildConfig.VERSION_CODE && incoming.versionName == release.version && signer(incoming) == installedSigner
    }
}
