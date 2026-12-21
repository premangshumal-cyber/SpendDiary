package diary

import android.content.ContentResolver
import android.net.Uri
import androidx.paging.*
import java.io.*
import java.time.LocalDate
import java.time.YearMonth
import java.util.concurrent.Callable
import java.util.UUID

data class ResultCounts(val added: Int, val skipped: Int, val conflicts: Int)
data class Preview(val token: String, val count: Int)

// Synchronous methods are invoked on IO. Only staging is writable during cutover.
class Repository(val db: DiaryDb, val uid: String? = null) {
    val sync = Journal(db)
    private fun enqueue(id: String) {
        if (uid != null) sync.changed(id)
    }
    private val dao = db.ledger()
    private fun <T> atomic(work: () -> T): T = db.runInTransaction(Callable { work() })
    fun claim(owner: String) = atomic {
        check(uid==null && ready())
        dao.capture(owner)
        dao.reserve(owner)
    }
    fun copyClaims(guest: Repository) {
        val owner = checkNotNull(uid)
        check(guest.uid==null && guest.ready() && dao.value("complete")!=null)
        while (true) {
            val batch = guest.dao.claims(owner)
            if (batch.isEmpty()) break
            atomic {
                for (entry in batch) {
                    if (sync.import(entry.original)==Import.Conflict) sync.put("skipped","1")
                }
            }
            guest.dao.finishClaims(batch)
        }
        sync.put("import","done")
    }
    private fun mark(value: String = YearMonth.now().toString()) = dao.put(Setting("backupMonth",value))
    private fun startReminder() { if (dao.value("backupMonth") == null) mark() }
    fun defer() = mark()
    fun due(month: String) = (dao.value("backupMonth") ?: "") < month && dao.count() > 0
    fun ready() = dao.value("cutover") != null
    fun lastMonth() = dao.latest()?.take(7) ?: ""
    fun summary(month: String) = atomic { Summary(month,dao.totals(month),dao.recent(month)) }
    fun history(month: String) = Pager(PagingConfig(pageSize=50, maxSize=250, enablePlaceholders=false)) {
        dao.history(month)
    }.flow

    fun draft(slot: String) = dao.draft(slot)
    fun keep(draft: Draft) = dao.store(draft)
    fun cancelEdit() = dao.clear("edit")

    fun save(d: Draft, today: LocalDate = LocalDate.now(), now: Long = System.currentTimeMillis()) = atomic {
        check(ready())
        val row = d.expense(today,now)
        val previous = dao.find(d.id)
        if (d.revision == 0L) {
            if (previous == null) {
                dao.add(row)
                startReminder()
            } else {
                // A replay is safe only for the original purchase.
                check(previous == row.copy(created=previous.created, updated=previous.created))
            }
        } else {
            check(previous?.updated == d.revision && previous.created == d.created)
            check(dao.update(row) == 1)
        }
        if (previous != row) enqueue(row.id)
        if (dao.draft(d.slot)?.id == d.id) dao.clear(d.slot)
        row.date
    }

    fun delete(row: Expense) = atomic {
        check(ready() && dao.find(row.id) == row && dao.delete(row) == 1)
        enqueue(row.id)
    }

    fun resetStage() = atomic {
        dao.discard()
        dao.put(Setting("preview",""))
    }

    fun preview(input: InputStream): Preview {
        resetStage()
        return atomic {
            Backup.read(input) { rows -> dao.stage(rows.map(::Staged)) }
            val count = dao.stagedCount()
            require(count > 0)
            val token = UUID.randomUUID().toString()
            dao.put(Setting("preview",token))
            Preview(token,count)
        }
    }

