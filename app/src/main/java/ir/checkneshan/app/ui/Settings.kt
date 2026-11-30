package ir.checkneshan.app.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import ir.checkneshan.app.LedgerUi
import ir.checkneshan.app.LedgerViewModel
import ir.checkneshan.app.MainActivity
import ir.checkneshan.app.data.LedgerSnapshot
import ir.checkneshan.app.data.digits
import ir.checkneshan.app.data.readTime
import ir.checkneshan.app.data.timeText
import ir.checkneshan.app.security.Backup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.lifecycle.Lifecycle

@Composable fun PermissionHint(model: LedgerViewModel) {
    val permission by model.permissions.collectAsState()
    val activity = LocalContext.current as? MainActivity
    if (!permission.first || !permission.second) {
        Text(if (!permission.first) "اعلان غیرفعال است. از تنظیمات چک‌نشان آن را فعال کنید."
        else "زمان‌بندی دقیق فعال نیست و ممکن است اعلان با تأخیر برسد.",
            color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        if (activity != null && !permission.first) NotificationAccessButton(activity, model)
        if (activity != null && Build.VERSION.SDK_INT >= 31 && !permission.second) TextButton(onClick = {
            runCatching { activity.openExactSettings() }.onFailure { model.message.value = "تنظیمات زمان‌بندی دقیق را در گوشی باز کنید." }
        }) { Text("فعال‌کردن زمان‌بندی دقیق") }
    }
}

@Composable private fun NotificationAccessButton(activity: MainActivity, model: LedgerViewModel) {
    val preferences = activity.getSharedPreferences("permission_requests", 0)
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        model.refreshPermission()
        activity.product.refreshAlarms()
    }
    TextButton(onClick = {
        val canAsk = Build.VERSION.SDK_INT >= 33 &&
            activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED &&
            (!preferences.getBoolean("asked", false) || activity.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))
        if (canAsk) {
            preferences.edit().putBoolean("asked", true).apply()
            request.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else runCatching { activity.openNotificationSettings() }.onFailure { model.message.value = "تنظیمات اعلان گوشی را باز کنید." }
    }) { Text("فعال‌کردن اعلان") }
}

