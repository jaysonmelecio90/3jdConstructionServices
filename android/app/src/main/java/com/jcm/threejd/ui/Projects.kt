package com.jcm.threejd.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jcm.threejd.data.ProjectSummary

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

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { ScreenTitle("Projects", "${all.size} projects") }
        item { Field("Search name, location, owner, client", q, { q = it }) }
        items(shown, key = { it.uuid }) { p -> ProjectCard(p) { nav.push(Screen.ProjectDetail(p.uuid)) } }
        if (shown.isEmpty()) item { EmptyNote(if (all.isEmpty()) "No projects on this phone yet." else "No project matches.") }
    }
}

@Composable
private fun ProjectCard(p: ProjectSummary, onClick: () -> Unit) {
    Panel(Modifier.clickable(onClick = onClick)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(p.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val sub = listOfNotNull(p.location, p.clientName ?: p.owner).joinToString(" · ")
                if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            Text("›", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(8.dp))
        Row {
            Column(Modifier.weight(1f)) {
                Text("SPENT", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(pesos(p.projectTotal), style = MoneyStyle)
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                Text(if (p.remaining != null) "REMAINING" else "CONTRACT", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val rem = p.remaining
                Text(
                    if (rem != null) pesos(rem) else "not set", style = MoneyStyle,
                    color = when { rem == null -> MaterialTheme.colorScheme.onSurfaceVariant; rem < 0 -> Palette.bad; else -> Palette.good },
                )
            }
        }
        p.contractPrice?.takeIf { it > 0 }?.let { c ->
            val used = (p.projectTotal.toFloat() / c).coerceIn(0f, 1f)
            LinearProgressIndicator(
                progress = { used }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                color = if (p.projectTotal > c) Palette.bad else Palette.brand, trackColor = MaterialTheme.colorScheme.surfaceVariant,
            )
            Text("${(p.projectTotal * 100 / c)}% of contract ${pesos(c)}", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
        }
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

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        BackRow({ nav.pop() }, p?.name ?: "Project")
        if (all != null && p == null) { EmptyNote("This project was removed on the website."); return@Column }
        if (p == null) return@Column

        Panel {
            p.location?.let { KeyValue("Location", it) }
            (p.clientName ?: p.owner)?.let { KeyValue(if (p.clientName != null) "Client" else "Owner", it) }
            KeyValue("Contract price", p.contractPrice?.let { pesos(it) } ?: "not set", bold = true)
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard("Total spent", pesos(p.projectTotal), Modifier.weight(1f), accent = Palette.material)
            val rem = p.remaining
            StatCard("Remaining", rem?.let { pesos(it) } ?: "—", Modifier.weight(1f),
                accent = if ((rem ?: 0) < 0) Palette.bad else Palette.good,
                valueColor = when { rem == null -> androidx.compose.ui.graphics.Color.Unspecified; rem < 0 -> Palette.bad; else -> Palette.good })
        }

        SectionTitle("Where the money went")
        Panel {
            KeyValue("Materials", pesos(p.materialTotal), color = Palette.material)
            KeyValue("Labor (expenses)", pesos(p.laborTotal), color = Palette.labor)
            KeyValue("Other expenses", pesos(p.otherTotal), color = Palette.other)
            KeyValue("Payroll", pesos(p.payrollTotal))
            KeyValue("Loans (net of repayments)", pesos(p.loansTotal))
            KeyValue("Cash advances", pesos(p.advancesTotal))
            HorizontalDivider(Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant)
            KeyValue("Total", pesos(p.projectTotal), bold = true)
            if (p.incomeTotal != 0L) KeyValue("Income received", pesos(p.incomeTotal), color = Palette.good)
        }
        OutlinedButton(onClick = { nav.push(Screen.Expenses(uuid)) }, modifier = Modifier.fillMaxWidth()) {
            Text("View ${p.expenseCount} expenses")
        }

        if (workers.isNotEmpty()) {
            SectionTitle("Workers on this project")
            Panel {
                workers.forEach { w ->
                    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(w.name, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                        w.designation?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }
        }

        if (materials.isNotEmpty()) {
            SectionTitle("Material list")
            Panel {
                materials.forEachIndexed { i, m ->
                    if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(m.hardware, fontWeight = FontWeight.SemiBold, maxLines = 2)
                            val sub = listOfNotNull(m.location, m.itemDate?.let { fmtDate(it) }).joinToString(" · ")
                            if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (m.status != "active") Pill("Not active", Palette.muted)
                        Text(pesos(m.price), style = MoneyStyle, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
    }
}