    fun restore(p: Preview) = atomic {
        check(p.token.isNotEmpty() && dao.value("preview") == p.token && dao.stagedCount() == p.count)
        if (uid != null) {
            var key = ""
            var added = 0
            var conflicts = 0
            while (true) {
                val batch = dao.staging(key)
                if (batch.isEmpty()) break
                for ((row) in batch) {
                    when (sync.import(row)) {
                        Import.Added -> added++
                        Import.Conflict -> conflicts++
                        Import.Same -> Unit
                    }
                    key = row.id
                }
            }
            if (added > 0) startReminder()
            resetStage()
            return@atomic ResultCounts(added,p.count-added-conflicts,conflicts)
        }
        val existing = dao.existing()
        val conflicts = dao.conflicts()
        val before = dao.count()
        dao.merge()
        check(dao.count() == before + p.count - existing)
        if (!ready()) {
            check(before == 0 && existing == 0 && dao.conflicts() == 0)
            dao.put(Setting("cutover","manual"))
        }
        if (p.count > existing) startReminder()
        resetStage()
        ResultCounts(p.count-existing,existing-conflicts,conflicts)
    }

    fun cleanInstall() = atomic {
        check(!ready() && dao.count() == 0 && dao.stagedCount() == 0)
        dao.put(Setting("cutover","new"))
    }

    fun stageLegacy(rows: List<Expense>) {
        check(!ready())
        dao.stage(rows.map { Staged(it.checked()) })
    }

    fun cutover(source: Audit, reminder: String?) = atomic {
        check(!ready() && dao.count() == 0 && dao.stagedCount() == source.count)
        dao.merge()
        check(dao.existing() == source.count && dao.conflicts() == 0)
        val actual = Audit()
        all().forEach(actual::add)
        check(actual == source)
        if (reminder != null) {
            require(YearMonth.parse(reminder).toString() == reminder)
            mark(reminder)
        }
        resetStage()
        dao.put(Setting("cutover","indexeddb"))
    }

    private fun all(): Sequence<Expense> = sequence {
        var key = ""
        while (true) {
            val rows = dao.next(key)
            if (rows.isEmpty()) break
            yieldAll(rows)
            key = rows.last().id
        }
    }

    private fun monthRows(month: String) = sequence {
        var rows = dao.page(month,256,0)
        while (rows.isNotEmpty()) {
            yieldAll(rows)
            val last = rows.last()
            rows = dao.after(month,last.date,last.created,last.id)
        }
    }

    fun snapshot(out: OutputStream, month: String?) = atomic {
        check(ready())
        if (month == null) Backup.write(out,all())
        else Excel.write(out,summary(month),monthRows(month))
    }

    // Finish the private snapshot before opening the provider. Verify its bytes
    // after close, including providers that silently truncate a write.
    fun export(resolver: ContentResolver, destination: Uri, cache: File, month: String?, password: CharArray? = null) {
        require(destination.scheme == ContentResolver.SCHEME_CONTENT && !destination.authority.isNullOrEmpty())
        require(password == null || month == null)
        val temp = File.createTempFile("diary-", ".tmp",cache)
        try {
            temp.outputStream().use { file ->
                if (password == null) snapshot(file,month)
                else ProtectedBackup.encrypt(file,password).use { snapshot(it,null) }
            }
            checkNotNull(resolver.openOutputStream(destination,"wt")).use { out ->
                temp.inputStream().use { it.copyTo(out) }
            }
            checkNotNull(resolver.openInputStream(destination)).buffered().use { actual ->
                temp.inputStream().buffered().use { expected ->
                    val buffer = ByteArray(16384)
                    val other = ByteArray(buffer.size)
                    val reader = DataInputStream(actual)
                    while (true) {
                        val n = expected.read(buffer)
                        if (n < 0) break
                        reader.readFully(other,0,n)
                        check(buffer.contentEquals(other))
                    }
                    check(reader.read() == -1)
                }
            }
            if (month == null) mark()
        } finally {
            temp.delete()
        }
    }
}

// Exact staged-vs-live comparison covers every column. Independently reconcile
// counts and integer amounts across each grouping against the reader's stream.
data class Audit(var count: Int = 0, var total: Long = 0, val groups: MutableMap<String,Long> = mutableMapOf()) {
    fun add(e: Expense) {
        count = Math.incrementExact(count)
        total = Math.addExact(total,e.paise)
        for (key in listOf(e.date.take(7),e.category,e.payment)) {
            groups[key] = Math.addExact(groups[key] ?: 0L,e.paise)
        }
    }
}
