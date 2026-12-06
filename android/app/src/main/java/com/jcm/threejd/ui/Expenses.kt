package com.jcm.threejd.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jcm.threejd.data.ExpenseRow
import com.jcm.threejd.data.ProjectName
import com.jcm.threejd.domain.Money
import com.jcm.threejd.domain.MonthAxis

private const val PAGE = 100

@Composable
fun ExpensesScreen(nav: Nav, initialProject: String?) {
    val app = LocalApp.current
    val q = app.db.query()
    val projects by remember { q.projectNames() }.collectAsState(initial = emptyList())
    val cats by remember { q.categoryTotals() }.collectAsState(initial = emptyList())
    var project by remember { mutableStateOf(initialProject) }
    var category by remember { mutableStateOf<String?>(null) }
    var search by remember { mutableStateOf("") }
    var limit by remember { mutableIntStateOf(PAGE) }
    val rows by remember(project, category, search, limit) { q.expenses(project, category, search.trim(), limit) }.collectAsState(initial = emptyList())
    val total by remember(project, category, search) { q.expensesTotal(project, category, search.trim()) }.collectAsState(initial = 0L)
    val count by remember(project, category, search) { q.expensesCount(project, category, search.trim()) }.collectAsState(initial = 0)
    val projectOptions = remember(projects) { listOf<ProjectName?>(null) + projects }
    val states by remember { app.db.outbox().observeStates() }.collectAsState(initial = emptyList())
    val stateOf = remember(states) { states.associate { it.entityUuid to it.state } }

    Box(Modifier.fillMaxSize()) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { if (initialProject != null) BackRow({ nav.pop() }, "Expenses") else ScreenTitle("Expenses") }
        item { SearchField(search, { search = it; limit = PAGE }, "Search item, payee or note") }
        item {
            Picker("Project", projectOptions, projectOptions.firstOrNull { it?.uuid == project }, { it?.name ?: "All projects" },
                { project = it?.uuid; limit = PAGE })
        }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = category == null, onClick = { category = null; limit = PAGE }, label = { Text("All") }, colors = chipColors())
                (CATEGORY_ORDER.filter { c -> cats.any { it.category == c } }).forEach { c ->
                    FilterChip(
                        selected = category == c, onClick = { category = if (category == c) null else c; limit = PAGE },
                        label = { Text(categoryLabel(c)) },
                        leadingIcon = { Box(Modifier.size(8.dp).background(Palette.category(c), RoundedCornerShape(4.dp))) },
                        colors = chipColors(),
                    )
                }
            }
        }
        item {
            Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Column(Modifier.weight(1f)) {
                            Text("TOTAL", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(Money.format(total), style = MoneyStyle.copy(fontSize = 22.sp))
                        }
                        Text("$count expenses", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (category == null && project == null && search.isBlank() && cats.isNotEmpty()) {
                        val sum = cats.sumOf { it.total }.coerceAtLeast(1)
                        Row(Modifier.fillMaxWidth().padding(top = 10.dp).height(8.dp).clip(RoundedCornerShape(4.dp))) {
                            cats.forEach { c -> Box(Modifier.weight((c.total.toFloat() / sum).coerceAtLeast(0.001f)).fillMaxHeight().background(Palette.category(c.category))) }
                        }
                    }
                }
            }
        }
        items(rows, key = { it.e.uuid }) { r ->
            ExpenseCard(r, showProject = project == null, upload = stateOf[r.e.uuid]) { nav.push(Screen.ExpenseForm(r.e.uuid)) }
        }
        if (rows.size < count) item {
            OutlinedButton(onClick = { limit += PAGE }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Text("Show more (${count - rows.size} left)")
            }
        }
        if (count == 0) item { EmptyNote("No expenses match.") }
    }
        ExtendedFloatingActionButton(
            onClick = { nav.push(Screen.ExpenseForm(projectUuid = project)) },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            containerColor = Palette.brand, contentColor = Palette.brandInk, shape = RoundedCornerShape(18.dp),
            icon = { Text("+", fontSize = 22.sp, fontWeight = FontWeight.Bold) },
            text = { Text("Add expense", fontWeight = FontWeight.Bold) },
        )
    }
}

@Composable
private fun ExpenseCard(r: ExpenseRow, showProject: Boolean, upload: String?, onClick: () -> Unit) {
    Card(onClick = onClick, shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.5.dp)) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
            ExpenseLine(r, showProject)
            if (upload != null) Box(Modifier.padding(start = 52.dp, bottom = 6.dp)) { UploadMark(upload) }
        }
    }
}

