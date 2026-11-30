package ir.checkneshan.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ir.checkneshan.app.LedgerUi
import ir.checkneshan.app.LedgerViewModel
import ir.checkneshan.app.data.*
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalDateTime

@Composable fun HomePage(state: LedgerUi, add: () -> Unit, open: (String) -> Unit) {
    var today by remember { mutableLongStateOf(LocalDate.now().toEpochDay()) }
    LaunchedEffect(Unit) { while (true) { today = LocalDate.now().toEpochDay(); delay(15_000) } }
    Page {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column { Title("سررسیدها"); Text(dateText(today)) }
            Button(onClick = add) { Text("ثبت چک") }
        }
        val active = state.cheques.filter { it.active }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            directions.forEach { (key, label) ->
                Card(Modifier.weight(1f)) {
                    Column(Modifier.padding(12.dp)) {
                        Text("$label فعال", color = MaterialTheme.colorScheme.primary)
                        Text(money(total(active.filter { it.direction == key })), style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
        val groups = listOf("عقب‌افتاده" to active.filter { it.dueDay < today }, "امروز" to active.filter { it.dueDay == today },
            "۷ روز آینده" to active.filter { it.dueDay in today + 1..today + 7 })
        groups.forEach { (label, records) ->
            Section(label)
            if (records.isEmpty()) Text("چکی در این بازه نیست.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            records.forEach { item -> ChequeCard(item, state.banks.firstOrNull { it.id == item.bankId }?.name) { open(item.id) } }
        }
    }
}

@Composable fun ChequesPage(state: LedgerUi, add: () -> Unit, open: (String) -> Unit) {
    var archived by rememberSaveable { mutableStateOf(false) }
    var search by rememberSaveable { mutableStateOf("") }
    var filters by rememberSaveable { mutableStateOf(false) }
    var direction by rememberSaveable { mutableStateOf("") }
    var status by rememberSaveable { mutableStateOf("") }
    var bank by rememberSaveable { mutableStateOf("") }
    var from by rememberSaveable { mutableStateOf("") }
    var to by rememberSaveable { mutableStateOf("") }
    var reverse by rememberSaveable { mutableStateOf(false) }
    Page {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Title("دفتر چک")
            Button(onClick = add) { Text("ثبت چک") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(!archived, { archived = false; status = "" }, { Text("فعال") })
            FilterChip(archived, { archived = true; status = "" }, { Text("بایگانی") })
        }
        Field("جست‌وجوی نام، شماره یا شناسه", search, { search = it })
        TextButton(onClick = { filters = !filters }) { Text(if (filters) "بستن فیلترها" else "فیلتر و مرتب‌سازی") }
        if (filters) {
            Choice("جهت", listOf("" to "همه") + directions, direction) { direction = it }
            val available = statusNames.toList().filter { (key, _) -> (key == PENDING || key == RETURNED) != archived }
            Choice("وضعیت", listOf("" to "همه") + available, status) { status = it }
            Choice("بانک", listOf("" to "همه") + state.banks.map { it.id to it.name }, bank) { bank = it }
            Field("سررسید از", from, { from = it }, numeric = true, hint = "۱۴۰۵/۰۹/۰۱")
            Field("سررسید تا", to, { to = it }, numeric = true, hint = "۱۴۰۵/۰۹/۳۰")
            Choice("ترتیب سررسید", listOf(false to "زودترین", true to "دیرترین"), reverse) { reverse = it }
            TextButton(onClick = { direction = ""; status = ""; bank = ""; from = ""; to = ""; reverse = false; search = "" }) {
                Text("پاک‌کردن فیلترها")
            }
        }
        val range = runCatching {
            val min = if (from.isBlank()) Long.MIN_VALUE else readDay(from)
            val max = if (to.isBlank()) Long.MAX_VALUE else readDay(to)
            require(min <= max)
            min..max
        }.getOrNull()
        if (range == null) {
            Text("بازهٔ تاریخ معتبر نیست.", color = MaterialTheme.colorScheme.error)
        } else {
            val query = normalizedText(search)
            val records = state.cheques.filter {
                it.active != archived && it.dueDay in range && (direction.isEmpty() || it.direction == direction) &&
                    (status.isEmpty() || it.status == status) && (bank.isEmpty() || it.bankId == bank) &&
                    (query.isEmpty() || normalizedText(it.party).contains(query, ignoreCase = true) ||
                        it.number.contains(query) || it.sayad.orEmpty().contains(query))
            }.let { if (reverse) it.asReversed() else it }
            if (records.isEmpty()) Empty("چکی پیدا نشد.")
            records.forEach { item -> ChequeCard(item, state.banks.firstOrNull { it.id == item.bankId }?.name) { open(item.id) } }
        }
    }
}

@Composable fun ChequeForm(existing: Cheque?, initialLeaf: Leaf?, state: LedgerUi, model: LedgerViewModel, done: (String) -> Unit) {
    val linked = existing?.leafId?.let { id -> state.leaves.firstOrNull { it.id == id } } ?: initialLeaf
    val linkedBank = state.books.firstOrNull { it.id == linked?.bookId }?.bankId
    val id = rememberSaveable { existing?.id ?: newId() }
    var direction by rememberSaveable { mutableStateOf(existing?.direction ?: if (linked != null) OUTGOING else INCOMING) }
    var bank by rememberSaveable { mutableStateOf(existing?.bankId ?: linkedBank.orEmpty()) }
    var leafId by rememberSaveable { mutableStateOf(linked?.id.orEmpty()) }
    var amount by rememberSaveable { mutableStateOf(existing?.amount?.toString().orEmpty()) }
    var party by rememberSaveable { mutableStateOf(existing?.party.orEmpty()) }
    var number by rememberSaveable { mutableStateOf(existing?.number ?: linked?.number.orEmpty()) }
    var due by rememberSaveable { mutableStateOf(existing?.dueDay?.let(::dateText) ?: dateText(LocalDate.now().toEpochDay())) }
    var document by rememberSaveable { mutableStateOf(if (existing == null) dateText(LocalDate.now().toEpochDay()) else existing.documentDay?.let(::dateText).orEmpty()) }
    var sayadi by rememberSaveable { mutableStateOf(existing?.sayad != null) }
    var sayad by rememberSaveable { mutableStateOf(existing?.sayad.orEmpty()) }
    var guarantee by rememberSaveable { mutableStateOf(existing?.guarantee == true) }
    var national by rememberSaveable { mutableStateOf(existing?.nationalId.orEmpty()) }
    var phone by rememberSaveable { mutableStateOf(existing?.phone.orEmpty()) }
    var notes by rememberSaveable { mutableStateOf(existing?.notes.orEmpty()) }
    var dueAlarm by rememberSaveable { mutableStateOf(existing?.dueAlarm ?: state.defaults.dueAlarm) }
    var pre by rememberSaveable { mutableStateOf((existing?.preDays ?: state.defaults.preDays).toString()) }
    var time by rememberSaveable { mutableStateOf(timeText(existing?.alarmMinute ?: state.defaults.minute)) }
    var error by remember { mutableStateOf("") }
    var match by remember { mutableStateOf<SaveResult.Duplicate?>(null) }
    var pending by remember { mutableStateOf<Cheque?>(null) }
    val busy by model.busy.collectAsState()

    fun save(item: Cheque, allow: Boolean = false) {
        model.work("چک ذخیره نشد. بانک و برگ دسته‌چک را بررسی کنید.") {
            when (val result = model.repository.save(item, allow)) {
                SaveResult.Saved -> done(item.id)
                is SaveResult.Duplicate -> { pending = item; match = result }
            }
        }
    }

    fun submit() {
        error = ""
        fun invalid(message: String) { error = message }
        val parsedAmount = runCatching { sanitizeAmount(amount) }.getOrNull()
        val parsedDay = runCatching { readDay(due) }.getOrNull()
        val parsedDocument = if (document.isBlank()) null else runCatching { readDay(document) }.getOrNull()
        val parsedTime = runCatching { readTime(time) }.getOrNull()
        val parsedPre = digits(pre).toIntOrNull()
        if (parsedAmount == null || parsedAmount <= 0) return invalid("مبلغ مثبت و صحیح به تومان وارد کنید.")
        if (parsedDay == null || (document.isNotBlank() && parsedDocument == null)) return invalid("تاریخ شمسی را مانند ۱۴۰۵/۰۹/۱۰ وارد کنید.")
        if (bank.isEmpty() || digits(number).trim().isEmpty() || party.isBlank()) return invalid("بانک، شمارهٔ چک و نام طرف حساب را وارد کنید.")
        if (sayadi && !digits(sayad).trim().matches(Regex("[0-9]{16}"))) return invalid("شناسهٔ صیادی باید ۱۶ رقم باشد.")
        if (parsedPre == null || parsedPre !in 0..30 || parsedTime == null) return invalid("ساعت معتبر و فاصلهٔ صفر تا ۳۰ روز وارد کنید.")
        val item = Cheque(id, direction, guarantee, existing?.status ?: PENDING,
            parsedAmount, parsedDay, parsedDocument, bank, digits(number).trim(), digits(sayad).trim().takeIf { sayadi },
            party.trim(), digits(national).trim(), digits(phone).trim(), notes.trim(), leafId.ifEmpty { null },
            dueAlarm, parsedPre, parsedTime, existing?.followDay, existing?.followMinute)
        if (runCatching { item.validate() }.isFailure) return invalid("شمارهٔ چک، کد ملی، طول توضیحات یا وضعیت چک را بررسی کنید.")
        save(item)
    }

    Page {
        Title(if (existing == null) "ثبت چک" else "ویرایش چک")
        Choice("جهت", directions.filter { existing?.status != "spent" || it.first == INCOMING }, direction) {
            direction = it
            if (it == INCOMING) leafId = ""
        }
        Field("مبلغ به تومان", amount, { amount = it }, numeric = true)
        Field("تاریخ سررسید شمسی", due, { due = it }, numeric = true, hint = "۱۴۰۵/۰۹/۱۰")
        Field("تاریخ دریافت یا صدور", document, { document = it }, numeric = true)
        Choice("بانک", state.banks.filter { it.enabled || it.id == existing?.bankId }.map { it.id to it.name }, bank) {
            if (it != bank) leafId = ""
            bank = it
        }
        if (direction == OUTGOING && bank.isNotEmpty()) {
            val books = state.books.filter { it.bankId == bank }.associateBy { it.id }
            val claimed = state.cheques.filter { it.id != id }.mapNotNull { it.leafId }.toSet()
            val leaves = state.leaves.filter { it.bookId in books && it.id !in claimed && !it.voided }
            Choice("برگ دسته‌چک", listOf("" to "بدون اتصال") + leaves.map { it.id to "${books[it.bookId]?.label} · ${it.number}" }, leafId) { selected ->
                leafId = selected
                leaves.firstOrNull { it.id == selected }?.let { number = it.number }
            }
        }
        Field("شمارهٔ چک", number, { number = it }, numeric = true, enabled = leafId.isEmpty())
        Field("نام طرف حساب", party, { party = it })
        Toggle("چک صیادی", sayadi) { sayadi = it }
        if (sayadi) Field("شناسهٔ ۱۶ رقمی صیادی", sayad, { sayad = it }, numeric = true)
        Toggle("چک ضمانتی", guarantee) { guarantee = it }
        Field("کد ملی (اختیاری)", national, { national = it }, numeric = true)
        Field("شماره تماس (اختیاری)", phone, { phone = it }, numeric = true)
        Field("توضیحات (اختیاری)", notes, { notes = it }, multiline = true)
        Section("یادآوری")
        Toggle("اعلان روز سررسید", dueAlarm) { dueAlarm = it }
        Field("فاصلهٔ پیش‌یادآوری (صفر تا ۳۰ روز)", pre, { pre = it }, numeric = true)
        Field("ساعت یادآوری", time, { time = it }, numeric = true, hint = "09:00")
        PermissionHint(model)
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
        Button(onClick = ::submit, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("ذخیرهٔ چک") }
    }
    match?.let { duplicate ->
        Confirm("چک مشابه پیدا شد",
            if (duplicate.sayad) "این شناسهٔ صیادی قبلاً ثبت شده است." else "چکی با همین شماره و بانک وجود دارد. ادامه می‌دهید؟",
            close = { match = null }, proceed = {
                match = null
                if (duplicate.sayad) done(duplicate.id) else pending?.let { save(it, true) }
            }, action = if (duplicate.sayad) "مشاهدهٔ چک" else "ثبت با وجود شباهت")
    }
}

@Composable fun DetailPage(id: String, state: LedgerUi, model: LedgerViewModel, edit: (String) -> Unit, deleted: () -> Unit) {
    val item = state.cheques.firstOrNull { it.id == id }
    if (item == null) { Empty("این چک در دفتر موجود نیست."); return }
    var deleting by rememberSaveable(id) { mutableStateOf(false) }
    var status by remember(id) { mutableStateOf<String?>(null) }
    var follow by rememberSaveable(id) { mutableStateOf(false) }
    val busy by model.busy.collectAsState()
    Page {
        Title(item.party)
        Text(money(item.amount), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
        Text(directionName(item.direction) + if (item.guarantee) " · ضمانتی" else "")
        Text("وضعیت ${statusNames[item.status]}")
        Text("سررسید ${dateText(item.dueDay)}")
        item.documentDay?.let { Text("تاریخ دریافت یا صدور ${dateText(it)}") }
        Text("بانک ${state.banks.firstOrNull { it.id == item.bankId }?.name.orEmpty()}")
        Text("شمارهٔ چک ${item.number}")
        item.sayad?.let { Text("شناسهٔ صیادی $it") }
        if (item.nationalId.isNotBlank()) Text("کد ملی ${item.nationalId}")
        if (item.phone.isNotBlank()) Text("شماره تماس ${item.phone}")
        if (item.notes.isNotBlank()) Text(item.notes)
        val leaf = state.leaves.firstOrNull { it.id == item.leafId }
        leaf?.let { linked -> Text("دسته‌چک ${state.books.firstOrNull { it.id == linked.bookId }?.label.orEmpty()}") }
        Choice("تغییر وضعیت", statusNames.toList().filter { it.first != "spent" || item.direction == INCOMING }, item.status) {
            if (it != item.status) status = it
        }
        if (item.status == RETURNED) {
            item.followDay?.let { Text("پیگیری برگشتی ${dateText(it)} · ${timeText(item.followMinute!!)}") }
            OutlinedButton(onClick = { follow = true }, enabled = !busy) { Text("یادآور پیگیری برگشتی") }
            if (item.followDay != null) TextButton(onClick = { model.work { model.repository.follow(id, null, null) } }) { Text("لغو یادآور پیگیری") }
        }
        if (item.status == PENDING) {
            if (item.dueAlarm) Text("یادآور سررسید · ${timeText(item.alarmMinute)}")
            if (item.preDays > 0) Text("پیش‌یادآوری · ${item.preDays} روز قبل")
        }
        PermissionHint(model)
        Row {
            Button(onClick = { edit(id) }, enabled = !busy) { Text("ویرایش چک") }
            TextButton(onClick = { deleting = true }, enabled = !busy) { Text("حذف چک") }
        }
    }
    status?.let { next ->
        Confirm("تغییر وضعیت", "وضعیت این چک به «${statusNames[next]}» تغییر کند؟", { status = null }, {
            status = null; model.work { model.repository.setStatus(id, next) }
        })
    }
    if (deleting) Confirm("حذف چک", "چک از دفتر حذف می‌شود و برگ متصل آزاد خواهد شد.", { deleting = false }, {
        deleting = false; model.work { model.repository.delete(id); deleted() }
    }, "حذف")
    if (follow) {
        var day by remember { mutableStateOf(dateText(item.followDay ?: LocalDate.now().toEpochDay())) }
        var time by remember { mutableStateOf(timeText(item.followMinute ?: (LocalDateTime.now().hour * 60 + LocalDateTime.now().minute + 5).coerceAtMost(1439))) }
        AlertDialog(onDismissRequest = { follow = false }, title = { Text("یادآور پیگیری برگشتی") }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Field("تاریخ پیگیری شمسی", day, { day = it }, numeric = true)
                Field("ساعت پیگیری", time, { time = it }, numeric = true)
            }
        }, confirmButton = { TextButton(onClick = {
            model.work("تاریخ و ساعت آینده و معتبر وارد کنید.") {
                model.repository.follow(id, readDay(day), readTime(time))
                follow = false
            }
        }) { Text("ذخیرهٔ پیگیری") } }, dismissButton = { TextButton(onClick = { follow = false }) { Text("انصراف") } })
    }
}
