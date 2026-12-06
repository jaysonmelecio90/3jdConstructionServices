package com.jcm.threejd.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jcm.threejd.data.Totals
import com.jcm.threejd.domain.Money

@Composable
fun DashboardScreen(nav: Nav) {
    val app = LocalApp.current
    val q = app.db.query()
    val totals by remember { q.totals() }.collectAsState(initial = Totals(0, 0, 0, 0, 0))
    val cats by remember { q.categoryTotals() }.collectAsState(initial = emptyList())
    val months by remember { q.monthlySpend(6) }.collectAsState(initial = emptyList())
    val projects by remember { q.projectSummaries() }.collectAsState(initial = emptyList())
    val incomes by remember { q.incomes(null, 5) }.collectAsState(initial = emptyList())
    val expenses by remember { q.expenses(null, null, "", 5) }.collectAsState(initial = emptyList())
    val company by remember { q.company() }.collectAsState(initial = null)

    val moneyOut = totals.expenseTotal + totals.payrollTotal + totals.loansNet + totals.advancesTotal
    val bank = totals.incomeTotal - moneyOut

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ScreenTitle("Company Overview", company?.companyName ?: "3J & D Construction")

        StatCard(
            "Bank balance", pesos(bank), Modifier.fillMaxWidth(),
            accent = if (bank < 0) Palette.bad else Palette.good, valueColor = if (bank < 0) Palette.bad else Palette.good,
            sub = if (bank < 0) "Cash deficit" else "Money in − money out",
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard("Money in", pesos(totals.incomeTotal), Modifier.weight(1f), accent = Palette.labor, sub = "Income recorded")
            StatCard("Money out", pesos(moneyOut), Modifier.weight(1f), accent = Palette.material, sub = "Expenses + payroll + loans + advances")
        }

        if (cats.isNotEmpty()) {
            SectionTitle("Spend by category")
            Panel {
                val max = cats.maxOf { it.total }.coerceAtLeast(1)
                cats.forEach { c ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                        Text(categoryLabel(c.category), Modifier.width(76.dp), style = MaterialTheme.typography.bodyMedium)
                        Box(Modifier.weight(1f).height(10.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(5.dp))) {
                            Box(Modifier.fillMaxWidth((c.total.toFloat() / max).coerceIn(0.02f, 1f)).fillMaxHeight()
                                .background(Palette.category(c.category), RoundedCornerShape(5.dp)))
                        }
                        Text(Money.compact(c.total), Modifier.width(72.dp).padding(start = 8.dp), style = MoneyStyle, maxLines = 1)
                    }
                }
            }
        }

        if (months.isNotEmpty()) {
            SectionTitle("Spend per month")
            Panel {
                val ordered = months.reversed()
                val max = ordered.maxOf { it.total }.coerceAtLeast(1)
                Row(Modifier.fillMaxWidth().height(120.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                    ordered.forEach { m ->
                        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Bottom, horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(Money.compact(m.total), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                            Box(Modifier.fillMaxWidth().fillMaxHeight((m.total.toFloat() / max).coerceIn(0.03f, 0.8f))
                                .background(Palette.brand, RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp)))
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ordered.forEach { m ->
                        Text(monthShort(m.month), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        if (projects.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionTitle("Top projects")
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { nav.root(Screen.Projects) }) { Text("All projects") }
            }
            Panel {
                projects.take(5).forEachIndexed { i, p ->
                    if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(Modifier.fillMaxWidth().clickable { nav.push(Screen.ProjectDetail(p.uuid)) }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(p.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${p.expenseCount} expenses", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(pesos(p.projectTotal), style = MoneyStyle)
                    }
                }
            }
        }

        if (incomes.isNotEmpty()) {
            SectionTitle("Recent income")
            Panel {
                incomes.forEachIndexed { i, r ->
                    if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(r.i.payer ?: r.i.method ?: "Income", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(listOfNotNull(r.projectName, fmtDate(r.i.incomeDate)).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(pesos(r.i.amount), style = MoneyStyle, color = Palette.good)
                    }
                }
            }
        }

        if (expenses.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionTitle("Recent expenses")
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { nav.root(Screen.Expenses()) }) { Text("All expenses") }
            }
            Panel { expenses.forEachIndexed { i, r -> if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant); ExpenseLine(r) } }
        }

        if (projects.isEmpty() && totals.incomeTotal == 0L && totals.expenseTotal == 0L) {
            EmptyNote("No records on this phone yet. They download from the website as soon as there is internet.")
        }
    }
}

private fun monthShort(ym: String): String = runCatching {
    java.time.YearMonth.parse(ym).month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.US)
}.getOrDefault(ym)
