package diary

import android.content.Context
import androidx.paging.PagingSource
import androidx.room.*


@Entity
data class Setting(@PrimaryKey val name: String, val value: String)

@Entity(primaryKeys = ["id"])
data class Staged(@Embedded val record: Expense)

private const val RANGE = "date BETWEEN :month || '-01' AND :month || '-31'"
private const val ORDERED = "SELECT * FROM Expense WHERE $RANGE ORDER BY date DESC, created DESC, id DESC"

@Dao
interface Ledger {
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun store(draft: Draft)
    @Query("SELECT * FROM Draft WHERE slot=:slot") fun draft(slot: String): Draft?
    @Query("DELETE FROM Draft WHERE slot=:slot") fun clear(slot: String)
    @Query("SELECT MAX(date) FROM Expense") fun latest(): String?
    @Query("""SELECT * FROM Expense WHERE date BETWEEN :month || '-01' AND :month || '-31'
           AND (date < :d OR (date=:d AND (created < :t OR (created=:t AND id < :id))))
           ORDER BY date DESC, created DESC, id DESC LIMIT 256""")
    fun after(month: String,d: String,t: Long,id: String): List<Expense>
    @Query("SELECT * FROM Expense WHERE id=:id") fun find(id: String): Expense?
    @Insert fun add(row: Expense)
    @Update fun update(row: Expense): Int
    @Delete fun delete(row: Expense): Int
    @Query("SELECT count(*) FROM Expense") fun count(): Int
    @Query("SELECT * FROM Expense WHERE id > :after ORDER BY id LIMIT 256")
    fun next(after: String): List<Expense>
    @Query("SELECT category,payment,SUM(paise) AS subtotal FROM Expense WHERE $RANGE GROUP BY category,payment")
    fun totals(month: String): List<Bucket>
    @Query("$ORDERED LIMIT 2") fun recent(month: String): List<Expense>
    @Query(ORDERED) fun history(month: String): PagingSource<Int,Expense>
    @Query("$ORDERED LIMIT :size OFFSET :offset")
    fun page(month: String, size: Int, offset: Int): List<Expense>
    @Query("SELECT value FROM Setting WHERE name=:name") fun value(name: String): String?
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun put(setting: Setting)
    @Insert fun stage(rows: List<Staged>)
    @Query("DELETE FROM Staged") fun discard()
    @Query("SELECT COUNT(*) FROM Staged") fun stagedCount(): Int
    @Query("SELECT COUNT(*) FROM Staged s JOIN Expense e ON e.id=s.id")
    fun existing(): Int
    @Query("""SELECT COUNT(*) FROM Staged s JOIN Expense e ON e.id=s.id
        WHERE s.date!=e.date OR s.created!=e.created OR s.updated!=e.updated OR s.category!=e.category
        OR s.type!=e.type OR s.note!=e.note OR s.payment!=e.payment OR s.paise!=e.paise""")
    fun conflicts(): Int
    @Query("""INSERT INTO Expense(id,date,category,type,paise,payment,note,created,updated)
        SELECT id,date,category,type,paise,payment,note,created,updated FROM Staged s
        WHERE NOT EXISTS (SELECT 1 FROM Expense WHERE id=s.id)""")
    fun merge()
}

@Database(entities = [Expense::class, Setting::class, Staged::class, Draft::class], version = 2,
    autoMigrations = [AutoMigration(from = 1, to = 2)], exportSchema = true)
abstract class DiaryDb : RoomDatabase() {
    abstract fun ledger(): Ledger
    companion object {
        fun open(context: Context) = Room.databaseBuilder(context, DiaryDb::class.java, "diary.db").build()
    }
}