@Composable fun SettingsPage(state: LedgerUi, activity: MainActivity, model: LedgerViewModel, theme: String, setTheme: (String) -> Unit) {
    val access = activity.product.appLock
    val permission by model.permissions.collectAsState()
    val busy by model.busy.collectAsState()
    var accessVersion by remember { mutableIntStateOf(0) }
    val configured = remember(accessVersion) { access.configured }
    val biometrics = remember(accessVersion) { access.biometric }
    var changeLock by remember { mutableStateOf(false) }
    var removeLock by remember { mutableStateOf(false) }
    var bankName by remember { mutableStateOf("") }
    var manageBanks by remember { mutableStateOf(false) }
    var defaultsOpen by remember { mutableStateOf(false) }
    Page {
        Title("تنظیمات")
        Section("نمایش")
        Choice("تم", listOf("system" to "طبق دستگاه", "light" to "روشن", "dark" to "تیره"), theme, setTheme)
        HorizontalDivider()
        Section("یادآوری")
        PermissionHint(model)
        if (permission.first) {
            Text("اعلان‌ها فعال‌اند.")
            TextButton(onClick = { activity.openNotificationSettings() }) { Text("تنظیمات اعلان گوشی") }
        }
        OutlinedButton(onClick = { defaultsOpen = true }) { Text("پیش‌فرض یادآور چک جدید") }
        if (Build.MANUFACTURER.equals("xiaomi", ignoreCase = true) || Build.MANUFACTURER.equals("redmi", ignoreCase = true)) {
            Text("برای دریافت یادآور پس از روشن‌شدن گوشی، شروع خودکار چک‌نشان را در تنظیمات MIUI فعال کنید.")
            TextButton(onClick = {
                runCatching { activity.startActivity(Intent("miui.intent.action.OP_AUTO_START")) }
                    .onFailure { model.message.value = "در تنظیمات گوشی، بخش شروع خودکار برنامه‌ها را باز کنید." }
            }) { Text("تنظیم شروع خودکار MIUI") }
        }
        HorizontalDivider()
        Section("قفل برنامه")
        OutlinedButton(onClick = { changeLock = true }, enabled = !busy) {
            Text(if (configured) "تغییر رمز برنامه" else "فعال‌کردن قفل با رمز")
        }
        if (configured) {
            if (activity.biometricAvailable() || biometrics) {
                Toggle("بازکردن با اثر انگشت", biometrics) { enable ->
                    if (enable) activity.biometric(true) { error ->
                        if (error != null) model.message.value = error
                        accessVersion++
                    }
                    else { access.clearBiometrics(); accessVersion++ }
                }
            }
            Row {
                TextButton(onClick = { model.unlocked.value = false }) { Text("قفل کردن") }
                TextButton(onClick = { removeLock = true }) { Text("غیرفعال‌کردن قفل") }
            }
        }
        HorizontalDivider()
        BackupControls(activity, model)
        HorizontalDivider()
        Section("بانک‌ها")
        TextButton(onClick = { manageBanks = !manageBanks }) { Text(if (manageBanks) "بستن فهرست بانک‌ها" else "مدیریت بانک‌ها") }
        if (manageBanks) {
            Field("نام بانک جدید", bankName, { bankName = it })
            TextButton(onClick = {
                model.work("نام بانک معتبر یا یکتا نیست.") { model.repository.addBank(bankName); bankName = "" }
            }, enabled = bankName.isNotBlank() && !busy) { Text("افزودن بانک") }
            state.banks.forEach { bank ->
                Toggle(bank.name, bank.enabled) { enabled -> model.work { model.repository.setBankEnabled(bank.id, enabled) } }
            }
        }
    }
    if (changeLock) PasswordDialog(if (configured) "تغییر رمز برنامه" else "تعیین رمز برنامه", 6, true,
        close = { changeLock = false }, use = { password ->
            changeLock = false
            model.work("رمز برنامه تنظیم نشد.") {
                withContext(Dispatchers.Default) { withPassword(password) { access.change(it) } }
                accessVersion++
                model.message.value = "رمز برنامه ذخیره شد."
            }
        })
    if (removeLock) Confirm("غیرفعال‌کردن قفل", "ورود به چک‌نشان بدون رمز و اثر انگشت انجام می‌شود.", { removeLock = false }, {
        removeLock = false
        model.work {
            withContext(Dispatchers.IO) { access.disable() }
            accessVersion++
        }
    })
    if (defaultsOpen) {
        var time by remember { mutableStateOf(timeText(state.defaults.minute)) }
        var pre by remember { mutableStateOf(state.defaults.preDays.toString()) }
        var due by remember { mutableStateOf(state.defaults.dueAlarm) }
        var error by remember { mutableStateOf(false) }
        AlertDialog(onDismissRequest = { defaultsOpen = false }, title = { Text("پیش‌فرض یادآوری") }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("این گزینه‌ها برای چک‌های جدید استفاده می‌شوند.")
                Toggle("اعلان روز سررسید", due) { due = it }
                Field("پیش‌یادآوری (صفر تا ۳۰ روز)", pre, { pre = it }, numeric = true)
                Field("ساعت پیش‌فرض", time, { time = it }, numeric = true)
                if (error) Text("زمان یا تعداد روز معتبر نیست.", color = MaterialTheme.colorScheme.error)
            }
        }, confirmButton = { TextButton(onClick = {
            val newTime = runCatching { readTime(time) }.getOrNull()
            val newPre = digits(pre).toIntOrNull()
            if (newTime == null || newPre == null || newPre !in 0..30) error = true
            else {
                defaultsOpen = false
                model.work { model.repository.dao.save(state.defaults.copy(dueAlarm = due, preDays = newPre, minute = newTime)) }
            }
        }) { Text("ذخیرهٔ پیش‌فرض") } }, dismissButton = { TextButton(onClick = { defaultsOpen = false }) { Text("انصراف") } })
    }
}

@Composable fun UnlockPage(activity: MainActivity, model: LedgerViewModel) {
    val access = activity.product.appLock
    val busy by model.busy.collectAsState()
    var password by remember { mutableStateOf("") }
    var cooldown by remember { mutableLongStateOf(access.remainingSeconds()) }
    LaunchedEffect(Unit) { while (true) { cooldown = access.remainingSeconds(); delay(500) } }
    Page {
        Spacer(Modifier.statusBarsPadding())
        Title("چک‌نشان قفل است")
        Field("رمز برنامه", password, { password = it.take(128) }, secret = true)
        Button(onClick = {
            val supplied = password
            password = ""
            model.work("رمز برنامه بررسی نشد.") {
                val ok = withContext(Dispatchers.Default) { withPassword(supplied) { access.verify(it) } }
                model.unlocked.value = ok && activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
                cooldown = access.remainingSeconds()
                if (!ok) model.message.value = "رمز درست نیست."
            }
        }, enabled = password.isNotEmpty() && !busy && cooldown == 0L) { Text("بازکردن") }
        if (cooldown > 0) Text("برای تلاش دوباره $cooldown ثانیه صبر کنید.")
        if (access.biometric && activity.biometricAvailable()) TextButton(onClick = {
            activity.biometric(false) { it?.let { error -> model.message.value = error } }
        }) { Text("بازکردن با اثر انگشت") }
        HorizontalDivider()
        BackupControls(activity, model, recoveringLock = true)
    }
}

