package diary

import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.activity.compose.LocalActivity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.credentials.*
import androidx.credentials.exceptions.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.google.android.libraries.identity.googleid.*
import com.google.firebase.auth.*
import diary.spend.R
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import java.net.URL
import java.text.DateFormat
import java.util.Date
import javax.net.ssl.HttpsURLConnection

@Composable
fun Profile(vm: DiaryModel) {
    val user = Cloud.auth?.currentUser
    val photo by produceState<ImageBitmap?>(null,user?.uid) {
        val url = user?.photoUrl ?: return@produceState
        if (url.scheme!="https" || url.host?.endsWith(".googleusercontent.com")!=true) return@produceState
        value = withContext(Dispatchers.IO) {
            runCatching {
                val connection = URL(url.toString()).openConnection() as HttpsURLConnection
                connection.apply {
                    connectTimeout=4000
                    readTimeout=4000
                    instanceFollowRedirects=false
                    useCaches=false
                }
                try {
                    check(connection.contentLength in 1..524288)
                    val bytes = connection.inputStream.use { input ->
                        ByteArray(connection.contentLength).also { java.io.DataInputStream(input).readFully(it) }
                    }
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds=true }
                    BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
                    check(bounds.outWidth in 1..1024 && bounds.outHeight in 1..1024)
                    BitmapFactory.decodeByteArray(bytes,0,bytes.size)?.asImageBitmap()
                } finally { connection.disconnect() }
            }.getOrNull()
        }
    }
    Box(Modifier.size(48.dp).semantics { contentDescription="Diary account" }
        .clip(CircleShape).clickable(role=Role.Button) { vm.panel(Panel.Account) },Alignment.Center) {
        Box(Modifier.size(34.dp).clip(CircleShape).background(Tile),Alignment.Center) {
            if (photo!=null) Image(checkNotNull(photo),null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
            else if (user!=null) Label((user.displayName ?: user.email ?: "G").split(" ")
                .mapNotNull { it.firstOrNull() }.take(2).joinToString("").uppercase(),13,Blue,Semi)
            else Canvas(Modifier.size(24.dp)) {
                drawCircle(Blue,size.width*.18f,Offset(center.x,size.height*.3f))
                drawCircle(Blue,size.width*.34f,Offset(center.x,size.height*.93f))
            }
        }
    }
}

