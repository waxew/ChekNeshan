package ir.checkneshan.app

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import ir.checkneshan.app.data.*
import ir.checkneshan.app.reminders.EXTRA_CHEQUE
import ir.checkneshan.app.ui.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {
    val product get() = application as CheckNeshanApplication
    private lateinit var model: LedgerViewModel
    private var biometricOpen = false
    private var stoppedAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        model = ViewModelProvider(this, LedgerViewModel.Factory(product))[LedgerViewModel::class.java]
        openFrom(intent)
        setContent { AppScreen(this, model) }
    }

    override fun onStart() {
        super.onStart()
        if (stoppedAt != 0L && SystemClock.elapsedRealtime() - stoppedAt > 60_000) {
            model.clearFilePicker()
            if (product.appLock.configured) model.unlocked.value = false
        }
        stoppedAt = 0L
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (model.filePickerOpen) {
            model.clearFilePicker()
            if (product.appLock.configured) model.unlocked.value = false
        }
        setIntent(intent)
        openFrom(intent)
    }

    private fun openFrom(intent: Intent) {
        intent.getStringExtra(EXTRA_CHEQUE)?.takeIf { it.length in 1..80 }?.let { model.openCheque.value = it }
        intent.removeExtra(EXTRA_CHEQUE)
    }

    override fun onResume() {
        super.onResume()
        if (::model.isInitialized) model.refreshPermission()
        product.refreshAlarms()
    }

    override fun onStop() {
        if (!isChangingConfigurations) {
            stoppedAt = SystemClock.elapsedRealtime()
            if (!model.filePickerOpen && !biometricOpen && product.appLock.configured) model.unlocked.value = false
        }
        super.onStop()
    }

    fun biometricAvailable(): Boolean =
        BiometricManager.from(this).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS

    fun biometric(enable: Boolean, result: (String?) -> Unit) {
        val security = product.appLock
        val cipher = try { if (enable) security.prepareBiometrics() else security.biometricCipher() }
        catch (_: Exception) { result("اثر انگشت در دسترس نیست. از رمز برنامه استفاده کنید."); return }
        biometricOpen = true
        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationError(code: Int, message: CharSequence) {
                biometricOpen = false
                result(if (code == BiometricPrompt.ERROR_USER_CANCELED || code == BiometricPrompt.ERROR_NEGATIVE_BUTTON) null else message.toString())
            }

            override fun onAuthenticationSucceeded(authentication: BiometricPrompt.AuthenticationResult) {
                biometricOpen = false
                val error = runCatching { security.biometricAccepted(requireNotNull(authentication.cryptoObject?.cipher), enable) }
                    .exceptionOrNull()
                if (error == null && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) model.unlocked.value = true
                result(if (error != null) "تأیید اثر انگشت انجام نشد." else null)
            }
        })
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder().setTitle("قفل چک‌نشان")
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                .setNegativeButtonText("استفاده از رمز").build(),
            BiometricPrompt.CryptoObject(cipher)
        )
    }

    fun openExactSettings() {
        if (Build.VERSION.SDK_INT >= 31) startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
    }

    fun openNotificationSettings() {
        startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
    }
}

data class LedgerUi(
    val banks: List<Bank> = emptyList(), val books: List<ChequeBook> = emptyList(), val leaves: List<Leaf> = emptyList(),
    val cheques: List<Cheque> = emptyList(), val defaults: ReminderDefaults = ReminderDefaults(), val ready: Boolean = false
)

class LedgerViewModel(val product: CheckNeshanApplication) : ViewModel() {
    val repository = product.ledger
    private val dao = repository.dao
    val ledger = combine(dao.banks(), dao.books(), dao.leaves(), dao.cheques(), dao.defaults()) { banks, books, leaves, cheques, defaults ->
        LedgerUi(banks, books, leaves, cheques, defaults ?: ReminderDefaults(), true)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LedgerUi())
    val unlocked = MutableStateFlow(!product.appLock.configured)
    val openCheque = MutableStateFlow<String?>(null)
    val permissions = MutableStateFlow(true to true)
    val busy = MutableStateFlow(false)
    val message = MutableStateFlow<String?>(null)
    private var pickerPassword: CharArray? = null
    private var pickerDeadline = 0L
    val filePickerOpen get() = pickerPassword != null

    fun beginFilePicker(password: String) {
        clearFilePicker()
        pickerPassword = password.toCharArray()
        pickerDeadline = SystemClock.elapsedRealtime() + 60_000
    }

    fun takeFilePassword(): CharArray? {
        if (SystemClock.elapsedRealtime() > pickerDeadline) clearFilePicker()
        return pickerPassword.also { pickerPassword = null }
    }

    fun clearFilePicker() {
        pickerPassword?.fill('\u0000')
        pickerPassword = null
    }

    override fun onCleared() {
        clearFilePicker()
        super.onCleared()
    }

    fun refreshPermission() { permissions.value = product.reminders.enabled() to product.reminders.exact() }

    fun work(error: String = "عملیات انجام نشد. داده‌ها را بررسی کنید.", operation: suspend () -> Unit) {
        if (busy.value) return
        busy.value = true
        viewModelScope.launch {
            try { operation() }
            catch (exception: CancellationException) { throw exception }
            catch (_: Exception) { message.value = error }
            finally { busy.value = false }
        }
    }

