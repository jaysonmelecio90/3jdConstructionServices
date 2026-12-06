package com.jcm.threejd.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jcm.threejd.data.Entries
import com.jcm.threejd.data.IncomeEntity
import com.jcm.threejd.data.ProjectName
import com.jcm.threejd.domain.Money
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID

/** Same choices as the website's income form (assets/js/income.js). */
val INCOME_METHODS = listOf("Bank", "Cash", "Cheque", "GCash", "Maya", "Bank Transfer")

/**
 * Record or edit money received. Saved on the phone at once (works offline), uploaded on the next sync.
 * The project is optional, as on the website (money not tied to one project).
 */
@Composable
fun IncomeFormScreen(nav: Nav, uuid: String?, projectUuid: String?) {
    val app = LocalApp.current
    val q = app.db.query()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val projects by remember { q.projectNames() }.collectAsState(initial = emptyList())
    val payers by remember { q.payers() }.collectAsState(initial = emptyList())
    val states by remember { app.db.outbox().observeStates() }.collectAsState(initial = emptyList())

    var loaded by remember { mutableStateOf(uuid == null) }
    var original by remember { mutableStateOf<IncomeEntity?>(null) }
    var project by remember { mutableStateOf(projectUuid) }
    var date by remember { mutableStateOf<String?>(LocalDate.now().toString()) }
    var amount by remember { mutableStateOf("") }
    var payer by remember { mutableStateOf("") }
    var payerTyped by remember { mutableStateOf(uuid != null) }
    var method by remember { mutableStateOf<String?>(null) }
    var reference by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    LaunchedEffect(uuid) {
        if (uuid == null) return@LaunchedEffect
        app.db.entries().income(uuid)?.let { i ->
            original = i; project = i.projectUuid; date = i.incomeDate; amount = Money.toDecimal(i.amount)
            payer = i.payer.orEmpty(); method = i.method; reference = i.reference.orEmpty(); note = i.note.orEmpty()
        }
        loaded = true
    }
    // A new income for a project: suggest that project's client as the payer (until the person types one).
    LaunchedEffect(project) {
        val p = project
        if (!payerTyped && p != null) q.clientOf(p)?.let { payer = it }
    }

    val rejected = uuid?.let { u -> states.firstOrNull { it.entityUuid == u && it.state == "NEEDS_ATTENTION" } }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BackRow({ nav.pop() }, if (uuid == null) "Record income" else "Edit income")
        if (!loaded) { LinearProgressIndicator(Modifier.fillMaxWidth()); return@Column }
        if (uuid != null && original == null) { EmptyNote("This income no longer exists."); return@Column }
        rejected?.let {
            Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(14.dp)) {
                Text("The website did not accept this income: ${it.message}. Fix it and save again.",
                    Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodyMedium)
            }
        }

        val options = remember(projects) { listOf<ProjectName?>(null) + projects }
        Picker("Project", options, options.firstOrNull { it?.uuid == project }, { it?.name ?: "No project (general)" }, { project = it?.uuid })

        OutlinedTextField(
            value = amount, onValueChange = { amount = it }, singleLine = true,
            label = { Text("Amount received ₱ *") }, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            textStyle = MoneyStyle.copy(fontSize = 20.sp, color = Palette.good),
        )
        DateField("Date received", date) { date = it }

        Column {
            Text("Method", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // An imported method not in the list still shows, so editing never loses it.
                (INCOME_METHODS + listOfNotNull(method?.takeIf { it !in INCOME_METHODS })).forEach { m ->
                    FilterChip(
                        selected = method == m, onClick = { method = if (method == m) null else m }, label = { Text(m) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Palette.good.copy(alpha = 0.2f), selectedLabelColor = MaterialTheme.colorScheme.onSurface,
                        ),
                    )
                }
            }
        }
        SuggestField(
            label = "Payer (client / source)", value = payer, onChange = { payer = it; payerTyped = true },
            suggestions = payers, match = { p, t -> p.contains(t, ignoreCase = true) && !p.equals(t, ignoreCase = true) },
            line = { it }, sub = { null }, onPick = { payer = it; payerTyped = true },
        )
        Field("Reference (cheque no. / transaction ref)", reference, { reference = it })
        Field("Note", note, { note = it }, singleLine = false)

        ErrorText(error)
        Button(
            enabled = !busy, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Palette.good, contentColor = androidx.compose.ui.graphics.Color.White),
            onClick = {
                val cents = Money.parse(amount)
                error = when {
                    amount.isBlank() -> "Enter the amount."
                    cents == null -> "The amount is not a number."
                    cents < 0 -> "The amount cannot be negative."
                    else -> null
                }
                if (error != null) return@Button
                busy = true
                val o = original
                val i = IncomeEntity(
                    uuid = o?.uuid ?: UUID.randomUUID().toString(), serverId = o?.serverId, projectUuid = project,
                    incomeDate = date, amount = cents!!, payer = payer.trim().ifEmpty { null }, method = method,
                    reference = reference.trim().ifEmpty { null }, note = note.trim().ifEmpty { null }, updatedAt = o?.updatedAt ?: "",
                )
                scope.launch {
                    Entries.saveIncome(app.db, i)
                    app.sync.requestSync()
                    context.toast(if (o == null) "Income saved. It uploads when online." else "Changes saved.")
                    nav.pop()
                }
            },
        ) { Text(if (busy) "Saving…" else "Save income", fontWeight = FontWeight.Bold) }

        if (original != null) {
            OutlinedButton(
                onClick = { confirmDelete = true }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text("Delete income") }
        }
        Spacer(Modifier.height(24.dp))
    }

    if (confirmDelete) {
        val o = original
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this income?") },
            text = { Text("${o?.payer ?: "Income"} · ${o?.let { pesos(it.amount) }}\nIt is also removed from the website on the next sync.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    if (o != null) scope.launch {
                        Entries.deleteIncome(app.db, o.uuid)
                        app.sync.requestSync()
                        context.toast("Income deleted.")
                        nav.pop()
                    }
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

/** Read-only date box; tap opens the calendar, "Clear" removes the date. Dates are "yyyy-MM-dd". */
@Composable
fun DateField(label: String, date: String?, onChange: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedTextField(
            value = date?.let { fmtDate(it) } ?: "No date", onValueChange = {}, readOnly = true, singleLine = true,
            label = { Text(label) }, modifier = Modifier.fillMaxWidth(),
            trailingIcon = { if (date != null) TextButton(onClick = { onChange(null) }) { Text("Clear") } },
        )
        Box(Modifier.matchParentSize().padding(end = 72.dp).clickable { open = true })
    }
    if (open) {
        val initial = date?.let { runCatching { LocalDate.parse(it).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() }.getOrNull() }
            ?: System.currentTimeMillis()
        val state = rememberDatePickerState(initialSelectedDateMillis = initial)
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { onChange(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString()) }
                    open = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text("Cancel") } },
        ) { DatePicker(state) }
    }
}
