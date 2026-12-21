package diary

import android.content.*
import android.os.Bundle
import android.widget.Toast
import androidx.fragment.app.FragmentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.*
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.activity.viewModels
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import diary.spend.R
import kotlinx.coroutines.delay
import java.time.*

class MainActivity : FragmentActivity() {
    private lateinit var privacy: Privacy
    override fun onUserInteraction() {
        super.onUserInteraction()
        if (::privacy.isInitialized) privacy.touch()
    }
    override fun onDestroy() {
        Cloud.auth?.removeAuthStateListener(listener)
        privacy.dispose()
        super.onDestroy()
    }
    private val model by viewModels<DiaryModel>()
    private var stale by mutableStateOf(false)
    private val listener = com.google.firebase.auth.FirebaseAuth.AuthStateListener { auth ->
        if (!isDestroyed && !isFinishing && !stale && model.owner != auth.currentUser?.uid) {
            stale = true
            model.owner?.let { Cloud.stop(this,it) }
            startActivity(Intent(this,MainActivity::class.java).addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            finish()
        }
    }
    private val clock = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = model.today(LocalDate.now())
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        privacy = Privacy(this)
        enableEdgeToEdge(SystemBarStyle.light(0,0), SystemBarStyle.light(0,0))
        Cloud.auth?.addAuthStateListener(listener)
        setContent {
            if (stale || model.owner != Cloud.uid) return@setContent
            val state by model.state.collectAsStateWithLifecycle()
            val blue = state.screen == Screen.Summary || state.screen == Screen.History
            SideEffect {
                androidx.core.view.WindowCompat.getInsetsController(window,window.decorView)
                    .isAppearanceLightStatusBars = !blue
            }
            CompositionLocalProvider(LocalPrivacy provides privacy) {
                Diary(state,model)
            }
        }
    }
    override fun onStart() {
        super.onStart()
        ContextCompat.registerReceiver(this,clock,IntentFilter().apply {
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_TIME_TICK)
        },ContextCompat.RECEIVER_NOT_EXPORTED)
    }
    override fun onResume() {
        super.onResume()
        model.today(LocalDate.now())
        model.foreground()
    }
    override fun onStop() {
        privacy.stop()
        unregisterReceiver(clock)
        super.onStop()
    }
}

val Blue = Color(0xff1d40bb)
val Ink = Color(0xff14171f)
val Muted = Color(0xff5f6167)
val Line = Color(0xffe5e7e9)
val Tile = Color(0xfff3f5f7)
val Paper = Color.White
val Corner = RoundedCornerShape(14.dp)
val Plex = FontFamily(Font(R.font.plex_400),Font(R.font.plex_500,FontWeight.Medium),
    Font(R.font.plex_600,FontWeight.SemiBold))
val Semi = FontWeight.SemiBold
val Medium = FontWeight.Medium
val LocalSide = compositionLocalOf { 24.dp }

fun typeStyle(size: Int, weight: FontWeight = FontWeight.Normal, color: Color = Ink) =
    TextStyle(fontFamily=Plex,fontWeight=weight,color=color,fontSize=size.sp,
        fontFeatureSettings="tnum",lineHeight=(size*1.3).sp)

@Composable
fun Label(text: String, size: Int = 15, color: Color = Ink, weight: FontWeight = FontWeight.Normal,
          modifier: Modifier = Modifier, align: TextAlign = TextAlign.Start) {
    BasicText(text,modifier,style=typeStyle(size,weight,color).copy(textAlign=align))
}

@Composable
fun Fit(text: String, size: Int, color: Color, weight: FontWeight, align: TextAlign = TextAlign.Start,
        modifier: Modifier = Modifier.fillMaxWidth()) {
    BasicText(text,modifier,style=typeStyle(size,weight,color).copy(textAlign=align),
        autoSize=TextAutoSize.StepBased(10.sp,size.sp,0.5.sp),maxLines=1)
}

@Composable
fun Action(title: String, outline: Boolean = false, enabled: Boolean = true, click: () -> Unit) {
    val box = Modifier.fillMaxWidth().heightIn(min=if (outline) 52.dp else 54.dp).clip(Corner)
    Box((if (outline) box.border(1.dp,Ink,Corner) else box.background(Ink))
        .clickable(enabled=enabled,role=Role.Button,onClick=click).padding(6.dp),Alignment.Center) {
        Label(title,if (outline) 15 else 16,if (outline) Ink else Paper,Semi,align=TextAlign.Center)
    }
}
@Composable
fun Link(title: String, color: Color = Blue, click: () -> Unit) {
    Box(Modifier.heightIn(min=44.dp).clickable(role=Role.Button,onClick=click).padding(horizontal=6.dp),Alignment.Center) {
        Label(title,13,color,Medium,align=TextAlign.Center)
    }
}

