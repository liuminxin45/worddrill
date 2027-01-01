package com.worddrill.app.daily

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import android.util.Base64
import java.io.StringWriter
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** No real socket, authorization code, mailbox or network operation is used by these tests. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class StudyReportTest {
    private val cal = StudyDay(TimeZone.getTimeZone("Asia/Shanghai"))
    private val fake = MailAccount("sender.fixture@qq.com", "receiver.fixture@qq.com", "notARealCode")

    @Test fun schedulesAtThreeAcrossNewYearAndDaylightSavings() {
        assertEquals("2027-01-01 03:00:00", cal.stamp(cal.sendAt("2026-12-31")))
        assertEquals("2028-02-29 03:00:00", cal.stamp(cal.sendAt("2028-02-28")))
        val la = StudyDay(TimeZone.getTimeZone("America/Los_Angeles"))
        val (start, end) = la.bounds("2026-03-08")
        assertEquals(23L, TimeUnit.MILLISECONDS.toHours(end - start))
        assertEquals("2026-03-08 03:00:00", la.stamp(la.sendAt("2026-03-07")))
    }

    @Test fun exportsAllAndOnlyPreviousDayAttemptsIncludingRepeatsAndTimeouts() {
        SQLiteDatabase.create(null).use { db ->
            db.execSQL("CREATE TABLE practice_event(_id INTEGER PRIMARY KEY,word_id INTEGER,at INTEGER,mode TEXT,correct INTEGER,elapsed_ms INTEGER)")
            db.execSQL("CREATE TABLE words(_id INTEGER PRIMARY KEY,book_id INTEGER,word TEXT,meaning TEXT)")
            db.execSQL("CREATE TABLE books(_id INTEGER PRIMARY KEY,name TEXT)")
            db.execSQL("INSERT INTO books VALUES(1,'自建词库')")
            db.execSQL("INSERT INTO words VALUES(3,1,'encouragement','鼓励')")
            val (from, until) = cal.bounds("2026-12-31")
            db.execSQL("INSERT INTO practice_event VALUES(1,3,${from - 1},'EN_ZH',1,50)")
            db.execSQL("INSERT INTO practice_event VALUES(2,3,$from,'EN_ZH',1,1600)")
            db.execSQL("INSERT INTO practice_event VALUES(3,3,${from + 1},'FLASHCARD',0,10000)")
            db.execSQL("INSERT INTO practice_event VALUES(4,5,${until - 1},'EN_ZH',0,3000)")
            db.execSQL("INSERT INTO practice_event VALUES(5,3,$until,'EN_ZH',1,50)")
            db.execSQL("ALTER TABLE practice_event ADD COLUMN book_snapshot TEXT")
            db.execSQL("ALTER TABLE practice_event ADD COLUMN word_snapshot TEXT")
            db.execSQL("ALTER TABLE practice_event ADD COLUMN meaning_snapshot TEXT")
            db.execSQL("ALTER TABLE practice_event ADD COLUMN response TEXT")
            db.execSQL("ALTER TABLE practice_event ADD COLUMN next_due INTEGER")
            db.execSQL("ALTER TABLE practice_event ADD COLUMN lapse_count INTEGER")
            db.execSQL("ALTER TABLE practice_event ADD COLUMN rounds_after INTEGER")
            db.execSQL("UPDATE practice_event SET response='我的选择',lapse_count=2,rounds_after=1 WHERE _id=3")
            val letter = StudyReport.build(db, "2026-12-31", cal)
            assertTrue(letter.summary.contains("刷词 3 次，涉及 2 个词条，重复 1 次"))
            assertTrue(letter.summary.contains("33.3%"))
            assertTrue(letter.summary.contains("超时 1 次"))
            val rows = requireNotNull(letter.csv).trimEnd().lines()
            assertEquals(4, rows.size)
            assertTrue(rows[0].startsWith("\uFEFF"))
            assertTrue(rows[1].contains("encouragement"))
            assertTrue(rows[2].contains("闪卡快刷"))
            assertTrue(rows[2].contains("超时"))
            assertTrue(rows[2].contains("我的选择"))
            assertTrue(rows[2].endsWith(",2,1"))
            assertTrue(rows[3].contains("已删除词库"))
            assertTrue(StudyReport.build(db, "2026-12-30", cal).summary.contains("刷词 1 次"))
            assertTrue(StudyReport.build(db, "2026-12-28", cal).summary.contains("刷词 0 次"))
        }
    }

    @Test fun untrustedImportsCannotInjectHeadersOrSpreadsheetFormulas() {
        for (prefix in listOf("=", "+", "-", "@", "＝")) {
            assertTrue(StudyReport.cell("\r \uFEFF\t" + prefix + "1").startsWith("\"'"))
        }
        assertEquals("\"He said \"\"yes\"\", now\"", StudyReport.cell("He said \"yes\", now"))
        assertFalse(MailAccount(fake.from, "x@qq.com\r\nBcc: y@qq.com", fake.code).valid)
        assertFalse(MailAccount(fake.from, "x@example.com", fake.code).valid)
        assertFalse(MailAccount(fake.from, fake.to, " abc ").valid)
        assertTrue(fake.valid)
    }

    @Test fun mockSmtpCarriesUtf8AttachmentAndOnlyMarksSubmissionOnce() {
        val out = StringWriter()
        val csv = "\uFEFF英文,中文\r\nword,单词\r\n"
        val messages = listOf("220 mail", "250-server", "250 AUTH LOGIN", "334 user", "334 password", "235 ok",
            "250 sent", "250 recv", "354 content", "250 accepted").joinToString("\r\n") + "\r\n"
        var commits = 0
        QqSmtp.submit(fake, Letter("标题", "正文", "2026-12-31", csv), messages.reader().buffered(), out, "unit-test") {
            assertFalse(out.toString().contains("\r\n.\r\n"))
            commits++
        }
        assertEquals(1, commits)
        val mime = out.toString().substringAfter("DATA\r\n")
        assertTrue(mime.contains("study-2026-12-31.csv"))
        assertTrue(mime.contains(Base64.encodeToString(csv.toByteArray(), Base64.NO_WRAP)))
        assertFalse(mime.contains(fake.code))
        assertFalse(mime.contains(Base64.encodeToString(fake.code.toByteArray(), Base64.NO_WRAP)))
        assertTrue(mime.endsWith("\r\n.\r\nQUIT\r\n"))
    }

    @Test fun rejectedLoginNeverSendsStudyDataOrServerTextToTheCaller() {
        val out = StringWriter()
        val messages = "220 mail\r\n250 hello\r\n334 login\r\n334 password\r\n535 do-not-leak\r\n"
        try {
            QqSmtp.submit(fake, Letter("测试", "不会发送"), messages.reader().buffered(), out, "denied") {
                fail("rejected authorization must not commit")
            }
            fail("expected rejected login")
        } catch (e: Rejected) {
            assertEquals(535, e.smtpCode)
            assertFalse(e.toString().contains("do-not-leak"))
        }
        assertFalse(out.toString().contains("DATA\r\n"))
    }
}
