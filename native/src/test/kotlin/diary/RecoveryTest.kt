package diary

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.*
import java.time.YearMonth

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RecoveryTest {
    private lateinit var repo: Repository
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val uri = Uri.parse("content://test.diary.provider/backup")
    private val reminder = "2000-01"

    @Before fun start() {
        repo = Repository(Room.inMemoryDatabaseBuilder(context, DiaryDb::class.java)
            .allowMainThreadQueries().build())
        repo.cleanInstall()
        repo.restore(repo.preview(javaClass.getResourceAsStream("/summary-v1.json")!!))
        repo.db.ledger().put(Setting("backupMonth", reminder))
    }

    @After fun close() = repo.db.close()

    @Test fun originalBrowserDownloadMergesWithoutLosingFields() {
        // One synthetic purchase entered and downloaded via the offline PWA.
        fun restore() = repo.restore(repo.preview(javaClass.getResourceAsStream("/web-sample.json")!!))
        assertEquals(ResultCounts(1, 0, 0), restore())
        assertEquals(ResultCounts(0, 1, 0), restore())
        val record = Expense("617d710d-0f47-4dda-8a34-d390be8107e6", "2026-12-21", "Food",
            "Lunch", 4205L, "Saving", "চা + lunch", 1797834600000L, 1797834600000L)
        assertEquals(record, repo.db.ledger().find(record.id))
        assertEquals(1239205L, repo.summary("2026-12").total)
    }

    @Test fun onlyVerifiedOutputAdvancesReminder() {
        val resolver = context.contentResolver
        val provider = shadowOf(resolver)
        val tmp = File(context.cacheDir, "synthetic").apply { mkdirs() }
        fun export() = repo.export(resolver, uri, tmp, null)
        fun unchanged() {
            assertEquals(reminder, repo.db.ledger().value("backupMonth"))
            assertEquals(8, repo.db.ledger().count())
            assertTrue(tmp.listFiles()!!.isEmpty())
        }
        provider.registerOutputStreamSupplier(uri) { throw SecurityException("denied") }
        assertThrows(SecurityException::class.java) { export() }
        unchanged()
        provider.registerOutputStream(uri, object : OutputStream() {
            var remaining = 20
            override fun write(b: Int) { if (--remaining == 0) throw IOException("disk full") }
        })
        assertThrows(IOException::class.java) { export() }
        unchanged()
        for (change in listOf("cut", "extra", "alter", "ok")) {
            val bytes = ByteArrayOutputStream()
            provider.registerOutputStream(uri, bytes)
            provider.registerInputStreamSupplier(uri) {
                val saved = bytes.toByteArray()
                when (change) {
                    "cut" -> saved.copyOf(saved.size - 1)
                    "extra" -> saved + 0.toByte()
                    "alter" -> saved.apply { this[0] = 0 }
                    else -> saved
                }.inputStream()
            }
            if (change == "ok") {
                export()
                assertEquals(YearMonth.now().toString(), repo.db.ledger().value("backupMonth"))
                assertEquals(8, repo.preview(bytes.toByteArray().inputStream()).count)
            } else {
                assertThrows(Exception::class.java) { export() }
                unchanged()
            }
        }
    }

    @Test fun failureAfterStagingCannotCommitOrReuseOldConfirmation() {
        val old = repo.preview(javaClass.getResourceAsStream("/summary-v1.json")!!)
        val row = repo.summary("2026-12").recent.first()
        val stream = ByteArrayOutputStream()
        Backup.write(stream, (1..513).asSequence().map { row.copy(id = "other-$it") })
        val broken = stream.toByteArray().dropLast(8).toByteArray()
        assertThrows(Exception::class.java) { repo.preview(broken.inputStream()) }
        assertThrows(Exception::class.java) { repo.restore(old) }
        assertEquals(0, repo.db.ledger().stagedCount())
        assertEquals(8, repo.db.ledger().count())
        assertEquals(1235000L, repo.summary("2026-12").total)
        val preview = repo.preview(stream.toByteArray().inputStream())
        assertEquals(ResultCounts(513, 0, 0), repo.restore(preview))
        assertThrows(Exception::class.java) { repo.restore(preview) }
        assertEquals(521, repo.db.ledger().count())
    }

    @Test fun encryptedRestoreChecksEveryRowAndRejectsCorruption() {
        val secret = "test only 2026!".toCharArray()
        val out = ByteArrayOutputStream()
        ProtectedBackup.encrypt(out,secret).use { repo.snapshot(it,null) }
        val bytes = out.toByteArray()
        fun preview() = ProtectedBackup.decrypt(bytes.inputStream(),secret).use(repo::preview)
        val saved = preview()
        assertEquals(8,saved.count)
        assertEquals(ResultCounts(0,8,0),repo.restore(saved))
        bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte()
        assertThrows(Exception::class.java) { preview() }
        assertEquals(0,repo.db.ledger().stagedCount())
        assertEquals(1235000L,repo.summary("2026-12").total)
    }
    @Test fun rejectFileSchemeBeforeAnyExport() {
        assertThrows(IllegalArgumentException::class.java) {
            repo.export(context.contentResolver,Uri.parse("file:///untrusted.json"),context.cacheDir,null)
        }
        assertEquals(reminder,repo.db.ledger().value("backupMonth"))
    }
}
