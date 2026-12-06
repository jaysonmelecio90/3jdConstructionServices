package com.jcm.threejd.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jcm.threejd.data.ProjectSummary
import com.jcm.threejd.domain.Money
import com.jcm.threejd.domain.MonthAxis

@Composable
fun ProjectsScreen(nav: Nav) {
    val app = LocalApp.current
    val all by remember { app.db.query().projectSummaries() }.collectAsState(initial = emptyList())
    var q by remember { mutableStateOf("") }
    val shown = remember(all, q) {
        if (q.isBlank()) all else all.filter {
            it.name.contains(q, true) || (it.location ?: "").contains(q, true) ||
                (it.owner ?: "").contains(q, true) || (it.clientName ?: "").contains(q, true)
        }
    }
    val totalSpent = all.sumOf { it.projectTotal }
    val totalContract = all.sumOf { it.contractPrice ?: 0 }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { ScreenTitle("Projects", "${all.size} projects · ${Money.compact(totalSpent)} spent" + if (totalContract > 0) " of ${Money.compact(totalContract)} contracted" else "") }
        item { SearchField(q, { q = it }, "Search name, location, owner, client") }
        items(shown, key = { it.uuid }) { p -> ProjectCard(p) { nav.push(Screen.ProjectDetail(p.uuid)) } }
        if (shown.isEmpty()) item { EmptyNote(if (all.isEmpty()) "No projects on this phone yet." else "No project matches.") }
    }
}