@Composable
fun Field(value: String, hint: String, limit: Int, height: Int, done: () -> Unit, change: (String) -> Unit) {
    BasicTextField(value,{ if (it.length <= limit) change(it) },
        Modifier.fillMaxWidth().semantics { contentDescription = hint },
        singleLine=true,textStyle=typeStyle(14),keyboardOptions=KeyboardOptions(imeAction=ImeAction.Done),
        keyboardActions=KeyboardActions(onDone={ done() }),decorationBox={ field ->
            Column {
                Box(Modifier.fillMaxWidth().heightIn(min=(height-1).dp),Alignment.CenterStart) {
                    if (value.isEmpty()) Label(hint,14,Color(0xff777777))
                    field()
                }
                HorizontalDivider(color=Line)
            }
        })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheet(title: String, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(onDismissRequest=close,sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true),
        containerColor=Paper,scrimColor=Color(0xff6a6f79),shape=RoundedCornerShape(topStart=24.dp,topEnd=24.dp),
        dragHandle=null,sheetMaxWidth=520.dp) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding()
            .padding(horizontal=LocalSide.current,vertical=24.dp)) {
            Label(title,22,Ink,Semi)
            content()
        }
    }
}

@Composable
fun Diary(s: State, vm: DiaryModel) {
    val context = LocalContext.current
    // Keep the launcher registrations alive while the system picker backgrounds the app.
    // Never read or write a returned document until the diary is unlocked again.
    val privacy = LocalPrivacy.current
    var pendingDocument by remember { mutableStateOf<(() -> Unit)?>(null) }
    val json = rememberLauncherForActivityResult(CreateDocument("application/json")) { uri ->
        pendingDocument = { vm.export(uri,false) }
    }
    val excel = rememberLauncherForActivityResult(CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")) { uri ->
        pendingDocument = { vm.export(uri,true) }
    }
    val open = rememberLauncherForActivityResult(OpenDocument()) { uri -> pendingDocument = { vm.read(uri) } }
    val encryptedOut = rememberLauncherForActivityResult(CreateDocument("application/octet-stream")) { uri ->
        pendingDocument = { vm.chooseSecure(uri,true) }
    }
    val encryptedIn = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        pendingDocument = { vm.chooseSecure(uri,false) }
    }
    if (privacy.locked) {
        Locked(privacy)
        return
    }
    LaunchedEffect(pendingDocument) {
        if (!privacy.locked) {
            val deliver = pendingDocument
            pendingDocument = null
            deliver?.invoke()
        }
    }
    if (vm.owner!=null) {
        val frozen by vm.frozen.collectAsStateWithLifecycle("checking")
        if (frozen=="checking") return
        if (frozen!=null) {
            Account(vm,true)
            return
        }
        ImportPrompt(vm,s)
    }
    fun pick(block: () -> Unit) {
        try { block() } catch (_: Exception) { vm.notify("Document picker unavailable") }
    }
    fun restore() = pick { open.launch(arrayOf("application/json","text/plain","application/octet-stream")) }
    LaunchedEffect(s.message) {
        s.message?.let {
            Toast.makeText(context,it,Toast.LENGTH_LONG).show()
            vm.notify(null)
        }
    }
    BackHandler(s.busy || s.panel != null || s.screen in listOf(Screen.Edit,Screen.History,Screen.Summary)) { vm.back() }
    MaterialTheme(colorScheme=lightColorScheme(primary=Blue,surface=Paper,onSurface=Ink,background=Paper)) {
        val overview = s.screen == Screen.Summary || s.screen == Screen.History
        Box(Modifier.fillMaxSize().background(if (overview) Blue else Paper).statusBarsPadding()
            .background(Paper).navigationBarsPadding().displayCutoutPadding().imePadding(),Alignment.TopCenter) {
            BoxWithConstraints(Modifier.widthIn(max=520.dp).fillMaxSize()) {
                val pad = when { maxWidth < 333.dp -> 12.dp; maxWidth < 370.dp -> 16.dp; else -> 24.dp }
                CompositionLocalProvider(LocalSide provides pad) {
                    when (s.screen) {
                        Screen.Loading -> Box(Modifier.fillMaxSize(),Alignment.Center) { Wordmark() }
                        Screen.Recovery -> Column(Modifier.verticalScroll(rememberScrollState()).padding(pad),
                            verticalArrangement=Arrangement.spacedBy(14.dp)) {
                            Label("Recover previous diary",20,Ink,Semi)
                            Label("Could not confirm the previous diary (${s.failure}). The original data has been kept. Retry or choose a verified JSON backup. Do not uninstall or clear storage.")
                            Action("Retry",enabled=!s.busy) { vm.start() }
                            Action("Restore from file",true,!s.busy) { restore() }
                            Link("Restore encrypted backup") { if (!s.busy) pick { encryptedIn.launch(arrayOf("*/*")) } }
                            if (s.failure == "absent") Link("My previous diary was empty") { vm.panel(Panel.Empty) }
                        }
                        Screen.Entry, Screen.Edit -> key(s.screen) { Entry(s,vm,maxHeight) }
                        Screen.Summary, Screen.History -> OverviewScreen(s,vm) {
                            vm.rememberMonth()
                            pick { excel.launch("SpendDiary_${s.month}.xlsx") }
                        }
                    }
                    key(s.panel) {
                        if (s.panel == Panel.Account) Account(vm,false)
                        else if (s.panel == Panel.Type) TypeSheet(s.form,vm)
                        else if (s.panel != null) Options(s,vm,{ restore() },{
                            pick { encryptedOut.launch("SpendDiary_${s.day}.sdiary") }
                        },{
                            pick { encryptedIn.launch(arrayOf("*/*")) }
                        }) {
                            pick { json.launch("SpendDiary_backup_${s.day}.json") }
                        }
                    }
                    if (s.busy && s.panel == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun Options(s: State, vm: DiaryModel, open: () -> Unit, encrypt: () -> Unit, decrypt: () -> Unit, backup: () -> Unit) {
    val title = when (s.panel) {
        Panel.Privacy -> "Privacy & security"
        Panel.Policy -> "Privacy policy"
        Panel.Erase -> "Erase this diary?"
        Panel.Encrypt -> "Encrypt backup"
        Panel.Decrypt -> "Open encrypted backup"
        Panel.Restore -> "Restore backup?"
        Panel.Delete -> "Delete expense?"
        Panel.Reminder -> "Monthly backup"
        Panel.Empty -> "Start empty?"
        else -> "Backup & restore"
    }
    Sheet(title,{ vm.panel(null) }) {
        Column(Modifier.padding(top=14.dp),verticalArrangement=Arrangement.spacedBy(14.dp),
            horizontalAlignment=Alignment.CenterHorizontally) {
            when (s.panel) {
                Panel.Privacy -> PrivacyOptions(vm)
                Panel.Policy -> Policy()
                Panel.Erase -> {
                    Label("Permanently erase ALL accounts on this device including unsynced changes. Cloud copies remain. This removes all local expenses, drafts, settings and retained upgrade data. The app will close. Exported files, other installations and browser data remain separate.")
                    Action("Back up first") { vm.panel(Panel.Backup) }
                    val privacy = LocalPrivacy.current
                    var confirmed by remember { mutableStateOf(false) }
                    if (!confirmed) Link("Continue to final confirmation") { confirmed = true }
                    else Action("Permanently erase local data",true,!s.busy) { privacy.erase() }
                }
                Panel.Encrypt,Panel.Decrypt -> PasswordForm(vm,s.panel == Panel.Encrypt,s.busy)
                Panel.Reminder -> {
                    Label("Save a private copy of your expenses in case your phone data is lost.",color=Muted)
                    Action("Backup & restore") { vm.panel(Panel.Backup) }
                    Link("Remind me next month") { vm.defer() }
                }
                Panel.Backup -> {
                    Label("Selected diary only. The JSON backup includes all months and notes. JSON and Excel files are unencrypted. Keep them private.",color=Muted)
                    Action("Back up all expenses",enabled=!s.busy,click=backup)
                    Action("Restore from file",true,!s.busy,open)
                    Action("Create encrypted backup",true,!s.busy,encrypt)
                    Link("Restore encrypted backup",click=decrypt)
                    Link("Privacy & security") { vm.panel(Panel.Privacy) }
                }
                Panel.Restore -> {
                    Label("Destination: ${Cloud.auth?.currentUser?.email ?: "Guest on this phone"}. Checked ${s.pending?.count} entries. Only missing entries will be added. Existing entries stay as they are. Guest restore can bring back deleted entries. Cloud deletions and conflicts are skipped. Only import a file belonging to this diary.",color=Muted)
                    Action("Restore missing entries",enabled=!s.busy) { vm.restore() }
                }
                Panel.Delete -> s.removing?.let {
                    Label("${it.title()} · ${money(it.paise)} · ${it.date}",color=Muted)
                    Action("Delete expense",enabled=!s.busy) { vm.delete() }
                }
                Panel.Empty -> {
                    Label("Continue only if you have no previous expenses. Automatic recovery will stop. You can still restore a JSON backup.")
                    Action("Confirm empty diary",enabled=!s.busy) { vm.confirmEmpty() }
                }
                else -> Unit
            }
            if (s.busy) LinearProgressIndicator()
            else if (s.panel != Panel.Reminder) Link(if (s.panel == Panel.Backup) "Close" else "Cancel") { vm.panel(null) }
        }
    }
}
