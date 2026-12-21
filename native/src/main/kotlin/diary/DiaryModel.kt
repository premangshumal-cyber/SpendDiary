package diary

import android.app.Application
import android.net.Uri
import androidx.lifecycle.*
import androidx.paging.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.*

enum class Screen { Loading, Recovery, Entry, Summary, History, Edit }
enum class Panel { Account, Backup, Reminder, Delete, Type, Restore, Empty, Privacy, Policy, Erase, Encrypt, Decrypt }
data class State(
    val screen: Screen = Screen.Loading,
    val day: LocalDate = LocalDate.now(),
    val month: String = day.toString().take(7),
    val last: String = "",
    val fresh: Draft = Draft(),
    val editing: Draft? = null,
    val panel: Panel? = null,
    val pending: Preview? = null,
    val removing: Expense? = null,
    val failure: String = "",
    val message: String? = null,
    val busy: Boolean = false,
    val refresh: Int = 0
) {
    val form get() = if (screen == Screen.Edit) checkNotNull(editing) else fresh
    val current get() = day.toString().take(7)
}

class DiaryApp : Application() {
    private val stores = mutableMapOf<String?,Repository>()
    @Synchronized fun diary(uid: String?): Repository = stores.getOrPut(uid) {
        Repository(DiaryDb.open(this,uid),uid)
    }
    val repository get() = diary(null)
}

class DiaryModel(private val app: Application, private val saved: SavedStateHandle) : AndroidViewModel(app) {
    val owner = Cloud.uid
    val repo = (app as DiaryApp).diary(owner)
    private val dao = repo.db.ledger()
    val pendingCount = dao.outstanding()
    val conflict = dao.conflict()
    val status = dao.watch("status")
    val complete = dao.watch("complete")
    val lastSync = dao.watch("last")
    val frozen = dao.watch("frozen")
    fun sync() = Cloud.schedule(app,owner)
    fun foreground() { Cloud.schedule(app,owner,true) }
    fun resolve(row: Replica, local: Boolean) = runIO("Record changed. Review again.", {
        repo.sync.resolve(row,local)
    }) { sync() }

    val guest = (app as DiaryApp).repository
    suspend fun transfer() = withContext(Dispatchers.IO) {
        val uid = checkNotNull(owner)
        val from = guest.db.ledger()
        check(dao.value("complete")!=null && guest.ready())
        // Claim before copy, so a crash cannot offer the same guest entry
        // to a second UID. Interrupted claims resume only under their owner.
        while (true) {
            Cloud.checkUser(uid)
            val batch = from.claims(uid).ifEmpty {
                guest.db.runInTransaction(java.util.concurrent.Callable {
                    from.guests().also { rows ->
                        rows.forEach { from.put(Setting("claimed/"+it.id,uid)) }
                    }
                })
            }
            if (batch.isEmpty()) break
            repo.db.runInTransaction {
                for (row in batch) {
                    if (repo.sync.import(row)==Import.Conflict) repo.sync.put("skipped","1")
                }
            }
            guest.db.runInTransaction {
                batch.forEach { from.put(Setting("claimed/"+it.id,"done/")) }
            }
        }
        repo.sync.put("import","done")
        sync()
    }
    private val writes = Mutex()
    private val mutable = MutableStateFlow(State())
    val state = mutable.asStateFlow()
    private val s get() = mutable.value
    private fun set(value: State) {
        mutable.value = value
        if (value.screen != Screen.Loading && value.screen != Screen.Recovery) {
            saved["route"] = value.screen.name
            saved["month"] = value.month
        }
    }

    data class Overview(val data: Summary? = null, val failed: Boolean = false)
    @OptIn(ExperimentalCoroutinesApi::class)
    val summary = state.map { if (it.screen == Screen.Summary) it.month to it.refresh else null }
        .distinctUntilChanged().mapLatest { key ->
            if (key == null) Overview()
            else try { withContext(Dispatchers.IO) { Overview(repo.summary(key.first)) } }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { Overview(failed=true) }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Overview())

    @OptIn(ExperimentalCoroutinesApi::class)
    val history = state.map { if (it.screen == Screen.History) it.month else null }
        .distinctUntilChanged().flatMapLatest { month ->
            if (month == null) flowOf(PagingData.empty()) else repo.history(month)
        }.cachedIn(viewModelScope)

    init {
        start()
        if (owner!=null) viewModelScope.launch {
            dao.watch("cursor").collect {
                val last = withContext(Dispatchers.IO) { repo.lastMonth() }
                set(s.copy(last=last,refresh=s.refresh+1))
            }
        }
    }

