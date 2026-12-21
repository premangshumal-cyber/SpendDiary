package diary

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode
import java.io.*
import java.time.*

class RulesTest {
    @Test fun amounts() {
        assertEquals(1L,paise("0.01"))
        assertEquals(30L,paise("0.1")+paise("0.2"))
        assertEquals(99999999999L,paise("999999999.99"))
        listOf("1e5","1.001","1234567890","-4","").forEach { assertEquals(0L,paise(it)) }
        assertEquals("₹1,23,456.78",money(12345678))
        assertEquals("1234567.89","1234567.89".fold("") { s,c -> press(s,c.toString()) })
    }
    @Test fun dates() {
        val t = Instant.parse("2026-12-31T20:00:00Z")
        val day = t.atZone(ZoneId.of("Asia/Kolkata")).toLocalDate()
        assertEquals("Yesterday",dayTitle(t.atZone(ZoneOffset.UTC).toLocalDate(),day))
        val draft = Draft(input="1",category="Food",payment="Cash")
        assertEquals("2027-01-01",draft.expense(day,1).date)
        assertThrows(IllegalArgumentException::class.java) { draft.copy(date="2027-01-02").expense(day,1) }
        assertEquals("2024-02-29",draft.copy(date="2024-02-29").expense(day,1).date)
        assertEquals("",draft.copy(type="Lunch").pick("Bills").type)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class LedgerTest {
    private lateinit var repo: Repository
    private val day = LocalDate.of(2026,12,21)
    private val sample = Draft(input="0.01",category="Food",payment="Cash")
    private val dao get() = repo.db.ledger()
    private fun fixture(name: String = "summary") = javaClass.getResourceAsStream("/$name-v1.json")!!
    @Before fun setup() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        repo = Repository(Room.inMemoryDatabaseBuilder(ctx,DiaryDb::class.java).allowMainThreadQueries().build())
    }
    @After fun close() = repo.db.close()

    @Test fun restoreAndExport() {
        repo.cleanInstall()
        assertEquals(ResultCounts(8,0,0),repo.restore(repo.preview(fixture())))
        val s = repo.summary("2026-12")
        assertEquals(1235000L,s.total)
        assertEquals(listOf(685000L,450000L,100000L),s.methods.values.toList())
        assertEquals(listOf(420000L,360000L,270000L,185000L),s.ranked.map { it.value })
        assertEquals(listOf("demo-001","demo-002"),s.recent.map { it.id })
        assertEquals(ResultCounts(0,8,0),repo.restore(repo.preview(fixture())))
        assertThrows(Exception::class.java) { repo.preview(fixture("invalid-duplicate")) }
        assertEquals(8,dao.count())
        val d = s.recent.first().edit().copy(note="edit")
        repo.save(d,day)
        assertEquals(ResultCounts(0,7,1),repo.restore(repo.preview(fixture())))
        assertEquals("edit",dao.find(d.id)?.note)
        repo.restore(repo.preview(fixture("edge-cases")))
        assertEquals(30L,repo.summary("2024-02").total)
        assertEquals(listOf("tie-b","tie-a"),repo.summary("2024-02").recent.map { it.id })
        assertEquals(1L,repo.summary("2024-03").total)
        assertEquals(25001L,repo.summary("2025-12").total)
        assertEquals(15154L,repo.summary("2026-01").total)
        val dir = File("build/evidence").apply { mkdirs() }
        for (m in listOf("2026-12","2024-02")) repo.snapshot(File(dir,"$m.xlsx").outputStream(),m)
        val json = File(dir,"all.json")
        repo.snapshot(json.outputStream(),null)
        assertEquals(ResultCounts(0,14,0),repo.restore(repo.preview(json.inputStream())))
    }

    @Test fun idempotentSaveAndStaleWrites() {
        repo.cleanInstall()
        repo.keep(sample)
        repo.save(sample,day,100)
        repo.save(sample,day,101)
        assertNull(repo.draft("new"))
        repo.save(sample.copy(id="another"),day,100)
        assertEquals(2,dao.count())
        val original = dao.find(sample.id)!!
        repo.save(original.edit().copy(date="2026-11-30"),day,99)
        assertEquals(101L,dao.find(sample.id)?.updated)
        assertEquals(1L,repo.summary("2026-11").total)
        assertEquals(1L,repo.summary("2026-12").total)
        assertThrows(Exception::class.java) { repo.save(original.edit(),day) }
        assertThrows(Exception::class.java) { repo.delete(original) }
        repo.delete(dao.find(sample.id)!!)
        assertEquals(1,dao.count())
    }

    @Test fun cutoverRollsBackAndDoesNotResurrect() {
        val audit = Audit()
        Backup.read(fixture()) { repo.stageLegacy(it); it.forEach(audit::add) }
        assertThrows(Exception::class.java) { repo.cutover(audit.copy(total=0),null) }
        assertFalse(repo.ready())
        assertEquals(0,dao.count())
        repo.resetStage()
        Backup.read(fixture()) { repo.stageLegacy(it) }
        repo.cutover(audit,"2026-11")
        assertTrue(repo.due("2026-12"))
        repo.delete(dao.find("demo-001")!!)
        assertThrows(Exception::class.java) { repo.cutover(audit,null) }
        assertEquals(7,dao.count())
    }

    @Test fun invalidBackupAndFailedSaveKeepState() {
        repo.cleanInstall()
        val text = fixture().bufferedReader().readText()
        for ((a,b) in listOf("25000" to "0.1","Food" to "Fake","2026-12-21" to "2026-02-29",
            "Lunch" to "x".repeat(61),"1797834600000" to "9007199254740992","SpendDiary" to "x",
            "25000" to "\"25000\"","Lunch" to "x".repeat(10000))) {
            assertThrows(Exception::class.java) { repo.preview(text.replace(a,b).byteInputStream()) }
        }
        repo.keep(sample)
        repo.db.openHelper.writableDatabase.execSQL("CREATE TRIGGER full BEFORE INSERT ON Expense BEGIN SELECT RAISE(ABORT,'full'); END")
        assertThrows(Exception::class.java) { repo.save(sample,day) }
        assertEquals(sample,repo.draft("new"))
        assertEquals(0,dao.count())
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class ReopenTest {
    @Test fun schemaUpgradeAndRestart() = upgradeFrom(1)
    @Test fun installed210PreservesGuestDiaryAndDraftWhenOpeningAccount() = upgradeFrom(2)

    private fun upgradeFrom(version: Int) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = context.getDatabasePath("diary.db")
        file.parentFile!!.mkdirs()
        val schema = com.google.gson.JsonParser.parseString(File("schemas/diary.DiaryDb/$version.json").readText())
            .asJsonObject["database"].asJsonObject
        android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(file,null).use { db ->
            for (item in schema["entities"].asJsonArray) {
                val entity = item.asJsonObject
                fun sql(query: String) = db.execSQL(query.replace("\${TABLE_NAME}",entity["tableName"].asString))
                sql(entity["createSql"].asString)
                entity["indices"]?.asJsonArray?.forEach { sql(it.asJsonObject["createSql"].asString) }
            }
            db.execSQL("INSERT INTO Expense VALUES('old','2024-02-29','Food','',10,'Cash','চা',1,1)")
            db.execSQL("INSERT INTO Setting VALUES('cutover','indexeddb')")
            if (version == 2) {
                db.execSQL("INSERT INTO Draft VALUES('new','draft-210',NULL,'Travel','Bus','0.01','Cash','₹',0,0)")
                db.execSQL("INSERT INTO Setting VALUES('backupMonth','2026-11')")
            }
            db.version = version
        }
        fun open() = Room.databaseBuilder(context,DiaryDb::class.java,"diary.db").allowMainThreadQueries().build()
        val d = Draft(input="0.01",category="Travel",payment="Cash",note="₹")
        open().useTestDb {
            assertEquals("চা",it.ledger().find("old")?.note)
            assertEquals(3,it.openHelper.readableDatabase.version)
            if (version == 2) {
                val guest = Repository(it)
                val expected = Expense("old","2024-02-29","Food","",10L,"Cash","চা",1L,1L)
                assertTrue(guest.ready())
                assertEquals(expected,it.ledger().find("old"))
                assertEquals("2026-11",it.ledger().value("backupMonth"))
                assertEquals(d.copy(id="draft-210",type="Bus"),guest.draft("new"))
                assertTrue(it.ledger().pending().isEmpty())
                val account = Room.databaseBuilder(context,DiaryDb::class.java,"synthetic-A.db")
                    .allowMainThreadQueries().build()
                try {
                    val r = Repository(account,"synthetic-A")
                    account.runInTransaction {
                        r.cleanInstall()
                        r.sync.put("complete","1")
                        assertEquals(0,account.ledger().count())
                        assertNull(r.draft("new"))
                    }
                } finally { account.close() }
                assertEquals(expected,it.ledger().find("old"))
                assertEquals(1,it.ledger().unclaimed())
            }
            Repository(it).keep(d)
        }
        open().useTestDb {
            val repo = Repository(it)
            assertEquals(d,repo.draft("new"))
            repo.save(d)
        }
        open().useTestDb {
            assertNull(it.ledger().draft("new"))
            assertEquals(2,it.ledger().count())
            assertEquals("₹",it.ledger().find(d.id)?.note)
        }
    }
}
