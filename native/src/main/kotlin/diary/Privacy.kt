package diary

import android.app.ActivityManager
import android.app.KeyguardManager
import android.content.Intent
import android.os.*
import android.provider.Settings
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.*
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.fragment.app.FragmentActivity
import diary.spend.R

internal class Privacy(private val host: FragmentActivity) {
    private val prefs = host.getSharedPreferences("screen",0)
    private val keyguard = checkNotNull(host.getSystemService(KeyguardManager::class.java))
    private val handler = Handler(Looper.getMainLooper())
    var enabled by mutableStateOf(prefs.getBoolean("lock",false))
        private set
    var shield by mutableStateOf(prefs.getBoolean("shield",false))
        private set
    var hidden by mutableStateOf(prefs.getBoolean("hidden",false))
        private set
    var locked by mutableStateOf(enabled)
        private set
    private var asking = false
    private val timeout = Runnable { lock() }
    private val credential = host.registerForActivityResult(StartActivityForResult()) {
        if (asking && it.resultCode == android.app.Activity.RESULT_OK) accepted() else asking = false
    }
    private val prompt = BiometricPrompt(host,ContextCompat.getMainExecutor(host),
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                if (asking) accepted()
            }
            override fun onAuthenticationError(code: Int, error: CharSequence) {
                if (!asking) return
                asking = false
                if (Build.VERSION.SDK_INT < 30 && code == BiometricPrompt.ERROR_NEGATIVE_BUTTON)
                    deviceUnlock()
                else info("Authentication cancelled or unavailable. Try again or use your screen lock.")
            }
        })

    init {
        // Ask Android to omit the recents image even when ordinary screenshots are allowed.
        if (Build.VERSION.SDK_INT >= 33) host.setRecentsScreenshotEnabled(false)
        applyShield()
    }
    private fun info(text: String) = Toast.makeText(host,text,Toast.LENGTH_LONG).show()
    private fun applyShield() {
        if (shield || locked) host.window.addFlags(FLAG_SECURE) else host.window.clearFlags(FLAG_SECURE)
    }
    fun changeShield(on: Boolean) {
        shield = on
        prefs.edit { putBoolean("shield",on) }
        applyShield()
    }
    fun changeHidden(on: Boolean) {
        hidden = on
        prefs.edit { putBoolean("hidden",on) }
    }
    private fun accepted() {
        asking = false
        if (!enabled) {
            enabled = true
            prefs.edit { putBoolean("lock",true) }
        }
        locked = false
        applyShield()
        touch()
    }
    fun disable() {
        if (locked) return
        enabled = false
        prefs.edit { putBoolean("lock",false) }
        handler.removeCallbacks(timeout)
    }
    fun touch() {
        handler.removeCallbacks(timeout)
        if (enabled && !locked) handler.postDelayed(timeout,120_000)
    }
    fun lock() {
        handler.removeCallbacks(timeout)
        if (enabled) locked = true
        applyShield()
    }
    fun stop() {
        lock()
        if (shield || enabled) host.window.addFlags(FLAG_SECURE)
    }
    fun dispose() { handler.removeCallbacks(timeout); asking = false }
    fun needsSetup() = !keyguard.isDeviceSecure
    fun setup() {
        try { host.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) }
        catch (_: Exception) { info("Set a screen lock in Android Settings, then return here.") }
    }
    @Suppress("DEPRECATION")
    fun deviceUnlock() {
        if (asking) return
        try {
            val i = keyguard.createConfirmDeviceCredentialIntent("SpendDiary","Confirm your screen lock")
            if (i == null) { info("Set a secure screen lock first."); return }
            asking = true
            credential.launch(i)
        } catch (_: Exception) { asking = false; info("Screen lock unavailable. Check Android Settings.") }
    }
    fun authenticate() {
        if (asking) return
        if (needsSetup()) { setup(); return }
        val supported = BiometricManager.from(host).canAuthenticate(BIOMETRIC_STRONG)
        if (supported != BiometricManager.BIOMETRIC_SUCCESS) { deviceUnlock(); return }
        val builder = BiometricPrompt.PromptInfo.Builder().setTitle("Unlock SpendDiary")
        if (Build.VERSION.SDK_INT >= 30) builder.setAllowedAuthenticators(BIOMETRIC_STRONG or DEVICE_CREDENTIAL)
        else builder.setAllowedAuthenticators(BIOMETRIC_STRONG).setNegativeButtonText("Use screen lock")
        try { asking = true; prompt.authenticate(builder.build()) }
        catch (_: Exception) { asking = false; deviceUnlock() }
    }
    fun erase() {
        if (!locked && host.getSystemService(ActivityManager::class.java)?.clearApplicationUserData() != true)
            info("Open Android Settings and clear SpendDiary storage to finish.")
    }
}

internal val LocalPrivacy = staticCompositionLocalOf<Privacy> { error("Missing screen settings") }

