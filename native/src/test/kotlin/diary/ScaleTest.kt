package diary

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*
import java.io.File
import java.time.LocalDate
import kotlin.system.measureNanoTime

// Diagnostic storage measurements only. No Android frame or end-to-end claims.
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class ScaleTest {
    @Test fun diskQueries() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val evidence = File("build/evidence").apply { mkdirs() }
        File(evidence,"room.csv").printWriter().use { csv ->
            csv.println("shape,count,operation,run,nanoseconds")
            for (busy in listOf(true,false)) {
                val shape = if (busy) "december" else "tenYears"
                val day = LocalDate.of(2026,12,21)
                val records = mutableListOf<Expense>()
                Backup.read(javaClass.getResourceAsStream("/summary-v1.json")!!) { records.addAll(it) }
                Room.databaseBuilder(ctx,DiaryDb::class.java,"$shape.db").allowMainThreadQueries().build().useTestDb { db ->
                    val repo = Repository(db)
                    val dao = db.ledger()
                    repo.cleanInstall()
                    var sum = 0L
                    var index = 0
                    for (size in listOf(0,100,1000,10000,100000)) {
                        db.runInTransaction {
                            val sql = db.openHelper.writableDatabase.compileStatement(
                                "INSERT INTO Expense(id,date,category,type,paise,payment,note,created,updated) VALUES (?,?,?,?,?,?,?,?,?)")
                            while (index < size) {
                                val i = index++
                                val r = records[i%8]
                                val date = if (busy) r.date else day.minusDays(i%3652L).toString()
                                if (date.startsWith("2026-12")) sum += r.paise
                                sql.bindString(1,"s$i")
                                sql.bindString(2,date)
                                sql.bindString(3,r.category)
                                sql.bindString(4,r.type)
                                sql.bindLong(5,r.paise)
                                sql.bindString(6,r.payment)
                                sql.bindString(7,"")
                                sql.bindLong(8,i+1L)
                                sql.bindLong(9,i+1L)
                                sql.executeInsert()
                            }
                            sql.close()
                        }
                        fun run(name: String, test: () -> Unit) {
                            repeat(9) { i -> csv.println("$shape,$size,$name,$i,${measureNanoTime(test)}") }
                        }
                        check(dao.count()==size)
                        run("summary") { check(repo.summary("2026-12").total==sum) }
                        run("page50") { check(dao.page("2026-12",50,0).size<=50) }
                        run("commit") { repo.save(Draft(input="0.01",category="Food",payment="Cash"),day) }
                        dao.page("2026-12",9,0).forEach { repo.delete(it) }
                        check(dao.count()==size && repo.summary("2026-12").total==sum)
                        csv.flush()
                    }
                }
            }
        }
    }
}
fun DiaryDb.useTestDb(action: (DiaryDb) -> Unit) { try { action(this) } finally { close() } }
