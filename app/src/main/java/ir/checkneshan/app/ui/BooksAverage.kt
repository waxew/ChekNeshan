package ir.checkneshan.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import ir.checkneshan.app.LedgerUi
import ir.checkneshan.app.LedgerViewModel
import ir.checkneshan.app.data.*
import java.time.LocalDate

@Composable fun BooksPage(state: LedgerUi, create: () -> Unit, open: (String) -> Unit) {
    var archived by rememberSaveable { mutableStateOf(false) }
    val claimed = state.cheques.mapNotNull { it.leafId }.toSet()
    val counts = state.leaves.groupBy { it.bookId }
    Page {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Title("دسته‌چک‌ها")
            Button(onClick = create) { Text("دسته‌چک جدید") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(!archived, { archived = false }, { Text("فعال") })
            FilterChip(archived, { archived = true }, { Text("تمام‌شده") })
        }
        val listed = state.books.filter { book -> counts[book.id].orEmpty().none { !it.voided && it.id !in claimed } == archived }
        if (listed.isEmpty()) Empty("دسته‌چکی در این بخش نیست.")
        listed.forEach { book ->
            val leaves = counts[book.id].orEmpty()
            val free = leaves.count { !it.voided && it.id !in claimed }
            ElevatedCard(onClick = { open(book.id) }, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(book.label, style = MaterialTheme.typography.titleMedium)
                    Text("${state.banks.firstOrNull { it.id == book.bankId }?.name.orEmpty()} · $free برگ آزاد از ${leaves.size}")
                }
            }
        }
    }
}

@Composable fun BookForm(state: LedgerUi, model: LedgerViewModel, done: () -> Unit) {
    var bank by rememberSaveable { mutableStateOf("") }
    var label by rememberSaveable { mutableStateOf("") }
    var manual by rememberSaveable { mutableStateOf(false) }
    var first by rememberSaveable { mutableStateOf("") }
    var count by rememberSaveable { mutableStateOf("") }
    var values by rememberSaveable { mutableStateOf("") }
    val busy by model.busy.collectAsState()
    val numbers = remember(manual, first, count, values) {
        runCatching {
            if (manual) {
                digits(values).trim().split(Regex("[\\s,،;؛]+")).filter { it.isNotBlank() }.also {
                    require(it.size in 1..1000 && it.all { number -> number.matches(Regex("[0-9]{1,40}")) })
                    require(it.size == it.distinct().size)
                }
            } else {
                val start = digits(first).trim()
                val size = digits(count).trim().toInt()
                require(size in 1..1000 && start.matches(Regex("[0-9]{1,40}")))
                val base = start.toBigInteger()
                List(size) { (base + it.toBigInteger()).toString().padStart(start.length, '0') }.also {
                    require(it.last().length <= 40)
                }
            }
        }.getOrNull()
    }
    Page {
        Title("دسته‌چک جدید")
        Choice("بانک", state.banks.filter { it.enabled }.map { it.id to it.name }, bank) { bank = it }
        Field("عنوان دسته‌چک", label, { label = it })
        Toggle("ورود شمارهٔ برگ‌ها به‌صورت دستی", manual) { manual = it }
        if (manual) Field("شمارهٔ هر برگ در یک خط", values, { values = it }, numeric = true, multiline = true)
        else {
            Field("شمارهٔ اولین برگ", first, { first = it }, numeric = true)
            Field("تعداد برگ‌ها", count, { count = it }, numeric = true)
        }
        if (numbers != null) {
            Section("پیش‌نمایش ${numbers.size} برگ")
            Text(numbers.take(12).joinToString("، ") + if (numbers.size > 12) " … ${numbers.last()}" else "")
        } else if ((manual && values.isNotBlank()) || (!manual && first.isNotBlank() && count.isNotBlank())) {
            Text("شماره‌ها باید عددی و در هر دسته یکتا باشند.", color = MaterialTheme.colorScheme.error)
        }
        Button(onClick = {
            model.work("دسته‌چک ذخیره نشد. عنوان، بانک و شماره‌ها را بررسی کنید.") {
                model.repository.addBook(bank, label, requireNotNull(numbers)); done()
            }
        }, enabled = numbers != null && bank.isNotBlank() && label.isNotBlank() && !busy) { Text("ذخیرهٔ دسته‌چک") }
    }
}

