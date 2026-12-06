@file:OptIn(ExperimentalMaterial3Api::class)

package com.jcm.threejd.ui

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jcm.threejd.ThreeJdApp
import com.jcm.threejd.domain.Money
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

val LocalApp = staticCompositionLocalOf<ThreeJdApp> { error("ThreeJdApp not provided") }

/** Same palette as the website (assets/css/app.css): amber brand, slate ink, category colors. */
object Palette {
    val brand = Color(0xFFF59E0B); val brandHover = Color(0xFFD97706); val brandInk = Color(0xFF1F1300)
    val ink = Color(0xFF0F172A); val ink2 = Color(0xFF1E293B)
    val muted = Color(0xFF64748B)
    val material = Color(0xFF2563EB); val labor = Color(0xFF10B981); val other = Color(0xFF8B5CF6)
    val family = Color(0xFFF97316); val health = Color(0xFFEC4899)
    val good = Color(0xFF059669); val bad = Color(0xFFDC2626)

    fun category(c: String): Color = when (c) {
        "material" -> material; "labor" -> labor; "family" -> family; "health" -> health; else -> other
    }
}

private val LightColors = lightColorScheme(
    primary = Palette.brand, onPrimary = Palette.brandInk, primaryContainer = Color(0xFFFEF3C7), onPrimaryContainer = Color(0xFF78350F),
    secondary = Palette.ink2, onSecondary = Color.White,
    error = Palette.bad,
    background = Color(0xFFF4F6FA), onBackground = Palette.ink, surface = Color(0xFFF4F6FA), onSurface = Palette.ink,
    surfaceVariant = Color(0xFFE6EAF0), onSurfaceVariant = Color(0xFF475569), outline = Color(0xFFCBD5E1), outlineVariant = Color(0xFFE6EAF0),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFFAFBFD), surfaceContainer = Color(0xFFF1F4F9),
    surfaceContainerHigh = Color(0xFFEDF1F6), surfaceContainerHighest = Color(0xFFE6EAF0),
)

private val DarkColors = darkColorScheme(
    primary = Palette.brand, onPrimary = Palette.brandInk, primaryContainer = Color(0xFF78350F), onPrimaryContainer = Color(0xFFFEF3C7),
    secondary = Color(0xFF94A3B8), onSecondary = Color(0xFF0B0F1A),
    error = Color(0xFFF87171),
    background = Color(0xFF0B0F1A), onBackground = Color(0xFFF1F5F9), surface = Color(0xFF0B0F1A), onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF1F2937), onSurfaceVariant = Color(0xFF94A3B8), outline = Color(0xFF334155), outlineVariant = Color(0xFF1F2937),
    surfaceContainerLowest = Color(0xFF111827), surfaceContainerLow = Color(0xFF131B2B), surfaceContainer = Color(0xFF162033),
    surfaceContainerHigh = Color(0xFF1B263A), surfaceContainerHighest = Color(0xFF1F2937),
)

/** Big money figures: tabular so columns of pesos line up. */
val MoneyStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(10.dp), medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp), extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun ThreeJdTheme(dark: Boolean = androidx.compose.foundation.isSystemInDarkTheme(), content: @Composable () -> Unit) =
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        shapes = AppShapes, content = content,
    )

fun pesos(c: Long) = Money.format(c)

private val DATE_SHORT: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)

/** "2026-06-14" -> "Jun 14, 2026"; falls back to the raw text. */
fun fmtDate(iso: String?, raw: String? = null): String {
    if (iso.isNullOrBlank()) return raw?.takeIf { it.isNotBlank() } ?: "—"
    return runCatching { LocalDate.parse(iso.take(10)).format(DATE_SHORT) }.getOrDefault(iso)
}

fun categoryLabel(c: String) = c.replaceFirstChar { it.uppercase() }

fun Context.toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()

@Composable
fun ScreenTitle(text: String, sub: String? = null) {
    Column(Modifier.padding(bottom = 8.dp)) {
        Text(text, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        if (sub != null) Text(sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun SectionTitle(text: String) =
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 16.dp, bottom = 6.dp))

/** KPI tile like the website's stat cards: label, big figure, small line, colored left accent. */
@Composable
fun StatCard(title: String, value: String, modifier: Modifier = Modifier, accent: Color = Palette.brand, valueColor: Color = Color.Unspecified, sub: String? = null) {
    Card(
        modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            Box(Modifier.width(4.dp).fillMaxHeight().background(accent))
            Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                Text(title.uppercase(), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(value, style = MoneyStyle.copy(fontSize = 17.sp), color = if (valueColor == Color.Unspecified) MaterialTheme.colorScheme.onSurface else valueColor,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
            }
        }
    }
}

@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) { Column(Modifier.padding(14.dp), content = content) }
}

@Composable
fun Pill(text: String, color: Color) {
    Text(
        text, color = color, fontSize = 11.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.background(color.copy(alpha = 0.14f), RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

@Composable
fun KeyValue(k: String, v: String, bold: Boolean = false, color: Color = Color.Unspecified) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(k, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(v, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, color = color)
    }
}

@Composable
fun Field(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth(),
    keyboard: KeyboardType = KeyboardType.Text,
    enabled: Boolean = true,
    supporting: String? = null,
    password: Boolean = false,
    singleLine: Boolean = true,
) {
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) }, modifier = modifier,
        enabled = enabled, singleLine = singleLine,
        keyboardOptions = KeyboardOptions(keyboardType = if (password) KeyboardType.Password else keyboard),
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        supportingText = supporting?.let { { Text(it) } },
    )
}

@Composable
fun ErrorText(msg: String?) {
    if (msg != null) Text(msg, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 4.dp))
}

@Composable
fun EmptyNote(text: String) {
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
}

/** Dropdown picker used for filters (project, category). */
@Composable
fun <T> Picker(label: String, options: List<T>, selected: T, text: (T) -> String, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = open, onExpandedChange = { open = it }, modifier = modifier) {
        OutlinedTextField(
            value = text(selected), onValueChange = {}, readOnly = true, singleLine = true, label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = open) },
            modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
        )
        ExposedDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { o ->
                DropdownMenuItem(text = { Text(text(o)) }, onClick = { onSelect(o); open = false })
            }
        }
    }
}

/** Header row for sub-screens. */
@Composable
fun BackRow(onBack: () -> Unit, title: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = onBack) { Text("← Back") }
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Rounded search box with a magnifier icon. */
@Composable
fun SearchField(value: String, onChange: (String) -> Unit, placeholder: String) {
    OutlinedTextField(
        value = value, onValueChange = onChange, singleLine = true, modifier = Modifier.fillMaxWidth(),
        placeholder = { Text(placeholder) },
        leadingIcon = { Icon(AppIcons.Search, null, Modifier.size(20.dp)) },
        trailingIcon = if (value.isNotEmpty()) ({ TextButton(onClick = { onChange("") }) { Text("Clear") } }) else null,
        shape = RoundedCornerShape(16.dp),
        colors = OutlinedTextFieldDefaults.colors(
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
        ),
    )
}
