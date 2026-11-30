package ir.checkneshan.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import ir.checkneshan.app.data.*

@Composable fun Page(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
}

@Composable fun Title(text: String) { Text(text, style = MaterialTheme.typography.headlineSmall) }
@Composable fun Section(text: String) { Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary) }
@Composable fun Empty(text: String) { Text(text, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }

@Composable fun Field(label: String, value: String, change: (String) -> Unit, modifier: Modifier = Modifier.fillMaxWidth(),
                      numeric: Boolean = false, secret: Boolean = false, multiline: Boolean = false, enabled: Boolean = true, hint: String? = null) {
    OutlinedTextField(value, change, modifier, enabled = enabled, label = { Text(label) },
        placeholder = hint?.let { { Text(it) } }, singleLine = !multiline,
        textStyle = if (numeric || secret) TextStyle(textDirection = TextDirection.Ltr) else LocalTextStyle.current,
        keyboardOptions = KeyboardOptions(keyboardType = when {
            secret -> KeyboardType.Password
            numeric -> KeyboardType.Ascii
            else -> KeyboardType.Text
        }), visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None)
}

@Composable fun <T> Choice(label: String, values: List<Pair<T, String>>, selected: T?, change: (T) -> Unit) {
    var shown by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        OutlinedButton(onClick = { shown = true }, enabled = values.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
            Text(label + " · " + (values.firstOrNull { it.first == selected }?.second ?: "انتخاب کنید"))
        }
        DropdownMenu(shown, { shown = false }) {
            values.forEach { (value, title) -> DropdownMenuItem(text = { Text(title) }, onClick = { shown = false; change(value) }) }
        }
    }
}

@Composable fun Toggle(label: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked, change)
    }
}

@Composable fun Confirm(title: String, content: String, close: () -> Unit, proceed: () -> Unit, action: String = "تأیید") {
    AlertDialog(onDismissRequest = close, title = { Text(title) }, text = { Text(content) },
        confirmButton = { TextButton(onClick = proceed) { Text(action) } },
        dismissButton = { TextButton(onClick = close) { Text("انصراف") } })
}

@Composable fun ChequeCard(item: Cheque, bank: String?, open: () -> Unit) {
    ElevatedCard(onClick = open, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(item.party, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Text(money(item.amount), color = MaterialTheme.colorScheme.primary)
            }
            Text(listOf(directionName(item.direction), dateText(item.dueDay), statusNames[item.status].orEmpty(), bank.orEmpty())
                .filter { it.isNotEmpty() }.joinToString(" · "), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

fun directionName(value: String) = if (value == OUTGOING) "پرداختی" else "دریافتی"
val directions = listOf(INCOMING to "دریافتی", OUTGOING to "پرداختی")
fun sanitizeAmount(text: String) = digits(text).filterNot { it in listOf(',', '٬', ' ') }.toLong()
