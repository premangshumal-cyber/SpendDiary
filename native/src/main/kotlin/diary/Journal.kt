package diary

import androidx.room.*
import java.util.UUID

// One immutable in-flight operation per id. Expense holds the latest desired
// state. If a user edits during a send, ack atomically queues the successor.
@Entity(indices=[Index("conflict","op")])
data class Replica(
    @PrimaryKey val id: String,
    val revision: Long = 0,
    val op: String = "",
    @Embedded(prefix="payload_") val payload: Expense? = null,
    val conflict: Boolean = false,
    val deleted: Boolean = false
)
data class Remote(val id: String, val revision: Long, val op: String, val row: Expense?)
enum class Import { Added, Same, Conflict }

class Journal(private val db: DiaryDb) {
    private val dao = db.ledger()
    fun put(key: String, value: String) = dao.put(Setting(key,value))

    // Caller owns the same transaction that writes Expense.
    fun changed(id: String) {
        check(dao.value("frozen")==null)
        val prior = dao.replica(id) ?: Replica(id)
        check(!prior.deleted && !prior.conflict)
        if (prior.op.isEmpty()) {
            dao.track(prior.copy(op=UUID.randomUUID().toString(),payload=dao.find(id)))
        }
        put("status","Saved on this device")
    }
    fun import(row: Expense): Import {
        row.checked()
        val existing = dao.find(row.id)
        if (existing == row) return Import.Same
        if (existing != null || dao.replica(row.id) != null) return Import.Conflict
        dao.add(row)
        changed(row.id)
        return Import.Added
    }

    // A page and its cursor, or a set of server acknowledgements, commit together.
    fun applyPage(rows: List<Remote>, cursor: String? = null) = db.runInTransaction {
        check(dao.value("frozen")==null)
        for (r in rows) {
            require(r.row == null || r.row.checked().id == r.id)
            val old = dao.replica(r.id) ?: Replica(r.id)
            if (old.revision >= r.revision) continue
            val local = dao.find(r.id)
            val confirmed = Replica(r.id,r.revision,deleted=r.row==null)
            if (!old.conflict && old.op.isNotEmpty() && old.op == r.op &&
                old.revision+1 == r.revision && old.payload == r.row) {
                dao.track(confirmed)
                if (local != r.row) changed(r.id)
                continue
            }
            // Materialise the server version, including deletion. Keep the
            // competing local version separately until an explicit decision.
            val desired = if (old.conflict) old.payload else local
            if (old.op.isNotEmpty() && desired != r.row)
                dao.track(confirmed.copy(op=old.op,payload=desired,conflict=true))
            else dao.track(confirmed)
            if (r.row == null) local?.let { dao.delete(it) }
            else if (local == null) dao.add(r.row) else dao.update(r.row)
        }
        if (cursor != null) put("cursor",cursor)
    }

    fun resolve(review: Replica, useLocal: Boolean) = db.runInTransaction {
        check(review.conflict && dao.replica(review.id)==review && dao.value("frozen")==null)
        dao.track(Replica(review.id,review.revision,deleted=review.deleted))
        if (useLocal) {
            val row = review.payload
            if (review.deleted) {
                check(import(checkNotNull(row).copy(id=UUID.randomUUID().toString()))==Import.Added)
            } else {
                val current = checkNotNull(dao.find(review.id))
                if (row == null) dao.delete(current)
                else dao.update(row.copy(created=current.created,updated=maxOf(row.updated,current.updated+1)).checked())
                changed(review.id)
            }
        }
    }

    fun wipe() = db.runInTransaction {
        dao.wipeExpenses()
        dao.discard()
        dao.wipeDrafts()
        dao.wipeReplicas()
        dao.wipeSettings()
        put("frozen","deleted")
    }
}
