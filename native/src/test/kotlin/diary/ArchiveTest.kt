package diary

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.io.OutputStream
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class ArchiveTest {
    @Test fun largeLedgerRoundTrip() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val dir = File("build/evidence").apply { mkdirs() }
        val json = File(dir, "stress.json")
        val xlsx = File(dir, "stress.xlsx")
        val template = mutableListOf<Expense>()
        Backup.read(javaClass.getResourceAsStream("/summary-v1.json")!!) { template.addAll(it) }
        fun row(i: Int) = template[i % 8].copy(id = "s" + i.toString().padStart(6, '0'),
            created = i + 1L, updated = i + 1L, note = "চা ₹ " + i)
        fun ledger(name: String, block: (Repository) -> Unit) {
            Room.databaseBuilder(ctx, DiaryDb::class.java, name).allowMainThreadQueries().build()
                .useTestDb { block(Repository(it)) }
        }
        val size = 100_000
        val expected = 1235000L * (size / 8)
        ledger("source.db") { repo ->
            val audit = Audit()
            (0 until size).asSequence().map(::row).chunked(96).forEach { batch ->
                repo.stageLegacy(batch)
                batch.forEach(audit::add)
            }
            repo.cutover(audit, "2026-11")
            assertEquals(expected, repo.summary("2026-12").total)
            repo.snapshot(json.outputStream(), null)
            repo.snapshot(xlsx.outputStream(), "2026-12")
        }
        var index = 0
        Backup.read(json.inputStream()) { batch ->
            batch.forEach { assertEquals(row(index++), it) }
        }
        assertEquals(size, index)
        ledger("target.db") { repo ->
            repo.cleanInstall()
            fun restore() = repo.restore(repo.preview(json.inputStream()))
            assertEquals(ResultCounts(size, 0, 0), restore())
            assertEquals(ResultCounts(0, size, 0), restore())
            assertEquals(expected, repo.summary("2026-12").total)
            assertEquals(size, repo.db.ledger().count())
        }
    }

    @Test fun stopsWritingAtOneHundredMiB() {
        val sink = object : OutputStream() {
            var count = 0
            override fun write(b: Int) { count++ }
            override fun write(b: ByteArray, off: Int, len: Int) { count += len }
        }
        val out = LimitedOutput(sink)
        val mib = ByteArray(1024 * 1024)
        repeat(100) { out.write(mib) }
        assertThrows(TooLarge::class.java) { out.write(0) }
        assertEquals(FILE_LIMIT, sink.count)
    }
}