    class Factory(private val product: CheckNeshanApplication) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = LedgerViewModel(product) as T
    }
}

@Composable
private fun AppScreen(activity: MainActivity, model: LedgerViewModel) {
    var theme by remember {
        mutableStateOf(activity.getSharedPreferences("display", 0).getString("theme", "system") ?: "system")
    }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        val dark = theme == "dark" || (theme == "system" && isSystemInDarkTheme())
        MaterialTheme(colorScheme = if (dark) darkColorScheme(
            primary = Color(0xFF80CFDF), onPrimary = Color(0xFF062F39), background = Color(0xFF11181C),
            surface = Color(0xFF182328), onSurface = Color(0xFFE6EFF2), error = Color(0xFFFFB491)
        ) else lightColorScheme(
            primary = Color(0xFF07566A), onPrimary = Color.White, background = Color(0xFFF6F8F9),
            surface = Color.White, onSurface = Color(0xFF16232A), error = Color(0xFF9A3D18)
        )) {
            val busy by model.busy.collectAsState()
            val unlocked by model.unlocked.collectAsState()
            val state by model.ledger.collectAsState()
            val destination by model.openCheque.collectAsState()
            var route by rememberSaveable { mutableStateOf("home") }
            var origin by rememberSaveable { mutableStateOf("home") }
            val snackbar = remember { SnackbarHostState() }
            LaunchedEffect(Unit) {
                model.message.filterNotNull().collectLatest { text ->
                    snackbar.showSnackbar(text)
                    model.message.compareAndSet(text, null)
                }
            }
            LaunchedEffect(unlocked, destination, state.ready) {
                if (unlocked && state.ready && destination != null) {
                    if (state.cheques.any { it.id == destination }) {
                        origin = "home"
                        route = "detail/$destination"
                    } else model.message.value = "این چک در دفتر موجود نیست."
                    model.openCheque.value = null
                }
            }
            val tabs = linkedMapOf("home" to "خانه", "ledger" to "چک‌ها", "books" to "دسته‌چک", "average" to "رأس‌گیری")
            fun openDetail(id: String) {
                if (route in tabs || route.startsWith("book/")) origin = route
                route = "detail/$id"
            }
            fun goBack() { route = when {
                route.startsWith("edit/") -> "detail/" + route.substringAfter('/')
                route == "new" || route.startsWith("new/") || route.startsWith("detail/") -> origin
                route == "newbook" || route.startsWith("book/") -> "books"
                else -> "home"
            } }
            androidx.activity.compose.BackHandler(unlocked && route != "home") { goBack() }
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                snackbarHost = { SnackbarHost(snackbar) },
                topBar = {
                    if (unlocked) {
                        Surface {
                            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween) {
                                if (route !in tabs) TextButton(onClick = ::goBack) { Text("بازگشت") }
                                else Text("چک‌نشان", Modifier.padding(top = 10.dp), style = MaterialTheme.typography.titleLarge)
                                if (route != "settings") TextButton(onClick = { route = "settings" }) { Text("تنظیمات") }
                            }
                        }
                    }
                },
                bottomBar = {
                    if (unlocked && route in tabs) BottomAppBar {
                        tabs.forEach { (key, label) ->
                            TextButton(onClick = { route = key }, modifier = Modifier.weight(1f)) {
                                Text(label, color = if (key == route) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }
                }
            ) { padding ->
                Box(Modifier.fillMaxSize().padding(padding)) {
                    if (!unlocked) {
                        UnlockPage(activity, model)
                    } else if (!state.ready) {
                        CircularProgressIndicator(Modifier.padding(24.dp))
                    } else when {
                        route == "home" -> HomePage(state, add = { origin = route; route = "new" }, open = ::openDetail)
                        route == "ledger" -> ChequesPage(state, add = { origin = route; route = "new" }, open = ::openDetail)
                        route == "books" -> BooksPage(state, create = { route = "newbook" }, open = { route = "book/$it" })
                        route == "newbook" -> BookForm(state, model) { route = "books" }
                        route == "average" -> AveragePage(state)
                        route == "settings" -> SettingsPage(state, activity, model, theme) {
                            theme = it
                            activity.getSharedPreferences("display", 0).edit().putString("theme", it).apply()
                        }
                        route.startsWith("book/") -> BookPage(route.substringAfter('/'), state, model, ::openDetail) {
                            origin = route; route = "new/$it"
                        }
                        route.startsWith("detail/") -> DetailPage(route.substringAfter('/'), state, model,
                            edit = { route = "edit/$it" }, deleted = { route = origin })
                        route == "new" || route.startsWith("new/") || route.startsWith("edit/") -> key(route) {
                            val id = route.substringAfter('/', "")
                            val existing = if (route.startsWith("edit/")) state.cheques.firstOrNull { it.id == id } else null
                            if (route.startsWith("edit/") && existing == null) {
                                Empty("این چک در دفتر موجود نیست.")
                            } else ChequeForm(existing, state.leaves.firstOrNull { it.id == id }, state, model) {
                                route = "detail/$it"
                            }
                        }
                    }
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
        }
    }
}