    // Serialize draft persistence and commits. The commit removes its draft
    // within the same transaction, even if the UI never gets its callback.
    private fun <T> runIO(error: String, work: () -> T, success: (T) -> Unit = {}) {
        if (s.busy) return
        set(s.copy(busy=true))
        viewModelScope.launch {
            try {
                val result = writes.withLock { withContext(Dispatchers.IO) { work() } }
                set(s.copy(busy=false))
                success(result)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                set(s.copy(busy=false,message=if (e is TooLarge) "Export exceeds the safe file or amount limit." else error))
            }
        }
    }

    fun start() {
        if (s.busy) return
        set(s.copy(screen=Screen.Loading,busy=true,panel=null))
        viewModelScope.launch {
            try {
                val updated = withContext(Dispatchers.IO) {
                    app.cacheDir.listFiles()?.filter { it.name.startsWith("diary-") && it.extension == "tmp" }?.forEach { it.delete() }
                    repo.resetStage()
                    if (repo.ready()) false else if (owner == null && Legacy.isUpdate(app)) true
                    else { repo.cleanInstall(); false }
                }
                if (updated) Legacy.migrate(app,repo)
                if (owner!=null) foreground()
                val month = saved.get<String>("month") ?: s.current
                val prior = saved.get<String>("route")
                val data = withContext(Dispatchers.IO) {
                    val edit = repo.draft("edit")
                    val screen = when {
                        edit != null -> Screen.Edit
                        prior == "History" || prior == "Edit" -> Screen.History
                        prior == "Summary" -> Screen.Summary
                        else -> Screen.Entry
                    }
                    State(screen=screen,month=month,last=repo.lastMonth(),fresh=repo.draft("new") ?: Draft(),
                        editing=edit,panel=if (repo.due(YearMonth.now().toString())) Panel.Reminder else null)
                }
                set(data.copy(message=if (updated) "Previous diary checked and transferred" else s.message))
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                set(s.copy(screen=Screen.Recovery,busy=false,failure=(e as? Recovery)?.reason ?: "storage or validation"))
            }
        }
    }

    fun today(day: LocalDate) {
        if (day == s.day) return
        val changed = s.current != day.toString().take(7)
        val month = if (s.month == s.current) day.toString().take(7) else s.month
        set(s.copy(day=day,month=month))
        if (changed && s.screen !in listOf(Screen.Loading,Screen.Recovery)) viewModelScope.launch {
            if (runCatching { withContext(Dispatchers.IO) { repo.due(s.current) } }.getOrDefault(false)
                && s.panel == null && !s.busy) panel(Panel.Reminder)
        }
    }

    private var selectedFile: Uri? = null
    private fun document(uri: Uri) = uri.scheme == "content" && !uri.authority.isNullOrEmpty()

    fun chooseSecure(uri: Uri?, writing: Boolean) {
        if (uri == null || s.busy) return
        if (!document(uri)) return notify("Choose a file in the Android document picker")
        selectedFile = uri
        panel(if (writing) Panel.Encrypt else Panel.Decrypt)
    }

    fun protectedFile(password: CharArray, writing: Boolean) {
        val file = selectedFile
        if (file == null || s.busy || s.panel != (if (writing) Panel.Encrypt else Panel.Decrypt)) {
            password.fill('\u0000')
            return
        }
        runIO(if (writing) "Could not verify the backup. Choose another file and retry."
            else "Cannot open file. Check the passphrase and backup. Nothing restored.", {
            try {
                if (writing) {
                    repo.export(app.contentResolver,file,app.cacheDir,null,password)
                    null
                } else checkNotNull(app.contentResolver.openInputStream(file)).use { input ->
                    ProtectedBackup.decrypt(input,password).use(repo::preview)
                }
            } finally { password.fill('\u0000') }
        }) { preview ->
            selectedFile = null
            set(if (preview == null) s.copy(panel=null,message="Encrypted backup verified")
                else s.copy(panel=Panel.Restore,pending=preview))
        }
    }
    fun panel(panel: Panel?) {
        if (s.busy) return
        if (panel != Panel.Encrypt && panel != Panel.Decrypt) selectedFile = null
        if (panel == null && s.pending != null) runIO("Could not clear preview", { repo.resetStage() })
        set(s.copy(panel=panel,pending=null,removing=null))
    }
    fun notify(message: String?) = set(s.copy(message=message))
    fun defer() = runIO("Could not save reminder", { repo.defer() }) { panel(null) }
    fun confirmEmpty() = runIO("Could not start. Retry recovery.", {
        repo.resetStage()
        repo.cleanInstall()
    }) { start() }