@Composable
private fun ProjectCard(p: ProjectSummary, onClick: () -> Unit) {
    val c = p.contractPrice?.takeIf { it > 0 }
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick), shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RingProgress(if (c != null) p.projectTotal.toFloat() / c else 0f, Modifier.size(58.dp), thickness = 6f,
                    label = if (c != null) "${p.projectTotal * 100 / c}%" else "–")
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(p.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val sub = listOfNotNull(p.location, p.clientName ?: p.owner).joinToString(" · ")
                    if (sub.isNotBlank()) Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(AppIcons.Pin, null, Modifier.size(13.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(3.dp))
                        Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text("${p.expenseCount} expenses", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(AppIcons.Chevron, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(12.dp))
            Row {
                Figure("Spent", Money.compact(p.projectTotal), MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
                Figure("Contract", c?.let { Money.compact(it) } ?: "not set", MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
                val rem = p.remaining
                Figure("Remaining", rem?.let { Money.compact(it) } ?: "—",
                    when { rem == null -> MaterialTheme.colorScheme.onSurfaceVariant; rem < 0 -> Palette.bad; else -> Palette.good }, Modifier.weight(1f))
            }
            // Category split of this project's spending as one thin stacked bar.
            val parts = listOf(p.materialTotal to Palette.material, p.laborTotal to Palette.labor, p.otherTotal to Palette.other,
                p.payrollTotal + p.loansTotal + p.advancesTotal to Palette.family).filter { it.first > 0 }
            val sum = parts.sumOf { it.first }
            if (sum > 0) {
                Row(Modifier.fillMaxWidth().padding(top = 12.dp).height(6.dp).clip(RoundedCornerShape(3.dp))) {
                    parts.forEach { (v, col) -> Box(Modifier.weight(v.toFloat() / sum).fillMaxHeight().background(col)) }
                }
            }
        }
    }
}

@Composable
private fun Figure(label: String, value: String, color: Color, modifier: Modifier) {
    Column(modifier) {
        Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, letterSpacing = 0.6.sp)
        Text(value, style = MoneyStyle.copy(fontSize = 15.sp), color = color, maxLines = 1)
    }
}

@Composable
fun ProjectDetailScreen(nav: Nav, uuid: String) {
    val app = LocalApp.current
    val q = app.db.query()
    val all by remember { q.projectSummaries() }.collectAsState(initial = null)
    val p = all?.firstOrNull { it.uuid == uuid }
    val materials by remember(uuid) { q.materials(uuid) }.collectAsState(initial = emptyList())
    val workers by remember(uuid) { q.projectWorkers(uuid) }.collectAsState(initial = emptyList())
    val byMonthCat by remember(uuid) { q.monthlyByCategory(uuid) }.collectAsState(initial = emptyList())
    val incomeMonths by remember(uuid) { q.monthlyIncome(uuid) }.collectAsState(initial = emptyList())
    var period by rememberSaveable { mutableStateOf(Period.ALL) }
    val data = remember(byMonthCat, incomeMonths, period) { MonthlyData(byMonthCat, incomeMonths, period) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        BackRow({ nav.pop() }, "Project")
        if (all != null && p == null) { EmptyNote("This project was removed on the website."); return@Column }
        if (p == null) return@Column
        val c = p.contractPrice?.takeIf { it > 0 }

        // Header card.
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF0F172A), Color(0xFF334155)))).padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(p.name, color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    listOfNotNull(p.location, p.clientName?.let { "Client: $it" } ?: p.owner?.let { "Owner: $it" }).forEach {
                        Text(it, color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall)
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("SPENT", color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.labelSmall)
                    Text(Money.format(p.projectTotal), color = Color.White, style = MoneyStyle.copy(fontSize = 22.sp))
                    Text(if (c != null) "of ${Money.format(c)} contract" else "No contract price set",
                        color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall)
                    p.remaining?.let { r ->
                        Text(if (r < 0) "Over budget by ${Money.format(-r)}" else "${Money.format(r)} remaining",
                            color = if (r < 0) Color(0xFFFCA5A5) else Color(0xFF6EE7B7), style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(top = 4.dp))
                    }
                }
                if (c != null) {
                    Box(Modifier.size(96.dp), contentAlignment = Alignment.Center) {
                        RingProgress(p.projectTotal.toFloat() / c, Modifier.fillMaxSize(), thickness = 9f)
                        Text("${p.projectTotal * 100 / c}%", color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Where the money went.
        val slices = listOf(
            Slice("Materials", p.materialTotal, Palette.material), Slice("Labor", p.laborTotal, Palette.labor),
            Slice("Other expenses", p.otherTotal, Palette.other), Slice("Payroll", p.payrollTotal, Palette.health),
            Slice("Loans (net)", p.loansTotal, Palette.family), Slice("Cash advances", p.advancesTotal, Palette.brandHover),
        ).filter { it.value > 0 }
        if (slices.isNotEmpty()) {
            ChartCard("Where the money went", null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DonutChart(slices, Modifier.size(140.dp), thickness = 20f) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("TOTAL", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(Money.compact(p.projectTotal), style = MoneyStyle.copy(fontSize = 16.sp))
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) { slices.forEach { LegendRow(it, p.projectTotal) } }
                }
                if (p.incomeTotal != 0L) {
                    HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    KeyValue("Income received", Money.format(p.incomeTotal), color = Palette.good, bold = true)
                }
            }
        }

        // Monthly spending for this project.
        if (data.spend.any { it > 0 }) {
            var sel by remember(period) { mutableStateOf<Int?>(null) }
            ChartCard("Monthly spend", "Dated expenses", trailing = { PeriodChips(period) { period = it } }) {
                StackedBarChart(data.labels, data.spendSeries, sel, { sel = it })
                val i = sel
                if (i != null) SelectedMonth(MonthAxis.long(data.months[i]),
                    data.spendSeries.filter { it.values[i] > 0 }.map { it.label to (it.values[i] to it.color) } +
                        listOf("Total" to (data.spend[i] to MaterialTheme.colorScheme.onSurface)))
                else LegendLine(data.spendSeries.map { it.label to it.color }, "Tap a bar")
            }
        }

        Button(onClick = { nav.push(Screen.Expenses(uuid)) }, modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(14.dp)) {
            Icon(AppIcons.Expenses, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
            Text("View ${p.expenseCount} expenses", fontWeight = FontWeight.SemiBold)
        }

        if (workers.isNotEmpty()) {
            ChartCard("Workers on this project", "${workers.size} assigned") {
                workers.forEach { w ->
                    Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(34.dp).background(Palette.labor.copy(alpha = 0.14f), CircleShape), contentAlignment = Alignment.Center) {
                            Text(w.name.take(1).uppercase(), color = Palette.labor, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(w.name, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                        w.designation?.let { Pill(it, Palette.muted) }
                    }
                }
            }
        }

        if (materials.isNotEmpty()) {
            ChartCard("Material list", "${materials.size} item${if (materials.size == 1) "" else "s"} · ${Money.compact(materials.sumOf { it.price })}") {
                materials.forEachIndexed { i, m ->
                    if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(34.dp).background(Palette.material.copy(alpha = 0.12f), RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                            Icon(AppIcons.Box, null, Modifier.size(17.dp), tint = Palette.material)
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(m.hardware, fontWeight = FontWeight.SemiBold, maxLines = 2)
                            val sub = listOfNotNull(m.location, m.itemDate?.let { fmtDate(it) }).joinToString(" · ")
                            if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (m.status != "active") Pill("Not active", Palette.muted)
                        Text(pesos(m.price), style = MoneyStyle.copy(fontSize = 13.sp), modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}