@Composable fun BookPage(id: String, state: LedgerUi, model: LedgerViewModel, open: (String) -> Unit, add: (String) -> Unit) {
    val book = state.books.firstOrNull { it.id == id }
    if (book == null) { Empty("دسته‌چک در دفتر موجود نیست."); return }
    val used = state.cheques.filter { it.leafId != null }.associateBy { it.leafId }
    val leaves = state.leaves.filter { it.bookId == id }
    var voiding by rememberSaveable { mutableStateOf<String?>(null) }
    Page {
        Title(book.label)
        Text(state.banks.firstOrNull { it.id == book.bankId }?.name.orEmpty())
        Text("${leaves.count { !it.voided && it.id !in used }} برگ آزاد از ${leaves.size}")
        leaves.forEach { leaf ->
            val cheque = used[leaf.id]
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text("برگ ${leaf.number}", style = MaterialTheme.typography.titleMedium)
                    when {
                        cheque != null -> TextButton(onClick = { open(cheque.id) }) { Text("مشاهدهٔ چک متصل") }
                        leaf.voided -> Text("باطل‌شده")
                        else -> Row {
                            TextButton(onClick = { add(leaf.id) }) { Text("ثبت چک از این برگ") }
                            TextButton(onClick = { voiding = leaf.id }) { Text("ابطال برگ") }
                        }
                    }
                }
            }
        }
    }
    voiding?.let { value ->
        Confirm("ابطال برگ", "این برگ دیگر برای ثبت چک قابل انتخاب نخواهد بود.", { voiding = null }, {
            voiding = null
            model.work { model.repository.voidLeaf(value) }
        }, "ابطال")
    }
}

@Composable fun AveragePage(state: LedgerUi) {
    val context = LocalContext.current
    var direction by rememberSaveable { mutableStateOf(INCOMING) }
    var choose by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var amount by rememberSaveable { mutableStateOf("") }
    var day by rememberSaveable { mutableStateOf(dateText(LocalDate.now().toEpochDay())) }
    var error by remember { mutableStateOf("") }
    val choices = remember(direction) { mutableStateListOf<String>() }
    val manual = remember(direction) { mutableStateListOf<AverageRow>() }
    val selected = state.cheques.filter { it.id in choices && it.direction == direction }
    val all = manual + selected.map { AverageRow(it.dueDay, it.amount) }
    val result = if (all.size >= 2) runCatching { average(all) }.getOrNull() else null
    Page {
        Title("رأس‌گیری")
        Choice("جهت چک‌ها", directions, direction) { direction = it; error = "" }
        OutlinedButton(onClick = { choose = !choose }) { Text("انتخاب از دفتر · ${selected.size} چک") }
        if (choose) {
            Field("نام یا شمارهٔ چک", query, { query = it })
            val needle = normalizedText(query)
            val found = state.cheques.filter {
                it.direction == direction && (normalizedText(it.party).contains(needle, true) || it.number.contains(needle))
            }
            if (found.isEmpty()) Empty("چکی در این جهت پیدا نشد.")
            found.forEach { row ->
                Toggle("${row.party} · ${dateText(row.dueDay)} · ${money(row.amount)}", row.id in choices) { selectedState ->
                    if (selectedState) choices.add(row.id) else choices.remove(row.id)
                }
            }
        }
        Section("ورود دستی")
        Field("مبلغ به تومان", amount, { amount = it }, numeric = true)
        Field("تاریخ شمسی", day, { day = it }, numeric = true)
        OutlinedButton(onClick = {
            val row = runCatching {
                AverageRow(readDay(day), sanitizeAmount(amount).also { require(it > 0) })
            }.getOrNull()
            if (row == null) error = "تاریخ شمسی و مبلغ مثبت وارد کنید."
            else { manual.add(row); amount = ""; error = "" }
        }) { Text("افزودن ردیف") }
        if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
        manual.forEachIndexed { index, row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${dateText(row.day)} · ${money(row.amount)}", modifier = Modifier.weight(1f))
                TextButton(onClick = { manual.removeAt(index) }) { Text("حذف") }
            }
        }
        if (result == null) Empty("برای محاسبه دست‌کم دو ردیف اضافه کنید.")
        else {
            val output = "رأس چک‌های ${directionName(direction)}\nتاریخ رأس ${dateText(result.first)}\nتعداد ${all.size}\nجمع ${money(result.second)}"
            ElevatedCard(Modifier.fillMaxWidth()) { Text(output, Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium) }
            Row {
                TextButton(onClick = {
                    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("رأس چک‌ها", output))
                }) { Text("کپی متن") }
                TextButton(onClick = {
                    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, output), "اشتراک رأس چک‌ها"))
                }) { Text("اشتراک متن") }
            }
        }
    }
}
