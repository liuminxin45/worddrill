package com.worddrill.app.daily

import android.util.Base64
import java.io.BufferedReader
import java.io.IOException
import java.io.Writer
import java.net.InetSocketAddress
import java.net.Socket
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/** Never put these fields in logs, WorkManager input, saved state or exported backups. */
internal class MailAccount(val from: String, val to: String, val code: String) {
    val valid: Boolean get() = listOf(from, to).all {
        it.matches(Regex("[a-zA-Z0-9][a-zA-Z0-9_.-]{0,63}@qq[.]com")) &&
            ".." !in it && ".@" !in it
    } && code.matches(Regex("[a-zA-Z0-9]{8,64}"))
}

internal class Rejected(val smtpCode: Int) : IOException()

/** QQ only. Implicit TLS from byte one; no clear-text fallback and no configurable host. */
internal object QqSmtp {
    private const val HOST = "smtp.qq.com"
    private fun b64(value: String) = Base64.encodeToString(value.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)

    internal fun render(account: MailAccount, letter: Letter, id: String): String {
        require(account.valid && id.matches(Regex("[0-9a-zA-Z-]+")))
        val boundary = "Daily-$id"
        val date = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss Z", Locale.US).format(Date())
        return buildString {
            fun line(s: String) { append(s).append("\r\n") }
            fun content(s: String) {
                line("Content-Transfer-Encoding: base64")
                line("")
                val bytes = Base64.encodeToString(s.toByteArray(Charsets.UTF_8), Base64.CRLF)
                append(bytes)
                if (!bytes.endsWith("\r\n")) line("")
            }
            line("From: <${account.from}>")
            line("To: <${account.to}>")
            line("Date: $date")
            line("Message-ID: <$id@worddrill.local>")
            line("Subject: =?UTF-8?B?${b64(letter.subject)}?=")
            line("MIME-Version: 1.0")
            line("Content-Type: multipart/mixed; boundary=\"$boundary\"")
            line("")
            line("--$boundary")
            line("Content-Type: text/plain; charset=UTF-8")
            content(letter.summary)
            if (letter.csv != null) {
                require(letter.day.matches(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")))
                line("--$boundary")
                line("Content-Type: text/csv; charset=UTF-8")
                line("Content-Disposition: attachment; filename=\"study-${letter.day}.csv\"")
                content(letter.csv)
            }
            line("--$boundary--")
        }
    }

    // Only numeric SMTP codes escape. A server's response could quote credentials or addresses.
    private fun expect(reader: BufferedReader, vararg allowed: Int) {
        repeat(100) {
            val row = reader.readLine() ?: throw IOException()
            val number = row.take(3).toIntOrNull() ?: throw IOException()
            if (number !in allowed) throw Rejected(number)
            if (row.getOrNull(3) != '-') return
        }
        throw IOException()
    }

    internal fun submit(
        account: MailAccount,
        letter: Letter,
        reader: BufferedReader,
        writer: Writer,
        id: String,
        checkActive: () -> Unit = {},
        beforeCommit: () -> Unit,
    ) {
        val data = render(account, letter, id)
        fun command(value: String, vararg allowed: Int) {
            writer.write(value + "\r\n")
            writer.flush()
            expect(reader, *allowed)
        }
        expect(reader, 220)
        command("EHLO worddrill.local", 250)
        checkActive()
        command("AUTH LOGIN", 334)
        command(b64(account.from), 334)
        command(b64(account.code), 235)
        command("MAIL FROM:<${account.from}>", 250)
        command("RCPT TO:<${account.to}>", 250, 251)
        checkActive()
        command("DATA", 354)
        // MIME payloads are base64; no body line can be an SMTP terminator.
        writer.write(data)
        writer.flush()
        beforeCommit()
        command(".", 250)
        runCatching { writer.write("QUIT\r\n"); writer.flush() }
    }

    fun send(
        account: MailAccount,
        letter: Letter,
        id: String = UUID.randomUUID().toString(),
        checkActive: () -> Unit = {},
        beforeCommit: () -> Unit = {},
    ) {
        require(account.valid)
        Socket().use { raw ->
            raw.connect(InetSocketAddress(HOST, 465), 15_000)
            raw.soTimeout = 20_000
            val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
            (factory.createSocket(raw, HOST, 465, true) as SSLSocket).use { ssl ->
                ssl.soTimeout = 20_000
                ssl.enabledProtocols = ssl.supportedProtocols.filter { it == "TLSv1.2" || it == "TLSv1.3" }.toTypedArray()
                // minSdk 24: enforce host identity inside the handshake as well as before AUTH.
                ssl.sslParameters = ssl.sslParameters.apply { endpointIdentificationAlgorithm = "HTTPS" }
                ssl.startHandshake()
                if (!HttpsURLConnection.getDefaultHostnameVerifier().verify(HOST, ssl.session)) {
                    throw SSLHandshakeException("Host verification failed")
                }
                submit(account, letter, ssl.inputStream.bufferedReader(Charsets.US_ASCII),
                    ssl.outputStream.bufferedWriter(Charsets.US_ASCII), id, checkActive, beforeCommit)
            }
        }
    }
}
