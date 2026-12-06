package com.jcm.threejd.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jcm.threejd.data.MonthCategoryTotal
import com.jcm.threejd.data.MonthTotal
import com.jcm.threejd.data.Totals
import com.jcm.threejd.domain.Money
import com.jcm.threejd.domain.MonthAxis
import java.time.LocalTime
import java.time.YearMonth

enum class Period(val label: String, val months: Int?) { M6("6M", 6), M12("12M", 12), ALL("All", null) }

val CATEGORY_ORDER = listOf("material", "labor", "other", "family", "health")

/** Monthly chart data shared by the dashboard and the project page. */
class MonthlyData(byCat: List<MonthCategoryTotal>, income: List<MonthTotal>, period: Period) {
    val months: List<YearMonth> = MonthAxis.months(byCat.map { it.month } + income.map { it.month }, period.months)
    val labels = months.map(MonthAxis::short)
    private val idx = months.withIndex().associate { (i, m) -> m.toString() to i }
    val categories = CATEGORY_ORDER.filter { c -> byCat.any { it.category == c } } +
        byCat.map { it.category }.distinct().filter { it !in CATEGORY_ORDER }
    val spendSeries = categories.map { c ->
        val v = LongArray(months.size)
        byCat.filter { it.category == c }.forEach { r -> idx[r.month]?.let { v[it] += r.total } }
        Series(categoryLabel(c), Palette.category(c), v.toList())
    }
    val spend: List<Long> = months.indices.map { i -> spendSeries.sumOf { it.values[i] } }
    val income: List<Long> = LongArray(months.size).also { v -> income.forEach { r -> idx[r.month]?.let { v[it] += r.total } } }.toList()
}

