package com.jcm.threejd.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jcm.threejd.data.Entries
import com.jcm.threejd.data.ExpenseEntity
import com.jcm.threejd.data.ProjectName
import com.jcm.threejd.domain.ExpenseMath
import com.jcm.threejd.domain.Money
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID

/** The website's expense categories, in the same order as its form. */
val EXPENSE_CATEGORIES = listOf("material", "labor", "other", "family", "health")

/**
 * Add or edit one expense. Saved on the phone at once (works offline) and uploaded on the next sync.
 * [uuid] null = new expense; [projectUuid] pre-selects the project for a new one.
 */
@Composable
fun ExpenseFormScreen(nav: Nav, uuid: String?, projectUuid: String?) {
    val app = LocalApp.current
    val q = app.db.query()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val projects by remember { q.projectNames() }.collectAsState(initial = emptyList())
    val payees by remember { q.payees() }.collectAsState(initial = emptyList())
    val states by remember { app.db.outbox().observeStates() }.collectAsState(initial = emptyList())

    // Load the record being edited once; a new one starts from today's date.
    var loaded by remember { mutableStateOf(uuid == null) }
    var original by remember { mutableStateOf<ExpenseEntity?>(null) }
    var project by remember { mutableStateOf(projectUuid) }
    var category by remember { mutableStateOf("material") }
    var date by remember { mutableStateOf<String?>(LocalDate.now().toString()) }
    var dateRaw by remember { mutableStateOf<String?>(null) }
    var item by remember { mutableStateOf("") }
    var payee by remember { mutableStateOf("") }
    var qty by remember { mutableStateOf("") }
    var price by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var amountTyped by remember { mutableStateOf(uuid != null) } // an edited record keeps its amount until qty/price change
    var note by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var pickDate by remember { mutableStateOf(false) }

    LaunchedEffect(uuid) {
        if (uuid == null) return@LaunchedEffect
        val e = app.db.entries().expense(uuid)
        if (e != null) {
            original = e; project = e.projectUuid; category = e.category; date = e.entryDate; dateRaw = e.entryDateRaw
            item = e.itemName.orEmpty(); payee = e.payee.orEmpty(); qty = ExpenseMath.trimQty(e.quantity).orEmpty()
            price = e.unitPrice?.let { Money.toDecimal(it) }.orEmpty(); amount = Money.toDecimal(e.amount); note = e.note.orEmpty()
        }
        loaded = true
    }

    val materials by remember(project) { project?.let { q.activeMaterials(it) } ?: kotlinx.coroutines.flow.flowOf(emptyList()) }
        .collectAsState(initial = emptyList())

    fun recalc(newQty: String, newPrice: String) {
        val total = ExpenseMath.lineTotal(newQty, newPrice)
        if (total != null) { amount = Money.toDecimal(total); amountTyped = false }
    }

    val rejected = uuid?.let { u -> states.firstOrNull { it.entityUuid == u && it.state == "NEEDS_ATTENTION" } }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BackRow({ nav.pop() }, if (uuid == null) "Add expense" else "Edit expense")
        if (!loaded) { LinearProgressIndicator(Modifier.fillMaxWidth()); return@Column }
        if (uuid != null && original == null) { EmptyNote("This expense no longer exists."); return@Column }
        rejected?.let {
            Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(14.dp)) {
                Text("The website did not accept this expense: ${it.message}. Fix it and save again.",
                    Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodyMedium)
            }
        }

        val options = remember(projects) { listOf<ProjectName?>(null) + projects }
        Picker("Project *", options, options.firstOrNull { it?.uuid == project }, { it?.name ?: "Choose a project" }, { project = it?.uuid })

        Column {
            Text("Category", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EXPENSE_CATEGORIES.forEach { c ->
                    FilterChip(
                        selected = category == c, onClick = { category = c }, label = { Text(categoryLabel(c)) },
                        leadingIcon = { Box(Modifier.size(8.dp).background(Palette.category(c), RoundedCornerShape(4.dp))) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Palette.brand.copy(alpha = 0.22f), selectedLabelColor = MaterialTheme.colorScheme.onSurface,
                        ),
                    )
                }
            }
        }

        // Date: tap to open the calendar.
        Box {
            OutlinedTextField(
                value = date?.let { fmtDate(it) } ?: dateRaw?.let { "$it (not a date)" } ?: "No date",
                onValueChange = {}, readOnly = true, singleLine = true, label = { Text("Date") }, modifier = Modifier.fillMaxWidth(),
                trailingIcon = { if (date != null) TextButton(onClick = { date = null }) { Text("Clear") } },
            )
            Box(Modifier.matchParentSize().padding(end = 72.dp).clickable { pickDate = true })
        }

        SuggestField(
            label = if (category == "material") "Item (pick from the Material List or type)" else "Item / description",
            value = item, onChange = { item = it },
            suggestions = if (category == "material") materials else emptyList(),
            match = { m, t -> m.hardware.contains(t, ignoreCase = true) },
            line = { m -> m.hardware },
            sub = { m -> listOfNotNull(m.location, if (m.price > 0) pesos(m.price) else null).joinToString(" · ") },
            onPick = { m ->
                item = m.hardware
                if (!m.location.isNullOrBlank()) payee = m.location
                if (m.price > 0) { price = Money.toDecimal(m.price); recalc(qty, price) }
            },
        )
        SuggestField(
            label = if (category == "material") "Supplier / payee" else "Payee",
            value = payee, onChange = { payee = it },
            suggestions = payees, match = { p, t -> p.contains(t, ignoreCase = true) && !p.equals(t, ignoreCase = true) },
            line = { it }, sub = { null }, onPick = { payee = it },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Field("Quantity", qty, { qty = it; recalc(it, price) }, Modifier.weight(1f), keyboard = KeyboardType.Decimal)
            Field("Unit price ₱", price, { price = it; recalc(qty, it) }, Modifier.weight(1f), keyboard = KeyboardType.Decimal)
        }
        OutlinedTextField(
            value = amount, onValueChange = { amount = it; amountTyped = true }, singleLine = true,
            label = { Text("Amount ₱ *") }, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            textStyle = MoneyStyle.copy(fontSize = 20.sp),
            supportingText = {
                val total = ExpenseMath.lineTotal(qty, price)
                Text(if (total != null && !amountTyped) "Quantity × unit price" else if (total != null) "Quantity × unit price = ${pesos(total)}" else "Total paid")
            },
        )
        Field("Note", note, { note = it }, singleLine = false)

        ErrorText(error)
        Button(
            enabled = !busy, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Palette.brand, contentColor = Palette.brandInk),
            onClick = {
                val check = ExpenseMath.validate(project, amount, qty, price)
                if (check != null) { error = check; return@Button }
                busy = true; error = null
                val o = original
                val e = ExpenseEntity(
                    uuid = o?.uuid ?: UUID.randomUUID().toString(),
                    serverId = o?.serverId,
                    projectUuid = project!!,
                    category = category,
                    entryDate = date,
                    entryDateRaw = date ?: dateRaw,
                    itemName = item.trim().ifEmpty { null },
                    payee = payee.trim().ifEmpty { null },
                    quantity = ExpenseMath.cleanQty(qty),
                    unitPrice = Money.parse(price),
                    amount = Money.parse(amount)!!,
                    note = note.trim().ifEmpty { null },
                    sourceSheet = o?.sourceSheet ?: "manual",
                    createdAt = o?.createdAt,
                    updatedAt = o?.updatedAt ?: "",
                )
                scope.launch {
                    Entries.saveExpense(app.db, e)
                    app.sync.requestSync()
                    context.toast(if (o == null) "Expense saved. It uploads when online." else "Changes saved.")
                    nav.pop()
                }
            },
        ) { Text(if (busy) "Saving…" else "Save expense", fontWeight = FontWeight.Bold) }

        if (original != null) {
            OutlinedButton(
                onClick = { confirmDelete = true }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text("Delete expense") }
        }
        Spacer(Modifier.height(24.dp))
    }

    if (pickDate) {
        val initial = date?.let { runCatching { LocalDate.parse(it).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() }.getOrNull() }
            ?: System.currentTimeMillis()
        val state = rememberDatePickerState(initialSelectedDateMillis = initial)
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString() }
                    pickDate = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pickDate = false }) { Text("Cancel") } },
        ) { DatePicker(state) }
    }

    if (confirmDelete) {
        val o = original
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this expense?") },
            text = { Text("${o?.itemName ?: o?.payee ?: "Expense"} · ${o?.let { pesos(it.amount) }}\nIt is also removed from the website on the next sync.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    if (o != null) scope.launch {
                        Entries.deleteExpense(app.db, o.uuid)
                        app.sync.requestSync()
                        context.toast("Expense deleted.")
                        nav.pop()
                    }
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

/** Text field with a drop-down of matching suggestions (shown while typing, at most 8). */
@Composable
internal fun <T> SuggestField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    suggestions: List<T>,
    match: (T, String) -> Boolean,
    line: (T) -> String,
    sub: (T) -> String?,
    onPick: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val shown = remember(value, suggestions) {
        val t = value.trim()
        (if (t.isEmpty()) suggestions else suggestions.filter { match(it, t) }).take(8)
    }
    ExposedDropdownMenuBox(expanded = open && shown.isNotEmpty(), onExpandedChange = { open = it }) {
        OutlinedTextField(
            value = value, onValueChange = { onChange(it); open = true }, singleLine = true, label = { Text(label) },
            modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable).fillMaxWidth(),
        )
        ExposedDropdownMenu(expanded = open && shown.isNotEmpty(), onDismissRequest = { open = false }) {
            shown.forEach { s ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(line(s), fontWeight = FontWeight.SemiBold)
                            sub(s)?.takeIf { it.isNotBlank() }?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    },
                    onClick = { onPick(s); open = false },
                )
            }
        }
    }
}

/** Small marker on a list row: waiting to upload, or refused by the website. */
@Composable
fun UploadMark(state: String?) {
    when (state) {
        null -> Unit
        "NEEDS_ATTENTION" -> Pill("Not accepted · tap to fix", MaterialTheme.colorScheme.error)
        else -> Pill("Waiting to upload", Palette.brandHover)
    }
}