@Composable private fun BackupControls(activity: MainActivity, model: LedgerViewModel, recoveringLock: Boolean = false) {
    val busy by model.busy.collectAsState()
    var operation by remember { mutableStateOf<String?>(null) }
    var preview by remember { mutableStateOf<LedgerSnapshot?>(null) }
    val output = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val password = model.takeFilePassword()
        if (uri == null || !model.unlocked.value) password?.fill('\u0000')
        else if (password == null) model.message.value = "زمان انتخاب فایل تمام شد. رمز فایل را دوباره وارد کنید."
        else model.work("فایل پشتیبان ذخیره نشد.") {
            try {
                val snapshot = model.repository.snapshot()
                withContext(Dispatchers.IO) {
                    val data = Backup.encode(snapshot, password)
                    requireNotNull(activity.contentResolver.openOutputStream(uri, "wt")).use { it.write(data) }
                }
                model.message.value = "فایل پشتیبان ساخته شد."
            } finally {
                password.fill('\u0000')
            }
        }
    }
    val input = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val password = model.takeFilePassword()
        if (uri == null || (!model.unlocked.value && !recoveringLock)) password?.fill('\u0000')
        else if (password == null) model.message.value = "زمان انتخاب فایل تمام شد. رمز فایل را دوباره وارد کنید."
        else model.work("رمز، قالب یا سلامت فایل پشتیبان را بررسی کنید.") {
            try {
                preview = withContext(Dispatchers.IO) {
                    requireNotNull(activity.contentResolver.openInputStream(uri)).use { stream ->
                        Backup.decode(stream, password)
                    }
                }
            } finally {
                password.fill('\u0000')
            }
        }
    }
    if (!recoveringLock) {
        Section("پشتیبان‌گیری و بازیابی")
        OutlinedButton(onClick = { operation = "export" }, enabled = !busy) { Text("ساخت فایل پشتیبان") }
    }
    OutlinedButton(onClick = { operation = "import" }, enabled = !busy) {
        Text(if (recoveringLock) "فراموشی رمز و بازیابی از فایل" else "بازیابی از فایل پشتیبان")
    }
    operation?.let { action ->
        PasswordDialog(if (action == "export") "رمز جداگانهٔ فایل پشتیبان" else "رمز فایل پشتیبان", 8, action == "export",
            close = { operation = null }, use = { password ->
                operation = null
                model.beginFilePicker(password)
                try {
                    if (action == "export") output.launch("CheckNeshan.ckn")
                    else input.launch(arrayOf("application/octet-stream", "*/*"))
                } catch (_: Exception) {
                    model.clearFilePicker()
                    model.message.value = "انتخاب‌گر فایل باز نشد."
                }
            })
    }
    preview?.let { data ->
        val warning = if (recoveringLock) "قفل برنامه بازنشانی می‌شود." else ""
        Confirm("جایگزینی اطلاعات دفتر",
            "فایل شامل ${data.cheques.size} چک، ${data.books.size} دسته‌چک و ${data.banks.size} بانک است. اطلاعات فعلی جایگزین می‌شود. $warning",
            close = { preview = null }, proceed = {
                preview = null
                model.work("بازیابی کامل نشد.") {
                    model.repository.restore(data)
                    if (recoveringLock) {
                        withContext(Dispatchers.IO) { activity.product.appLock.disable() }
                        model.unlocked.value = true
                    }
                    model.message.value = "اطلاعات دفتر بازیابی شد."
                }
            }, action = "جایگزینی و بازیابی")
    }
}

@Composable private fun PasswordDialog(title: String, min: Int, confirm: Boolean, close: () -> Unit, use: (String) -> Unit) {
    var password by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    val valid = password.length in min..128 && (!confirm || password == repeat)
    AlertDialog(onDismissRequest = close, title = { Text(title) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Field("رمز (حداقل $min نویسه)", password, { password = it.take(128) }, secret = true)
            if (confirm) Field("تکرار رمز", repeat, { repeat = it.take(128) }, secret = true)
        }
    }, confirmButton = { TextButton(onClick = { use(password) }, enabled = valid) { Text("ادامه") } },
        dismissButton = { TextButton(onClick = close) { Text("انصراف") } })
}

private inline fun <T> withPassword(value: String, operation: (CharArray) -> T): T {
    val chars = value.toCharArray()
    return try { operation(chars) } finally { chars.fill('\u0000') }
}