@Composable
fun DashboardScreen(nav: Nav) {
    val app = LocalApp.current
    val q = app.db.query()
    val totals by remember { q.totals() }.collectAsState(initial = Totals(0, 0, 0, 0, 0))
    val cats by remember { q.categoryTotals() }.collectAsState(initial = emptyList())
    val byMonthCat by remember { q.monthlyByCategory(null) }.collectAsState(initial = emptyList())
    val incomeMonths by remember { q.monthlyIncome(null) }.collectAsState(initial = emptyList())
    val undated by remember { q.undatedExpenses(null) }.collectAsState(initial = 0)
    val projects by remember { q.projectSummaries() }.collectAsState(initial = emptyList())
    val incomes by remember { q.incomes(null, 5) }.collectAsState(initial = emptyList())
    val expenses by remember { q.expenses(null, null, "", 6) }.collectAsState(initial = emptyList())
    val company by remember { q.company() }.collectAsState(initial = null)

    var period by rememberSaveable { mutableStateOf(Period.M12) }
    val data = remember(byMonthCat, incomeMonths, period) { MonthlyData(byMonthCat, incomeMonths, period) }

    val moneyOut = totals.expenseTotal + totals.payrollTotal + totals.loansNet + totals.advancesTotal
    val bank = totals.incomeTotal - moneyOut

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Greeting(app.prefs.accountName.ifBlank { "there" }, company?.companyName ?: "3J & D Construction")

        BalanceHero(bank, totals.incomeTotal, moneyOut, data.income, data.spend)

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MiniStat("Expenses", totals.expenseTotal, AppIcons.Expenses, Palette.material, Modifier.weight(1f))
            MiniStat("Payroll", totals.payrollTotal, AppIcons.Person, Palette.labor, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MiniStat("Loans (net)", totals.loansNet, AppIcons.Wallet, Palette.other, Modifier.weight(1f))
            MiniStat("Cash advances", totals.advancesTotal, AppIcons.ArrowUp, Palette.family, Modifier.weight(1f))
        }

        // Cash flow.
        var flowSel by remember(period) { mutableStateOf<Int?>(null) }
        ChartCard("Cash flow", "Income vs expenses per month", trailing = { PeriodChips(period) { period = it } }) {
            if (data.income.all { it == 0L } && data.spend.all { it == 0L }) {
                EmptyNote("No dated income or expenses yet.")
            } else {
                AreaLineChart(data.labels, Series("Income", Palette.good, data.income), Series("Expenses", Palette.brand, data.spend),
                    flowSel, { flowSel = it })
                val i = flowSel
                if (i != null) {
                    SelectedMonth(MonthAxis.long(data.months[i]), listOf(
                        "Income" to (data.income[i] to Palette.good), "Expenses" to (data.spend[i] to Palette.brand)))
                } else {
                    LegendLine(listOf("Income" to Palette.good, "Expenses" to Palette.brand), "Tap a month for figures")
                }
            }
        }

        // Spending mix.
        if (cats.isNotEmpty()) {
            val slices = cats.map { Slice(categoryLabel(it.category), it.total, Palette.category(it.category)) }
            val total = slices.sumOf { it.value }
            ChartCard("Spending mix", "All expenses by category") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DonutChart(slices, Modifier.size(150.dp), thickness = 22f) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("TOTAL", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(Money.compact(total), style = MoneyStyle.copy(fontSize = 18.sp))
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) { slices.forEach { LegendRow(it, total) } }
                }
            }
        }

        // Monthly spend by category.
        if (data.spend.any { it > 0 }) {
            var barSel by remember(period) { mutableStateOf<Int?>(null) }
            ChartCard("Monthly spend", "Stacked by category · ${period.label}") {
                StackedBarChart(data.labels, data.spendSeries, barSel, { barSel = it })
                val i = barSel
                if (i != null) {
                    SelectedMonth(MonthAxis.long(data.months[i]),
                        data.spendSeries.filter { it.values[i] > 0 }.map { it.label to (it.values[i] to it.color) } +
                            listOf("Total" to (data.spend[i] to MaterialTheme.colorScheme.onSurface)))
                } else {
                    LegendLine(data.spendSeries.map { it.label to it.color }, "Tap a bar")
                }
                if (undated > 0) Text(if (undated == 1) "1 expense has no date: it is in the totals but not in the months." else "$undated expenses have no date: they are in the totals but not in the months.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
            }
        }

        // Projects vs contract.
        if (projects.isNotEmpty()) {
            ChartCard("Projects", "Spent vs contract", trailing = {
                TextButton(onClick = { nav.root(Screen.Projects) }) { Text("See all") }
            }) {
                projects.take(5).forEach { p ->
                    val c = p.contractPrice
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { nav.push(Screen.ProjectDetail(p.uuid)) }
                        .padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        RingProgress(if (c != null && c > 0) p.projectTotal.toFloat() / c else 0f, Modifier.size(44.dp), thickness = 5f,
                            label = if (c != null && c > 0) "${p.projectTotal * 100 / c}%" else "–")
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(if (c != null) "${Money.compact(p.projectTotal)} of ${Money.compact(c)}" else "${Money.compact(p.projectTotal)} spent · no contract",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(AppIcons.Chevron, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        // Recent activity (income and expenses together, newest first).
        val activity = remember(incomes, expenses) {
            (incomes.map { Activity(it.i.payer ?: "Income", listOfNotNull(it.projectName, fmtDate(it.i.incomeDate)).joinToString(" · "), it.i.amount, true, it.i.incomeDate ?: "") } +
                expenses.map { Activity(it.e.itemName ?: it.e.payee ?: "Expense", listOfNotNull(it.projectName, fmtDate(it.e.entryDate, it.e.entryDateRaw)).joinToString(" · "), it.e.amount, false, it.e.entryDate ?: "", it.e.category) })
                .sortedByDescending { it.sortKey }.take(8)
        }
        if (activity.isNotEmpty()) {
            ChartCard("Recent activity", null, trailing = { TextButton(onClick = { nav.root(Screen.Expenses()) }) { Text("Expenses") } }) {
                activity.forEach { ActivityRow(it) }
            }
        }

        if (projects.isEmpty() && totals.incomeTotal == 0L && totals.expenseTotal == 0L) {
            EmptyNote("No records on this phone yet. They download from the website as soon as there is internet.")
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun Greeting(name: String, company: String) {
    val hour = remember { LocalTime.now().hour }
    val hello = when (hour) { in 5..11 -> "Good morning"; in 12..17 -> "Good afternoon"; else -> "Good evening" }
    Column {
        Text("$hello, ${name.substringBefore(' ')}", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(company, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Dark gradient card: bank balance, money in / out, and how much of the income has gone out. */
@Composable
private fun BalanceHero(bank: Long, moneyIn: Long, moneyOut: Long, incomeTrend: List<Long>, spendTrend: List<Long>) {
    val shape = RoundedCornerShape(24.dp)
    Box(
        Modifier.fillMaxWidth().clip(shape)
            .background(Brush.linearGradient(listOf(Color(0xFF0F172A), Color(0xFF1E293B), Color(0xFF334155))))
            .padding(20.dp),
    ) {
        // Decorative amber glow.
        Box(Modifier.align(Alignment.TopEnd).offset(x = 50.dp, y = (-60).dp).size(170.dp)
            .background(Brush.radialGradient(listOf(Palette.brand.copy(alpha = 0.35f), Color.Transparent)), CircleShape))
        Column {
            Text("BANK BALANCE", color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.labelMedium, letterSpacing = 1.5.sp)
            Text(Money.format(bank), color = if (bank < 0) Color(0xFFFCA5A5) else Color.White,
                style = MoneyStyle.copy(fontSize = 30.sp), modifier = Modifier.padding(top = 4.dp))
            Text(if (bank < 0) "Cash deficit — more went out than came in" else "Money in minus money out",
                color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                HeroFigure("Money in", moneyIn, AppIcons.ArrowDown, Color(0xFF34D399), incomeTrend, Modifier.weight(1f))
                HeroFigure("Money out", moneyOut, AppIcons.ArrowUp, Palette.brand, spendTrend, Modifier.weight(1f))
            }
            if (moneyIn > 0 || moneyOut > 0) {
                Spacer(Modifier.height(14.dp))
                val share = if (moneyIn > 0) moneyOut.toFloat() / moneyIn else 1f
                val grow = rememberGrow(share)
                Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(Color.White.copy(alpha = 0.12f))) {
                    Box(Modifier.fillMaxWidth((share.coerceAtMost(1f) * grow).coerceAtLeast(0.01f)).fillMaxHeight()
                        .background(if (share > 1f) Color(0xFFF87171) else Palette.brand, RoundedCornerShape(4.dp)))
                }
                Text(
                    if (moneyIn > 0) "Spent ${(moneyOut * 100 / moneyIn)}% of money received" else "No money received yet",
                    color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun HeroFigure(label: String, value: Long, icon: ImageVector, color: Color, trend: List<Long>, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.08f)).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(22.dp).background(color.copy(alpha = 0.2f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(14.dp), tint = color)
            }
            Spacer(Modifier.width(6.dp))
            Text(label, color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.labelMedium)
        }
        Text(Money.compact(value), color = Color.White, style = MoneyStyle.copy(fontSize = 18.sp), modifier = Modifier.padding(top = 6.dp))
        Sparkline(trend, color, Modifier.fillMaxWidth().height(26.dp).padding(top = 4.dp))
    }
}

@Composable
private fun MiniStat(label: String, value: Long, icon: ImageVector, color: Color, modifier: Modifier) {
    Card(modifier, shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp).background(color.copy(alpha = 0.14f), RoundedCornerShape(11.dp)), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(19.dp), tint = color)
            }
            Spacer(Modifier.width(10.dp))
            Column {
                Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                Text(Money.compact(value), style = MoneyStyle.copy(fontSize = 16.sp), maxLines = 1)
            }
        }
    }
}

/** Rounded white card with a title row, used for every chart. */
@Composable
fun ChartCard(title: String, sub: String?, trailing: @Composable () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                trailing()
            }
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
fun PeriodChips(selected: Period, onSelect: (Period) -> Unit) {
    Row(Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surfaceVariant).padding(3.dp)) {
        Period.entries.forEach { p ->
            val on = p == selected
            Text(p.label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                color = if (on) Palette.brandInk else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) Palette.brand else Color.Transparent)
                    .clickable { onSelect(p) }.padding(horizontal = 10.dp, vertical = 5.dp))
        }
    }
}

@Composable
fun LegendLine(items: List<Pair<String, Color>>, hint: String) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        items.forEach { (l, c) ->
            Box(Modifier.size(8.dp).background(c, CircleShape)); Spacer(Modifier.width(4.dp))
            Text(l, style = MaterialTheme.typography.labelSmall); Spacer(Modifier.width(10.dp))
        }
        Spacer(Modifier.weight(1f))
        Text(hint, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun SelectedMonth(title: String, rows: List<Pair<String, Pair<Long, Color>>>) {
    Column(Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(14.dp))
        .background(MaterialTheme.colorScheme.surfaceContainer).padding(12.dp)) {
        Text(title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
        rows.forEach { (label, v) ->
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).background(v.second, CircleShape)); Spacer(Modifier.width(8.dp))
                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                Text(Money.format(v.first), style = MoneyStyle.copy(fontSize = 13.sp))
            }
        }
    }
}

private data class Activity(val title: String, val sub: String, val amount: Long, val isIncome: Boolean, val sortKey: String, val category: String = "")

@Composable
private fun ActivityRow(a: Activity) {
    val color = if (a.isIncome) Palette.good else Palette.category(a.category)
    Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(38.dp).background(color.copy(alpha = 0.13f), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
            Icon(if (a.isIncome) AppIcons.ArrowDown else AppIcons.Expenses, null, Modifier.size(18.dp), tint = color)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(a.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(a.sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text((if (a.isIncome) "+" else "−") + Money.format(a.amount).removePrefix("−"), style = MoneyStyle.copy(fontSize = 14.sp),
            color = if (a.isIncome) Palette.good else MaterialTheme.colorScheme.onSurface)
    }
}
