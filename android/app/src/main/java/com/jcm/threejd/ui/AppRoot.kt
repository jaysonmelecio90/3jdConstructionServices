package com.jcm.threejd.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

sealed interface Screen {
    data object Dashboard : Screen
    data object Projects : Screen
    data class ProjectDetail(val uuid: String) : Screen
    data class Expenses(val projectUuid: String? = null) : Screen
    data object Income : Screen
    data object Settings : Screen
}

class Nav {
    val stack = mutableStateListOf<Screen>(Screen.Dashboard)
    val current: Screen get() = stack.last()
    fun push(s: Screen) { stack.add(s) }
    fun pop() { if (stack.size > 1) stack.removeAt(stack.lastIndex) }
    fun root(s: Screen) { stack.clear(); stack.add(s) }
}

private data class Tab(val label: String, val glyph: String, val screen: Screen)

private val TABS = listOf(
    Tab("Home", "⌂", Screen.Dashboard),
    Tab("Projects", "▤", Screen.Projects),
    Tab("Expenses", "₱", Screen.Expenses()),
    Tab("Income", "↓", Screen.Income),
    Tab("Settings", "⚙", Screen.Settings),
)

@Composable
fun AppRoot(onLockNow: () -> Unit, onSecureChanged: (Boolean) -> Unit, onSignedOut: () -> Unit) {
    val nav = remember { Nav() }
    BackHandler(enabled = nav.stack.size > 1) { nav.pop() }

    Scaffold(
        topBar = { SyncStatusBar(onTap = { nav.root(Screen.Settings) }) },
        bottomBar = {
            Column {
                UpdateBanner()
                NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest, tonalElevation = 0.dp) {
                    TABS.forEach { t ->
                        NavigationBarItem(
                            selected = nav.stack.first()::class == t.screen::class,
                            onClick = { nav.root(t.screen) },
                            icon = { Text(t.glyph, fontSize = 18.sp) },
                            label = { Text(t.label, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, maxLines = 1) },
                            colors = NavigationBarItemDefaults.colors(
                                indicatorColor = Palette.brand, selectedIconColor = Palette.brandInk,
                                selectedTextColor = MaterialTheme.colorScheme.onSurface,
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
                Screen.Income -> IncomeScreen()
                Screen.Settings -> SettingsScreen(onLockNow, onSecureChanged, onSignedOut)
            }
        }
    }
}

/**
 * Always-visible strip: "Syncing…", "Updated 3 min ago", "Offline — showing saved data",
 * or a sign-in warning when the 30-day website login has run out.
 */
@Composable
fun SyncStatusBar(onTap: () -> Unit) {
    val app = LocalApp.current
    val prefs = app.prefs
    val busy by app.sync.busy.collectAsState()
    val runs by app.sync.runs.collectAsState()
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); tick++ } }
    val (text, color) = remember(busy, runs, tick) {
        val last = prefs.lastSyncAt
        when {
            prefs.signInNeeded -> "Login expired — tap to sign in again" to Palette.bad
            prefs.updateRequired -> "Please update the app to keep syncing" to Palette.bad
            busy -> "Syncing with the website…" to Palette.muted
            prefs.lastSyncError.isNotBlank() && last == 0L -> "Offline — not downloaded yet" to Palette.bad
            prefs.lastSyncError.isNotBlank() -> "Offline — showing data from ${ago(last)}" to Palette.brandHover
            last > 0 -> "Up to date · ${ago(last)}" to Palette.good
            else -> "Downloading company records…" to Palette.muted
        }
    }
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLowest).statusBarsPadding()
            .clickable(onClick = onTap).padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).background(color, androidx.compose.foundation.shape.CircleShape))
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = if (color == Palette.bad) color else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f), maxLines = 1)
        if (busy) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = Palette.brand)
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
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
