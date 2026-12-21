package diary

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class JournalTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val day = LocalDate.parse("2026-12-21")
    private val draft = Draft(category="Food",type="Lunch",input="250.50",payment="Saving",note="ভাত")
    private fun open(name: String) = Room.databaseBuilder(context,DiaryDb::class.java,name)
        .allowMainThreadQueries().build()

    @Test fun replayEditAndDeletion() {
        val original = draft.expense(day,100)
        val ack = open("A").let { db ->
            try {
                val r = Repository(db,"A")
                r.cleanInstall()
                r.save(draft,day,100)
                val item = db.ledger().pending().single()
                assertEquals(original,item.payload)
                Remote(item.id,1,item.op,item.payload)
            } finally { db.close() }
        }
        open("B").useTestDb {
            assertEquals(0,it.ledger().count())
            assertTrue(it.ledger().pending().isEmpty())
        }
        open("A").useTestDb {
            val r = Repository(it,"A")
            val dao = it.ledger()
            assertEquals(ack.op,dao.pending().single().op)
            r.save(original.edit().copy(note="edited"),day,101)
            repeat(2) { r.sync.applyPage(listOf(ack)) }
            val edit = dao.pending().single()
            assertEquals(1L,edit.revision)
            assertEquals("edited",edit.payload?.note)
            r.sync.applyPage(listOf(Remote(ack.id,2,"other",null)))
            assertNull(dao.find(ack.id))
            val conflict = dao.replica(ack.id)!!
            assertTrue(conflict.conflict)
            assertEquals(edit.payload,conflict.payload)
            r.sync.resolve(conflict,false)
            it.runInTransaction { assertEquals(Import.Conflict,r.sync.import(original)) }
            assertEquals(0,dao.count())
        }
    }

    @Test fun cleanRestoreAndBoundaries() {
        open("fresh").useTestDb {
            val r = Repository(it,"A")
            val a = draft.expense(day,100)
            val b = a.copy(id="bus",category="Travel",type="Bus",paise=12000,payment="Cash")
            val c = a.copy(id="paisa",date="2026-11-30",paise=1)
            val page = listOf(a,b,c).map { row -> Remote(row.id,1,"new",row) } + Remote("gone",3,"x",null)
            repeat(2) { r.sync.applyPage(page,"next") }
            assertEquals(37050L,r.summary("2026-12").total)
            assertEquals(1L,r.summary("2026-11").total)
            assertEquals(3,it.ledger().count())
            assertEquals("next",it.ledger().value("cursor"))
            assertTrue(it.ledger().pending().isEmpty())
        }
    }

    @Test fun consentIsAnExactSnapshotAcrossProcessDeath() {
        open("guest").useTestDb {
            val g = Repository(it)
            g.cleanInstall()
            g.save(draft,day,100)
            assertTrue(it.ledger().claims("A").isEmpty())
            assertEquals(1,it.ledger().unclaimed())
            g.claim("A")
            g.save(draft.copy(id="later"),day,110)
            assertEquals(1,it.ledger().unclaimed())
            assertTrue(it.ledger().claims("B").isEmpty())
        }
        open("guest").useTestDb { guest ->
            open("account").useTestDb { account ->
                val r = Repository(account,"A")
                r.cleanInstall()
                r.sync.put("complete","1")
                repeat(2) { r.copyClaims(Repository(guest)) }
                assertEquals(1,account.ledger().count())
                assertEquals(1,account.ledger().remaining())
                assertEquals(2,guest.ledger().count())
                assertNull(account.ledger().find("later"))
            }
        }
    }
}
