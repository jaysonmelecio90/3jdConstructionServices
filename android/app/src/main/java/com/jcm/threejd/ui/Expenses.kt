package com.jcm.threejd.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jcm.threejd.data.ExpenseRow
import com.jcm.threejd.data.ProjectName

private val CATEGORIES = listOf<String?>(null, "material", "labor", "other", "family", "health")
private const val PAGE = 100

@Composable
fun ExpensesScreen(nav: Nav, initialProject: String?) {
    val app = LocalApp.current
    val q = app.db.query()
    val projects by remember { q.projectNames() }.collectAsState(initial = emptyList())
    var project by remember { mutableStateOf(initialProject) }
    var category by remember { mutableStateOf<String?>(null) }
    var search by remember { mutableStateOf("") }
    var limit by remember { mutableIntStateOf(PAGE) }
    val rows by remember(project, category, search, limit) { q.expenses(project, category, search.trim(), limit) }.collectAsState(initial = emptyList())
    val total by remember(project, category, search) { q.expensesTotal(project, category, search.trim()) }.collectAsState(initial = 0L)
    val count by remember(project, category, search) { q.expensesCount(project, category, search.trim()) }.collectAsState(initial = 0)

    val projectOptions = remember(projects) { listOf<ProjectName?>(null) + projects }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            if (initialProject != null) BackRow({ nav.pop() }, "Expenses") else ScreenTitle("Expenses")
        }
        item {
            Picker("Project", projectOptions, projectOptions.firstOrNull { it?.uuid == project }, { it?.name ?: "All projects" },
                { project = it?.uuid; limit = PAGE })
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Picker("Category", CATEGORIES, category, { it?.let(::categoryLabel) ?: "All" }, { category = it; limit = PAGE }, Modifier.weight(1f))
                Field("Search", search, { search = it; limit = PAGE }, Modifier.weight(1.4f))
            }
        }
        item {
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("$count expenses", Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(pesos(total), style = MoneyStyle)
                }
            }
        }
        items(rows, key = { it.e.uuid }) { r -> Panel { ExpenseLine(r, showProject = project == null) } }
        if (rows.size < count) item {
            OutlinedButton(onClick = { limit += PAGE }, modifier = Modifier.fillMaxWidth()) { Text("Show more (${count - rows.size} left)") }
        }
        if (count == 0) item { EmptyNote("No expenses match.") }
    }
}

/** One expense: item / payee, project + date, category pill, amount (qty × price when known). */
@Composable
fun ExpenseLine(r: ExpenseRow, showProject: Boolean = true) {
    val e = r.e
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(e.itemName?.takeIf { it.isNotBlank() } ?: e.payee ?: "Expense", fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val meta = listOfNotNull(
                if (showProject) r.projectName else null,
                fmtDate(e.entryDate, e.entryDateRaw),
                e.payee?.takeIf { it.isNotBlank() && it != e.itemName },
            ).joinToString(" · ")
            Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
            val qty = e.quantity?.trimEnd('0')?.trimEnd('.')
            if (!qty.isNullOrBlank() && e.unitPrice != null) {
                Text("$qty × ${pesos(e.unitPrice)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            e.note?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(pesos(e.amount), style = MoneyStyle)
            Spacer(Modifier.height(2.dp))
            Pill(categoryLabel(e.category), Palette.category(e.category))
        }
    }
}

@Composable
fun IncomeScreen() {
    val app = LocalApp.current
    val q = app.db.query()
    val projects by remember { q.projectNames() }.collectAsState(initial = emptyList())
    var project by remember { mutableStateOf<String?>(null) }
    var limit by remember { mutableIntStateOf(PAGE) }
    val rows by remember(project, limit) { q.incomes(project, limit) }.collectAsState(initial = emptyList())
    val projectOptions = remember(projects) { listOf<ProjectName?>(null) + projects }
    val total = rows.sumOf { it.i.amount }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { ScreenTitle("Income", "Client payments and other money in") }
        item {
            Picker("Project", projectOptions, projectOptions.firstOrNull { it?.uuid == project }, { it?.name ?: "All projects" },
                { project = it?.uuid; limit = PAGE })
        }
        item {
            Panel {
                Row {
                    Text("${rows.size} receipts", Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(pesos(total), style = MoneyStyle, color = Palette.good)
                }
            }
        }
        items(rows, key = { it.i.uuid }) { r ->
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(r.i.payer ?: "Income", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(listOfNotNull(r.projectName, fmtDate(r.i.incomeDate), r.i.method).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        r.i.reference?.takeIf { it.isNotBlank() }?.let { Text("Ref $it", style = MaterialTheme.typography.bodySmall) }
                        r.i.note?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 2) }
                    }
                    Text(pesos(r.i.amount), style = MoneyStyle, color = Palette.good)
                }
            }
        }
        if (rows.size >= limit) item {
            OutlinedButton(onClick = { limit += PAGE }, modifier = Modifier.fillMaxWidth()) { Text("Show more") }
        }
        if (rows.isEmpty()) item { EmptyNote("No income recorded.") }
    }
}