    private fun persist(d: Draft) {
        viewModelScope.launch {
            try { writes.withLock { withContext(Dispatchers.IO) { repo.keep(d) } } }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { notify("Draft could not be stored. Check device storage.") }
        }
    }
    fun change(action: (Draft) -> Draft) {
        if (s.busy || s.screen !in listOf(Screen.Entry,Screen.Edit)) return
        val d = action(s.form)
        if (d == s.form) return
        set(if (s.screen == Screen.Edit) s.copy(editing=d) else s.copy(fresh=d))
        persist(d)
    }
    fun save() {
        if (s.busy || s.screen !in listOf(Screen.Edit,Screen.Entry)) return
        val d = s.form
        when {
            paise(d.input) == 0L -> notify("Enter an amount above ₹0")
            d.category.isEmpty() -> notify("Choose a category")
            d.payment.isEmpty() -> notify("Choose how you paid")
            (d.date ?: "") > LocalDate.now().toString() -> notify("Choose today or an earlier date")
            else -> runIO("Could not save. Check storage or reopen the entry and retry.",
                { repo.save(d) }) { date ->
                sync()
                val base = s.copy(month=date.take(7),last=maxOf(s.last,date.take(7)),refresh=s.refresh+1)
                set(if (d.slot == "edit") base.copy(screen=Screen.History,editing=null,message="Expense updated")
                    else base.copy(fresh=Draft(),message="Expense saved"))
            }
        }
    }
    fun back() {
        if (s.busy) return
        if (s.panel != null) { panel(null); return }
        when (s.screen) {
            Screen.Summary -> set(s.copy(screen=Screen.Entry,month=s.current))
            Screen.History -> set(s.copy(screen=Screen.Summary))
            Screen.Edit -> runIO("Could not close edit",{ repo.cancelEdit() }) {
                set(s.copy(screen=Screen.History,editing=null))
            }
            else -> Unit
        }
    }
    fun navigate(screen: Screen) { if (!s.busy) set(s.copy(screen=screen)) }
    fun move(by: Long) {
        val target = YearMonth.parse(s.month).plusMonths(by).toString()
        if (!s.busy && target in "1000-01"..maxOf(s.last,s.current) && target.length == 7) set(s.copy(month=target))
    }
    fun edit(e: Expense) {
        if (s.busy) return
        val draft = e.edit()
        set(s.copy(screen=Screen.Edit,editing=draft))
        persist(draft)
    }
    fun remove(e: Expense) = set(s.copy(removing=e,panel=Panel.Delete))
    fun delete() {
        val row = s.removing ?: return
        runIO("Could not delete. Reopen the entry and retry.",{ repo.delete(row) }) {
            sync()
            set(s.copy(removing=null,panel=null,message="Expense deleted",refresh=s.refresh+1))
        }
    }

    fun rememberMonth() { saved["export"] = s.month }
    fun export(uri: Uri?, excel: Boolean) {
        if (uri == null) return
        if (!document(uri)) return notify("Choose a document in the Android file picker")
        val month = if (excel) saved.get<String>("export") ?: return notify("Select the month again") else null
        runIO("File could not be saved and verified. Check storage and retry.",{
            repo.export(app.contentResolver,uri,app.cacheDir,month)
        }) { set(s.copy(panel=null,message=if (excel) "Excel file saved" else "Backup saved")) }
    }
    fun read(uri: Uri?) {
        if (uri == null) return
        if (!document(uri)) return notify("Choose a document in the Android file picker")
        runIO("Invalid, empty or unreadable backup. Limit 100 MiB. Nothing changed.", {
            checkNotNull(app.contentResolver.openInputStream(uri)).use(repo::preview)
        }) { set(s.copy(panel=Panel.Restore,pending=it)) }
    }
    fun restore() {
        val p = s.pending ?: return
        runIO("Restore failed. Nothing changed.",{ repo.restore(p) }) {
            sync()
            set(s.copy(panel=null,pending=null,refresh=s.refresh+1,
                message="Restored ${it.added} · Skipped ${it.skipped} · Conflicts ${it.conflicts}"))
            if (s.screen == Screen.Recovery) start()
            else viewModelScope.launch {
                val latest = withContext(Dispatchers.IO) { runCatching { repo.lastMonth() }.getOrNull() }
                if (latest != null) set(s.copy(last=latest))
            }
        }
    }

}