/** One expense: category tile, item / payee, project + date, amount (qty × price when known). */
@Composable
fun ExpenseLine(r: ExpenseRow, showProject: Boolean = true) {
    val e = r.e
    val color = Palette.category(e.category)
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).background(color.copy(alpha = 0.13f), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
            Icon(if (e.category == "material") AppIcons.Box else if (e.category == "labor") AppIcons.Person else AppIcons.Expenses,
                null, Modifier.size(19.dp), tint = color)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(e.itemName?.takeIf { it.isNotBlank() } ?: e.payee ?: "Expense", fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val meta = listOfNotNull(
                if (showProject) r.projectName else null,
                fmtDate(e.entryDate, e.entryDateRaw),
                e.payee?.takeIf { it.isNotBlank() && it != e.itemName },
            ).joinToString(" · ")
            Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
            val qty = e.quantity?.takeIf { it.contains('.') }?.trimEnd('0')?.trimEnd('.') ?: e.quantity
            if (!qty.isNullOrBlank() && e.unitPrice != null) {
                Text("$qty × ${pesos(e.unitPrice)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            e.note?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
        Spacer(Modifier.width(8.dp))
        Text(pesos(e.amount), style = MoneyStyle.copy(fontSize = 14.sp))
    }
}

@Composable
fun IncomeScreen(nav: Nav) {
    val app = LocalApp.current
    val q = app.db.query()
    val projects by remember { q.projectNames() }.collectAsState(initial = emptyList())
    var project by remember { mutableStateOf<String?>(null) }
    var limit by remember { mutableIntStateOf(PAGE) }
    val rows by remember(project, limit) { q.incomes(project, limit) }.collectAsState(initial = emptyList())
    val monthly by remember(project) { q.monthlyIncome(project) }.collectAsState(initial = emptyList())
    val projectOptions = remember(projects) { listOf<ProjectName?>(null) + projects }
    var period by rememberSaveable { mutableStateOf(Period.ALL) }
    val data = remember(monthly, period) { MonthlyData(emptyList(), monthly, period) }
    val total = monthly.sumOf { it.total } + rows.filter { it.i.incomeDate == null }.sumOf { it.i.amount }
    val states by remember { app.db.outbox().observeStates() }.collectAsState(initial = emptyList())
    val stateOf = remember(states) { states.associate { it.entityUuid to it.state } }

    Box(Modifier.fillMaxSize()) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { ScreenTitle("Income", "Client payments and other money in") }
        item {
            Picker("Project", projectOptions, projectOptions.firstOrNull { it?.uuid == project }, { it?.name ?: "All projects" },
                { project = it?.uuid; limit = PAGE })
        }
        item {
            var sel by remember(period, project) { mutableStateOf<Int?>(null) }
            ChartCard("Received", Money.format(total), trailing = { PeriodChips(period) { period = it } }) {
                if (data.income.any { it > 0 }) {
                    StackedBarChart(data.labels, listOf(Series("Income", Palette.good, data.income)), sel, { sel = it })
                    val i = sel
                    if (i != null) SelectedMonth(MonthAxis.long(data.months[i]), listOf("Income" to (data.income[i] to Palette.good)))
                } else EmptyNote("No dated income yet.")
            }
        }
        items(rows, key = { it.i.uuid }) { r ->
            Card(onClick = { nav.push(Screen.IncomeForm(r.i.uuid)) },
                shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.5.dp)) {
                Column(Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(40.dp).background(Palette.good.copy(alpha = 0.13f), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                        Icon(AppIcons.ArrowDown, null, Modifier.size(19.dp), tint = Palette.good)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(r.i.payer ?: "Income", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(listOfNotNull(r.projectName, fmtDate(r.i.incomeDate), r.i.method).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        r.i.reference?.takeIf { it.isNotBlank() }?.let { Text("Ref $it", style = MaterialTheme.typography.bodySmall) }
                        r.i.note?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 2) }
                    }
                    Text("+" + pesos(r.i.amount), style = MoneyStyle.copy(fontSize = 14.sp), color = Palette.good)
                }
                stateOf[r.i.uuid]?.let { Box(Modifier.padding(start = 52.dp, top = 6.dp)) { UploadMark(it) } }
                }
            }
        }
        if (rows.size >= limit) item {
            OutlinedButton(onClick = { limit += PAGE }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) { Text("Show more") }
        }
        if (rows.isEmpty()) item { EmptyNote("No income recorded.") }
    }
        ExtendedFloatingActionButton(
            onClick = { nav.push(Screen.IncomeForm(projectUuid = project)) },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            containerColor = Palette.good, contentColor = androidx.compose.ui.graphics.Color.White, shape = RoundedCornerShape(18.dp),
            icon = { Text("+", fontSize = 22.sp, fontWeight = FontWeight.Bold) },
            text = { Text("Record income", fontWeight = FontWeight.Bold) },
        )
    }
}

@Composable
private fun chipColors() = FilterChipDefaults.filterChipColors(
    selectedContainerColor = Palette.brand.copy(alpha = 0.22f), selectedLabelColor = MaterialTheme.colorScheme.onSurface,
)