@Composable
fun ImportPrompt(vm: DiaryModel, state: State) {
    val complete by vm.complete.collectAsStateWithLifecycle(null)
    val decision by remember(vm) { vm.repo.db.ledger().watch("import") }.collectAsStateWithLifecycle("loading")
    if (state.screen != Screen.Entry || state.panel!=null || complete==null ||
        decision in listOf("loading","done","separate")) return
    val count by produceState(0,vm,decision) {
        value = withContext(Dispatchers.IO) {
            val dao = vm.guest.db.ledger()
            if (dao.claims(checkNotNull(vm.owner)).isNotEmpty()) -1 else dao.unclaimed()
        }
    }
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf(false) }
    fun decide(value: String) {
        scope.launch(Dispatchers.IO) { vm.repo.sync.put("import",value) }
    }
    if (count<0 || decision=="copy") {
        LaunchedEffect(error) {
            if (!error) try { vm.transfer() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { error=true }
        }
        if (error) Sheet("Import paused", { decide("separate") }) {
            Action("Retry") { error=false }
            Link("Keep remaining entries separate") { decide("separate") }
        }
        else Sheet("Copying guest expenses",{}) { LinearProgressIndicator() }
    } else if (count>0) Sheet("Import guest expenses?", { decide("separate") }) {
        Label("Copy $count guest expenses to ${Cloud.auth?.currentUser?.email}? The originals stay on this phone. Existing or deleted IDs will be skipped.")
        Action("Import into this account") {
            scope.launch(Dispatchers.IO) {
                try {
                    val uid = checkNotNull(vm.owner)
                    if (Cloud.uid==uid) {
                        vm.guest.claim(uid)
                        vm.repo.sync.put("import","copy")
                    }
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { error=true }
            }
        }
        if (error) Label("Unable to start import. Check storage and retry.")
        Link("Keep separate") { decide("separate") }
    }
}

private fun Expense?.describe() = this?.let {
    "${it.date} · ${it.title()} · ${money(it.paise)} · ${it.payment}\n${it.note}"
} ?: "Deleted"

@Composable
fun Account(vm: DiaryModel, frozen: Boolean) {
    val host = LocalActivity.current as MainActivity
    val user = Cloud.auth?.currentUser
    val scope = host.lifecycleScope
    val uid = vm.owner
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    val pending by vm.pendingCount.collectAsStateWithLifecycle(-1)
    val status by vm.status.collectAsStateWithLifecycle(null)
    val last by vm.lastSync.collectAsStateWithLifecycle(null)
    val complete by vm.complete.collectAsStateWithLifecycle(null)
    val conflict by vm.conflict.collectAsStateWithLifecycle(null)
    val skipped by remember(vm) { vm.repo.db.ledger().watch("skipped") }.collectAsStateWithLifecycle(null)
    fun close() { if (!busy && !frozen) vm.panel(null) }

    fun act(action: String) {
        if (busy) return
        if (Cloud.auth==null) {
            message="Google sign-in is unavailable in this build. Your guest diary works offline."
            return
        }
        busy=true
        message=""
        scope.launch {
            try {
                val auth = checkNotNull(Cloud.auth)
                val manager = CredentialManager.create(host)
                check(Cloud.uid==uid)
                if (action=="out") {
                    uid?.let { Cloud.stop(host,it) }
                    auth.signOut()
                    withContext(NonCancellable) { runCatching { manager.clearCredentialState(ClearCredentialStateRequest()) } }
                } else {
                    val option = GetSignInWithGoogleOption.Builder(host.getString(R.string.default_web_client_id)).build()
                    val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
                    val result = manager.getCredential(host,request).credential
                    check(result is CustomCredential && result.type==GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL)
                    val credential = GoogleAuthProvider.getCredential(GoogleIdTokenCredential.createFrom(result.data).idToken,null)
                    check(Cloud.uid==uid)
                    if (action=="verify") {
                        // Reauthentication must never silently switch the active local diary.
                        checkNotNull(user).reauthenticate(credential).await()
                        Cloud.checkUser(checkNotNull(uid))
                        user.getIdToken(true).await()
                        vm.sync()
                    } else if (action=="delete") {
                        checkNotNull(user).reauthenticate(credential).await()
                        Cloud.stop(host,checkNotNull(uid))
                        withContext(Dispatchers.IO+NonCancellable) {
                            Cloud.gate.withLock { Cloud.erase(vm.repo,vm.guest) }
                            runCatching { manager.clearCredentialState(ClearCredentialStateRequest()) }
                        }
                    } else {
                        auth.signInWithCredential(credential).await()
                        if (Cloud.uid==uid) vm.sync()
                    }
                }
            } catch (e: CancellationException) { throw e }
            catch (_: GetCredentialCancellationException) { message="Cancelled. Your diary is unchanged." }
            catch (_: NoCredentialException) { message="Add a Google account to this phone and retry." }
            catch (_: GetCredentialException) { message="Check Google Play services and sign-in configuration." }
            catch (_: Exception) {
                message=if (action=="delete") "Deletion incomplete. Reconfirm with this same account to resume."
                    else if (action=="verify") "Choose the same Google account to resume sync. Your local records are safe."
                    else "Check your internet connection and Google account configuration. Try again."
            } finally { busy=false; confirm="" }
        }
    }
    Sheet(if (frozen) "Account closed · finish deletion" else "Your diary",::close) {
        Column(Modifier.padding(top=14.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
            when {
                busy -> LinearProgressIndicator()
                uid==null -> {
                    Label("Sign in to sync privately and restore confirmed expenses on another phone. Guest records stay here unless you choose to import them. Back up before uninstalling.")
                    Action("Sign in with Google") { act("sign") }
                    Link("Continue without signing in") { close() }
                }
                confirm!="" -> {
                    if (confirm=="delete") {
                        Label("Permanently remove ${user?.email} from SpendDiary? All cloud expenses, pending changes and this account's local diary will be lost. Google, guest records and external backups are unaffected. A closure marker remains to block stale devices. Reauthenticate with the same account.")
                        Action("Delete my SpendDiary account") { act("delete") }
                    } else {
                        Label("The cloud diary stays intact. Pending changes stay on this phone for this account only and will be lost if you uninstall. Finish sync before leaving if possible.")
                        if (!frozen) Action("Sync first") { vm.sync(); confirm="" }
                        Action(if (confirm=="out") "Sign out and keep local changes" else "Choose another account",true) { act(confirm) }
                    }
                    Link("Cancel") { confirm="" }
                }
                else -> {
                    Label(user?.displayName.orEmpty(),18,Ink,Semi)
                    Label(user?.email.orEmpty(),14,Muted)
                    if (!frozen) {
                        val cm = host.getSystemService(ConnectivityManager::class.java)
                        val online = cm?.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)==true
                        val label = when {
                            conflict!=null -> "Review conflicting changes"
                            !online -> "Waiting for internet"
                            status?.startsWith("Sync failed")==true -> status.orEmpty()
                            complete==null -> status?.takeIf { it.startsWith("Restore") } ?: "Restore pending"
                            pending!=0 && status=="All changes synced" -> "Saved on this device"
                            else -> status ?: "Sync pending"
                        }
                        Label(label,16,Blue,Semi)
                        Label("Pending changes · ${if (pending<0) "…" else pending.toString()}\nLast successful sync · "+
                            (last?.toLongOrNull()?.let { DateFormat.getDateTimeInstance().format(Date(it)) } ?: "None"),14,Muted)
                        if (skipped!=null) Label("Guest import skipped conflicting IDs. The originals remain in Guest.")
                        conflict?.let { row ->
                            val server by produceState<Expense?>(null,row) {
                                value=withContext(Dispatchers.IO) { vm.repo.db.ledger().find(row.id) }
                            }
                            if (server!=null || row.deleted) {
                                Label("On this device · ${row.payload.describe()}\nCloud · ${server.describe()}")
                                Action("Use cloud version") { vm.resolve(row,false) }
                                Action(if (row.deleted) "Save local as a new expense" else "Use local version",true) { vm.resolve(row,true) }
                            }
                        }
                        if (status?.startsWith("Sync failed")==true) {
                            Action("Verify this Google account") { act("verify") }
                        }
                        Action("Sync now") { vm.sync() }
                        Link("Backup & restore") { vm.panel(Panel.Backup) }
                        Link("Export monthly Excel") { vm.panel(null); vm.navigate(Screen.Summary) }
                        Link("Switch account") { confirm="switch" }
                    }
                    Link("Sign out") { confirm="out" }
                    HorizontalDivider()
                    Link("Delete SpendDiary account",Color(0xff9c2424)) { confirm="delete" }
                }
            }
            if (message.isNotEmpty()) Label(message,14,Muted)
            if (!busy && !frozen && uid!=null) Link("Close") { close() }
        }
    }
}
