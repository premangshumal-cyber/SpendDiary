package diary

import android.util.Base64
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.Source
import kotlinx.coroutines.*
import kotlinx.coroutines.tasks.await
import org.junit.Test
import java.time.LocalDate

/** Synthetic Firebase emulator identities. Never copied into application sources. */
class CloudDevice {
    @Test fun serverRoundTrip() = runBlocking {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as DiaryApp
        check(app.packageName=="in.premangshu.spenddiary.trial")
        check(FirebaseApp.getInstance().options.projectId=="demo-spenddiary")
        val auth = checkNotNull(Cloud.auth)
        auth.useEmulator("127.0.0.1",9099)
        Cloud.store.useEmulator("127.0.0.1",8080)
        fun credential(tag: String): com.google.firebase.auth.AuthCredential {
            val now = System.currentTimeMillis()/1000
            fun b(s: String) = Base64.encodeToString(s.toByteArray(),Base64.NO_WRAP or Base64.URL_SAFE or Base64.NO_PADDING)
            val header = b("""{"alg":"none","typ":"JWT"}""")
            val payload = b("""{"iss":"https://accounts.google.com","aud":"demo","sub":"$tag","email":"$tag@example.invalid","email_verified":true,"iat":$now,"exp":${now+3600}}""")
            return GoogleAuthProvider.getCredential("$header.$payload.",null)
        }
        suspend fun login(tag: String): Repository {
            auth.signInWithCredential(credential(tag)).await()
            return app.diary(checkNotNull(auth.uid)).also { if (!it.ready()) it.cleanInstall() }
        }
        suspend fun runWorker(r: Repository) {
            val wm = WorkManager.getInstance(app)
            val request = OneTimeWorkRequestBuilder<DiaryWorker>().setInputData(workDataOf("owner" to r.uid)).build()
            wm.enqueue(request).result.get()
            withTimeout(60000) {
                while (true) {
                    val state = checkNotNull(wm.getWorkInfoById(request.id).get()).state
                    if (state.isFinished) {
                        check(state==WorkInfo.State.SUCCEEDED)
                        break
                    }
                    delay(150)
                }
            }
            check(r.db.ledger().remaining()==0 && r.db.ledger().value("complete")=="1")
        }
        val phase = InstrumentationRegistry.getArguments().getString("diaryPhase")
        if (phase=="restore") {
            check(auth.currentUser==null)
            check(app.databaseList().none { it.startsWith("account-") })
        }
        val a = login("alpha")
        val dao = a.db.ledger()
        val day = LocalDate.parse("2026-12-21")
        val food = Draft(id="lunch",input="250.50",category="Food",type="Lunch",payment="Saving",note="চা")
        val bus=food.copy(id="bus",input="120",category="Travel",type="Bus",payment="Cash")
        val old=food.copy(id="old",input="0.01")
        val expected=listOf(bus.expense(day,101),food.expense(day,100),old.expense(day.minusMonths(1),103))
        if (phase!="restore") {
            a.save(food,day,100)
            a.save(bus,day,101)
            a.save(food.copy(id="extra",input="4"),day,102)
            a.save(old,day.minusMonths(1),103)
            runWorker(a)
            a.save(checkNotNull(dao.find("extra")).edit().copy(note="edited"),day,104)
            runWorker(a)
            a.delete(checkNotNull(dao.find("extra")))
            runWorker(a)
            check(dao.next("")==expected)
            val server = Cloud.expenses(checkNotNull(a.uid)).get(Source.SERVER).await()
            check(server.size()==4 && server.documents.single { it.id=="e_extra" }.getBoolean("deleted")==true)
            a.save(food.copy(id="never-sent"),day,105)
            check(dao.remaining()==1)
            if (phase=="seed") return@runBlocking
            a.db.runInTransaction {
                dao.wipeExpenses()
                dao.wipeReplicas()
                dao.wipeSettings()
            }
            a.cleanInstall()
        }
        check(dao.count()==0 && dao.value("cursor")==null)
        runWorker(a)
        check(dao.next("")==expected)
        auth.signOut()
        val other = login("beta")
        runWorker(other)
        check(other.db.ledger().count()==0 && other.uid!=a.uid)
        auth.signOut()
        check(login("alpha").uid==a.uid)
        repeat(2) { runWorker(a) }
        check(dao.next("")==expected && a.summary("2026-12").total==37050L && a.summary("2026-11").total==1L)
        check(dao.find("never-sent")==null && dao.find("extra")==null)
        val user = checkNotNull(auth.currentUser)
        user.reauthenticate(credential("alpha")).await()
        user.getIdToken(true).await()
        check(auth.uid==a.uid && dao.next("")==expected)
        Cloud.erase(a,app.repository)
        check(dao.count()==0 && auth.currentUser==null)
    }
}
