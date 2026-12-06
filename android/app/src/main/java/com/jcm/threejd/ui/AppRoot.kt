package com.jcm.threejd.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

sealed interface Screen {
    data object Dashboard : Screen
    data object Projects : Screen
    data class ProjectDetail(val uuid: String) : Screen
    data class Expenses(val projectUuid: String? = null) : Screen
    /** uuid null = new expense. */
    data class ExpenseForm(val uuid: String? = null, val projectUuid: String? = null) : Screen
    data object Income : Screen
    /** uuid null = new income. */
    data class IncomeForm(val uuid: String? = null, val projectUuid: String? = null) : Screen
    data object Settings : Screen
}

class Nav {
    val stack = mutableStateListOf<Screen>(Screen.Dashboard)
    val current: Screen get() = stack.last()
    fun push(s: Screen) { stack.add(s) }
    fun pop() { if (stack.size > 1) stack.removeAt(stack.lastIndex) }
    fun root(s: Screen) { stack.clear(); stack.add(s) }
}

private data class Tab(val label: String, val icon: ImageVector, val screen: Screen)

private val TABS = listOf(
    Tab("Home", AppIcons.Home, Screen.Dashboard),
    Tab("Projects", AppIcons.Projects, Screen.Projects),
    Tab("Expenses", AppIcons.Expenses, Screen.Expenses()),
    Tab("Income", AppIcons.Income, Screen.Income),
    Tab("Settings", AppIcons.Settings, Screen.Settings),
)

@Composable
fun AppRoot(onLockNow: () -> Unit, onSecureChanged: (Boolean) -> Unit, onSignedOut: () -> Unit) {
    val nav = remember { Nav() }
    BackHandler(enabled = nav.stack.size > 1) { nav.pop() }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { TopBar(onSyncTap = { nav.root(Screen.Settings) }) },
        bottomBar = {
            Column {
                UpdateBanner()
                NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest, tonalElevation = 0.dp) {
                    TABS.forEach { t ->
                        NavigationBarItem(
                            selected = nav.stack.first()::class == t.screen::class,
                            onClick = { nav.root(t.screen) },
                            icon = { Icon(t.icon, contentDescription = t.label, Modifier.size(22.dp)) },
                            label = { Text(t.label, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, maxLines = 1) },
                            colors = NavigationBarItemDefaults.colors(
                                indicatorColor = Palette.brand.copy(alpha = 0.22f), selectedIconColor = Palette.brandHover,
                                selectedTextColor = MaterialTheme.colorScheme.onSurface,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        )
                    }
                }
            }
        },
    ) { pad ->
        UpdatePrompt()
        Box(Modifier.padding(pad).consumeWindowInsets(pad).imePadding().fillMaxSize()) {
            when (val s = nav.current) {
                Screen.Dashboard -> DashboardScreen(nav)
                Screen.Projects -> ProjectsScreen(nav)
                is Screen.ProjectDetail -> key(s.uuid) { ProjectDetailScreen(nav, s.uuid) }
                is Screen.Expenses -> key(s.projectUuid) { ExpensesScreen(nav, s.projectUuid) }
                is Screen.ExpenseForm -> key(s) { ExpenseFormScreen(nav, s.uuid, s.projectUuid) }
                Screen.Income -> IncomeScreen(nav)
                is Screen.IncomeForm -> key(s) { IncomeFormScreen(nav, s.uuid, s.projectUuid) }
                Screen.Settings -> SettingsScreen(onLockNow, onSecureChanged, onSignedOut)
            }
        }
    }
}

/** Logo + name on the left, sync status chip on the right. */
@Composable
private fun TopBar(onSyncTap: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).statusBarsPadding()
            .padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(34.dp).background(Palette.brand, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
            Icon(LogoIcon, null, Modifier.size(22.dp), tint = Color.White)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text("3J & D", fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, lineHeight = 17.sp)
            Text("CONSTRUCTION", fontSize = 9.sp, letterSpacing = 1.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 10.sp)
        }
        SyncChip(onSyncTap)
    }
}

val LogoIcon = androidx.compose.ui.graphics.vector.ImageVector.Builder("logo", 24.dp, 24.dp, 24f, 24f).apply {
    addPath(
        pathData = androidx.compose.ui.graphics.vector.PathParser().parsePathString("M5 18h14M7 18V8l5-3v13M17 18v-7l-5-3").toNodes(),
        stroke = androidx.compose.ui.graphics.SolidColor(Color.White), strokeLineWidth = 1.8f,
        strokeLineCap = androidx.compose.ui.graphics.StrokeCap.Round, strokeLineJoin = androidx.compose.ui.graphics.StrokeJoin.Round,
    )
}.build()

/** "Synced 3 min ago" / "Syncing…" / "Offline" / "Sign in again" as a small pill. */
@Composable
private fun SyncChip(onTap: () -> Unit) {
    val app = LocalApp.current
    val prefs = app.prefs
    val busy by app.sync.busy.collectAsState()
    val runs by app.sync.runs.collectAsState()
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); tick++ } }
    val (text, color) = remember(busy, runs, tick) {
        val last = prefs.lastSyncAt
        when {
            prefs.signInNeeded -> "Sign in again" to Palette.bad
            prefs.updateRequired -> "Update the app" to Palette.bad
            busy -> "Syncing…" to Palette.brandHover
            prefs.lastSyncError.isNotBlank() && last == 0L -> "Offline" to Palette.bad
            prefs.lastSyncError.isNotBlank() -> "Offline · ${ago(last)}" to Palette.brandHover
            last > 0 -> "Synced ${ago(last)}" to Palette.good
            else -> "Downloading…" to Palette.muted
        }
    }
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.12f)).clickable(onClick = onTap)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (busy) CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 1.5.dp, color = color)
        else Box(Modifier.size(7.dp).background(color, CircleShape))
        Spacer(Modifier.width(6.dp))
        Text(text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = color, maxLines = 1)
    }
}

fun ago(epochMs: Long): String {
    if (epochMs <= 0) return "never"
    val mins = (System.currentTimeMillis() - epochMs) / 60_000
    return when {
        mins < 1 -> "just now"
        mins < 60 -> "$mins min ago"
        mins < 24 * 60 -> "${mins / 60} h ago"
        else -> "${mins / (24 * 60)} d ago"
    }
}