@Composable internal fun Wordmark() {
    Image(painterResource(R.drawable.spenddiary_logo),"SpendDiary",
        Modifier.widthIn(max=258.dp).fillMaxWidth().aspectRatio(10f/3f).background(Paper))
}

@Composable internal fun Locked(p: Privacy) {
    Column(Modifier.fillMaxSize().background(Paper).safeDrawingPadding().verticalScroll(rememberScrollState())
        .padding(28.dp),verticalArrangement=Arrangement.spacedBy(18.dp,Alignment.CenterVertically),
        horizontalAlignment=Alignment.CenterHorizontally) {
        Wordmark()
        Label("Your diary is locked",19,Ink,Semi)
        Action("Unlock") { p.authenticate() }
        if (p.needsSetup()) Link("Set up a screen lock in Android Settings") { p.setup() }
        else Link("Use device PIN, pattern or password") { p.deviceUnlock() }
    }
}

@Composable internal fun PrivacyOptions(vm: DiaryModel) {
    val p = LocalPrivacy.current
    Wordmark()
    Label("Version 2.2.0 · Personal expense diary",14,Muted)
    Action(if (p.enabled) "Turn off app lock" else "Set up app lock",true) {
        if (p.enabled) p.disable() else p.authenticate()
    }
    Label("Use a strong biometric or your Android screen lock. Locks when you leave or after two minutes of inactivity. Anyone enrolled on this device can unlock it.",14,Muted)
    if (p.enabled) Link("Lock now") { p.lock() }
    Action(if (p.shield) "Allow screenshots" else "Block screenshots and recording",true) {
        p.changeShield(!p.shield)
    }
    Label("Blocks screen capture and recent previews on supported devices. Turn this off to share a screenshot.",14,Muted)
    Action(if (p.hidden) "Show amounts" else "Hide amounts in reports",true) { p.changeHidden(!p.hidden) }
    Label("Hides amounts in Summary and History. Entries, charts and exports are still visible.",14,Muted)
    Link("Privacy policy") { vm.panel(Panel.Policy) }
    Link("Erase local data",androidx.compose.ui.graphics.Color(0xff9c2424)) { vm.panel(Panel.Erase) }
}

@Composable internal fun PasswordForm(vm: DiaryModel, writing: Boolean, busy: Boolean) {
    // No rememberSaveable, Bundle, preferences or logs for passphrases.
    val view = LocalView.current
    DisposableEffect(view) {
        val dialog = (view.parent as? DialogWindowProvider)?.window
        dialog?.addFlags(FLAG_SECURE)
        onDispose { /* The password sheet owns this window. */ }
    }
    var first by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    Label(if (writing) "Use a unique passphrase of 12–256 characters. Save it separately. It cannot be recovered. Cancelling may leave an empty file." else "Enter the original passphrase. A damaged file or wrong passphrase leaves your diary unchanged.",14,Muted)
    @Composable fun field(title: String, text: String, change: (String)->Unit) {
        OutlinedTextField(text,{ if (it.length <= 256) change(it) },Modifier.fillMaxWidth(),enabled=!busy,
            label={ Text(title) },singleLine=true,visualTransformation=PasswordVisualTransformation(),
            keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password,autoCorrectEnabled=false))
    }
    field("Passphrase",first) { first = it }
    if (writing) field("Repeat passphrase",again) { again = it }
    Action(if (writing) "Encrypt and save" else "Check encrypted file",
        enabled=!busy && first.length >= 12 && (!writing || (first == again && first.isNotBlank()))) {
        val chars = first.toCharArray()
        first = ""; again = ""
        vm.protectedFile(chars,writing)
    }
}

@Composable internal fun Policy() {
    Label("SpendDiary for Android · 22 December 2026",14,Muted)
    Label("SpendDiary stores expenses, dates, amounts, payment methods, categories, notes, drafts and settings to show your history and calculate reports. Records stay in app-private storage. Room has no extra database password. Use a secure device lock.")
    Label("Optional Google sign-in shares your identity with Firebase Authentication and syncs expenses, including notes, with Firestore. Guest expenses require explicit import. Only confirmed changes can be recovered. There is no end-to-end encryption. Sign-out retains local data. Account deletion removes cloud expenses and retains a UID marker to prevent replay. Android handles authentication. The app does not receive your fingerprint or device PIN. Screen protection depends on your phone.")
    Label("The document picker grants access to files you select. Your provider may sync them. JSON and Excel are readable by anyone with file access. Encrypted backups require your passphrase on restore. We cannot recover it.")
    Label("Old records may remain in the original WebView after migration. The app retains local information until you delete it or clear storage. Erase local data also removes migration data and settings. Delete exports and browser records separately. Automatic Android backup and transfer are disabled in the app configuration.")
    Label("Check this page after updates for policy changes. For help, use the SpendDiary GitHub project. Issues are public. Never post records, passwords or screenshots of your diary.")
}
