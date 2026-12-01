package com.fittrack.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.fittrack.ui.theme.LocalIsDark
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

val CardShape = RoundedCornerShape(22.dp)

@Composable
fun cardColor(): Color =
    if (LocalIsDark.current) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surfaceContainerLowest

/** A soft green-to-violet wash for hero cards (decoration only; never on data marks). */
@Composable
fun heroBrush(): Brush {
    val cs = MaterialTheme.colorScheme
    return Brush.linearGradient(
        listOf(cs.primary.copy(alpha = if (LocalIsDark.current) 0.22f else 0.16f), cardColor(), cs.secondary.copy(alpha = if (LocalIsDark.current) 0.16f else 0.10f)),
        start = Offset(0f, 0f), end = Offset(900f, 700f),
    )
}

@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    containerColor: Color = cardColor(),
    contentPadding: PaddingValues = PaddingValues(18.dp),
    brush: Brush? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = CardDefaults.cardColors(containerColor = if (brush != null) Color.Transparent else containerColor)
    val inner = Modifier.fillMaxWidth().let { if (brush != null) it.background(brush) else it }.padding(contentPadding)
    if (onClick != null) {
        Card(onClick = onClick, modifier = modifier.fillMaxWidth(), shape = CardShape, colors = colors) {
            Column(inner, content = content)
        }
    } else {
        Card(modifier = modifier.fillMaxWidth(), shape = CardShape, colors = colors) {
            Column(inner, content = content)
        }
    }
}

@Composable
fun AppScaffold(
    title: String,
    onBack: (() -> Unit)? = null,
    actions: @Composable () -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    titleContent: (@Composable () -> Unit)? = null,
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        snackbarHost = snackbarHost,
        topBar = {
            TopAppBar(
                title = { if (titleContent != null) titleContent() else Text(title, style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack, modifier = Modifier.padding(start = 6.dp).size(42.dp).clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                },
                actions = { actions() },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        floatingActionButton = floatingActionButton,
        bottomBar = bottomBar,
        containerColor = MaterialTheme.colorScheme.background,
        content = content,
    )
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(top = 10.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        if (action != null && onAction != null) TextButton(onClick = onAction) { Text(action) }
    }
}

@Composable
fun Tag(text: String, color: Color = MaterialTheme.colorScheme.secondaryContainer, textColor: Color = MaterialTheme.colorScheme.onSecondaryContainer) {
    Surface(color = color, shape = CircleShape) {
        Text(text, style = MaterialTheme.typography.labelSmall, color = textColor, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
    }
}

/** A status-style pill: "Adjusted", "Done", "Low confidence". */
@Composable
fun Pill(text: String, tone: Tone = Tone.INFO) {
    val cs = MaterialTheme.colorScheme
    val (bg, fg) = when (tone) {
        Tone.INFO -> cs.secondaryContainer to cs.onSecondaryContainer
        Tone.WARNING -> cs.tertiaryContainer to cs.onTertiaryContainer
        Tone.POSITIVE -> cs.primaryContainer to cs.onPrimaryContainer
    }
    Tag(text, bg, fg)
}

@Composable
fun Muted(text: String, modifier: Modifier = Modifier, style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.bodyMedium) {
    Text(text, modifier = modifier, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun LabeledValue(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(value, style = MaterialTheme.typography.headlineSmall)
        Muted(label, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
fun ProgressLine(label: String, progress: Float, valueText: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary) {
    Column(modifier.fillMaxWidth().semantics { contentDescription = "$label $valueText" }) {
        Row(Modifier.fillMaxWidth()) {
            Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            Text(valueText, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(8.dp))
        LinearProgressIndicator(
            progress = { progress.coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(10.dp),
            color = color,
            // Meter track: a lighter step of the same hue, so the state reads across the whole bar.
            trackColor = color.copy(alpha = 0.16f),
            strokeCap = StrokeCap.Round,
            gapSize = 0.dp,
            drawStopIndicator = {},
        )
    }
}

@Composable
fun <T> ChipSelector(
    options: List<T>,
    selected: Set<T>,
    label: (T) -> String,
    onToggle: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
        options.forEach { o ->
            FilterChip(
                selected = o in selected, onClick = { onToggle(o) }, label = { Text(label(o)) }, shape = CircleShape,
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                ),
            )
        }
    }
}

/** Pill-style segmented control: "Day | Week | Month". */
@Composable
fun SegmentedPills(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEachIndexed { i, o ->
            val on = i == selected
            Box(
                Modifier.weight(1f).clip(CircleShape)
                    .background(if (on) MaterialTheme.colorScheme.primary else Color.Transparent)
                    .clickable { onSelect(i) }.padding(vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(o, style = MaterialTheme.typography.labelLarge,
                    color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Horizontal day picker; the selected day is a wide pill ("Today, 15 Jan"). */
@Composable
fun DateStrip(days: List<LocalDate>, selected: LocalDate, onSelect: (LocalDate) -> Unit, modifier: Modifier = Modifier) {
    val today = LocalDate.now()
    val scroll = rememberScrollState(Int.MAX_VALUE)
    Row(modifier.fillMaxWidth().horizontalScroll(scroll), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        days.forEach { d ->
            val on = d == selected
            val label = if (on) {
                (if (d == today) "Today, " else d.format(DateTimeFormatter.ofPattern("EEE, ", Locale.getDefault()))) +
                    d.format(DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()))
            } else d.dayOfMonth.toString()
            Box(
                Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp).clip(CircleShape)
                    .background(if (on) MaterialTheme.colorScheme.primary else Color.Transparent)
                    .border(1.5.dp, if (on) Color.Transparent else MaterialTheme.colorScheme.outlineVariant, CircleShape)
                    .clickable(enabled = !d.isAfter(today)) { onSelect(d) }
                    .padding(horizontal = if (on) 18.dp else 0.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (on) {
                    Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimary)
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(label, style = MaterialTheme.typography.titleSmall,
                            color = if (d.isAfter(today)) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface)
                        Text(d.format(DateTimeFormatter.ofPattern("EEE", Locale.getDefault())).take(2),
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

/** 56 dp pill button for the main action on a screen. */
@Composable
fun BigButton(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true,
    secondary: Boolean = false,
) {
    val content: @Composable () -> Unit = {
        Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        if (icon != null) { Spacer(Modifier.width(8.dp)); Icon(icon, null, Modifier.size(20.dp)) }
    }
    if (secondary) {
        FilledTonalButton(onClick, modifier.fillMaxWidth().height(56.dp), enabled = enabled, shape = CircleShape,
            colors = ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) { content() }
    } else {
        Button(onClick, modifier.fillMaxWidth().height(56.dp), enabled = enabled, shape = CircleShape) { content() }
    }
}

/** An icon on a tinted rounded square, used as a list thumbnail. */
@Composable
fun IconBubble(icon: ImageVector, tint: Color = MaterialTheme.colorScheme.primary, size: Dp = 46.dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).clip(RoundedCornerShape(size * 0.3f)).background(tint.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(size * 0.5f))
    }
}

/** Small tile: tinted icon, bold value, muted label ("7.5 h · Sleep"). */
@Composable
fun StatTile(icon: ImageVector, value: String, label: String, tint: Color, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    AppCard(modifier, onClick = onClick, contentPadding = PaddingValues(14.dp)) {
        Box(Modifier.size(34.dp).clip(CircleShape).background(tint.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.height(10.dp))
        Text(value, style = MaterialTheme.typography.titleLarge, maxLines = 1)
        Muted(label, style = MaterialTheme.typography.labelMedium)
    }
}

/**
 * A meter ring: the arc fills toward a goal over a lighter track of the same hue. [content] sits in the middle.
 */
@Composable
fun ProgressRing(
    progress: Float,
    modifier: Modifier = Modifier,
    size: Dp = 160.dp,
    stroke: Dp = 14.dp,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = color.copy(alpha = 0.16f),
    content: @Composable BoxScope.() -> Unit = {},
) {
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val s = stroke.toPx()
            val d = this.size.minDimension - s
            val tl = Offset((this.size.width - d) / 2f, (this.size.height - d) / 2f)
            drawArc(trackColor, -90f, 360f, false, tl, Size(d, d), style = Stroke(s, cap = StrokeCap.Round))
            val sweep = 360f * progress.coerceIn(0f, 1f)
            if (sweep > 0.5f) drawArc(color, -90f, sweep, false, tl, Size(d, d), style = Stroke(s, cap = StrokeCap.Round))
        }
        content()
    }
}

/** Concentric meter rings, outermost first. Each ring is its own metric with its own colour and track. */
@Composable
fun MultiRing(rings: List<Pair<Float, Color>>, modifier: Modifier = Modifier, size: Dp = 180.dp, stroke: Dp = 12.dp, gap: Dp = 6.dp,
              content: @Composable BoxScope.() -> Unit = {}) {
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val s = stroke.toPx()
            rings.forEachIndexed { i, (p, c) ->
                val inset = s / 2f + i * (s + gap.toPx())
                val d = this.size.minDimension - inset * 2
                if (d <= 0) return@forEachIndexed
                val tl = Offset((this.size.width - d) / 2f, (this.size.height - d) / 2f)
                drawArc(c.copy(alpha = 0.16f), -90f, 360f, false, tl, Size(d, d), style = Stroke(s, cap = StrokeCap.Round))
                val sweep = 360f * p.coerceIn(0f, 1f)
                if (sweep > 0.5f) drawArc(c, -90f, sweep, false, tl, Size(d, d), style = Stroke(s, cap = StrokeCap.Round))
            }
        }
        content()
    }
}

/**
 * Part-to-whole donut (e.g. calories split by protein, carbs and fat). Parts are separated by a small gap in the
 * surface colour; always pair it with a legend ([LegendDot]).
 */
@Composable
fun DonutRing(parts: List<Pair<Float, Color>>, modifier: Modifier = Modifier, size: Dp = 160.dp, stroke: Dp = 14.dp,
              content: @Composable BoxScope.() -> Unit = {}) {
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val s = stroke.toPx()
            val d = this.size.minDimension - s
            val tl = Offset((this.size.width - d) / 2f, (this.size.height - d) / 2f)
            val total = parts.sumOf { it.first.toDouble() }.toFloat()
            if (total <= 0f) {
                drawArc(track, -90f, 360f, false, tl, Size(d, d), style = Stroke(s))
                return@Canvas
            }
            // Gap in degrees for about 3 dp of arc, plus the rounded caps' overhang.
            val gapDeg = ((3.dp.toPx() + s) / (Math.PI.toFloat() * d)) * 360f
            var start = -90f
            parts.filter { it.first > 0f }.let { shown ->
                shown.forEach { (v, c) ->
                    val sweep = 360f * v / total
                    val draw = if (shown.size > 1) (sweep - gapDeg).coerceAtLeast(0.5f) else 360f
                    drawArc(c, start + if (shown.size > 1) gapDeg / 2f else 0f, draw, false, tl, Size(d, d),
                        style = Stroke(s, cap = if (shown.size > 1) StrokeCap.Round else StrokeCap.Butt))
                    start += sweep
                }
            }
        }
        content()
    }
}

/** Legend row for rings and macros: a colour dot, then the text in text colours. */
@Composable
fun LegendDot(color: Color, label: String, value: String? = null, modifier: Modifier = Modifier) {
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(color))
            Spacer(Modifier.width(6.dp))
            Muted(label, style = MaterialTheme.typography.labelMedium)
        }
        if (value != null) Text(value, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 16.dp))
    }
}

/** 1–5 scale; tapping the selected value clears it (every check-in field is optional). */
@Composable
fun ScaleSelector(title: String, value: Int?, onChange: (Int?) -> Unit, low: String, high: String) {
    Column(Modifier.fillMaxWidth()) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (1..5).forEach { v ->
                FilterChip(
                    selected = value == v,
                    onClick = { onChange(if (value == v) null else v) },
                    label = { Text("$v", modifier = Modifier.widthIn(min = 20.dp), textAlign = TextAlign.Center) },
                    modifier = Modifier.weight(1f),
                    shape = CircleShape,
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                )
            }
        }
        Row(Modifier.fillMaxWidth()) {
            Muted(low, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
            Muted(high, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
fun Stepper(
    value: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (label != null) Text(label, modifier = Modifier.weight(1f))
        IconButton(onClick = onMinus, modifier = Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
            Icon(Icons.Filled.Remove, contentDescription = "Decrease")
        }
        Text(value, style = MaterialTheme.typography.titleMedium, modifier = Modifier.widthIn(min = 56.dp), textAlign = TextAlign.Center)
        IconButton(onClick = onPlus, modifier = Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
            Icon(Icons.Filled.Add, contentDescription = "Increase")
        }
    }
}

@Composable
fun NumberField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    decimal: Boolean = true,
    suffix: String? = null,
    supporting: String? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { v -> onValueChange(v.filter { it.isDigit() || (decimal && (it == '.' || it == ',')) }.replace(',', '.')) },
        label = { Text(label) },
        singleLine = true,
        suffix = suffix?.let { { Text(it) } },
        supportingText = supporting?.let { { Text(it) } },
        keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier,
    )
}

@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = false,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = { onConfirm(); onDismiss() }) {
                Text(confirmLabel, color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun TimePickerDialog(initial: LocalTime, onConfirm: (LocalTime) -> Unit, onDismiss: () -> Unit, title: String = "Pick a time") {
    val state = rememberTimePickerState(initialHour = initial.hour, initialMinute = initial.minute)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { TimePicker(state = state) } },
        confirmButton = { TextButton(onClick = { onConfirm(LocalTime.of(state.hour, state.minute)); onDismiss() }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun DatePickerDialogField(initial: LocalDate, onConfirm: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    val state = rememberDatePickerState(initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                state.selectedDateMillis?.let { onConfirm(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                onDismiss()
            }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    ) { DatePicker(state = state) }
}

@Composable
fun EmptyState(icon: ImageVector, title: String, text: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Column(modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        IconBubble(icon, size = 64.dp)
        Spacer(Modifier.height(12.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(4.dp))
        Muted(text, modifier = Modifier.padding(horizontal = 8.dp))
        if (action != null) { Spacer(Modifier.height(12.dp)); action() }
    }
}

enum class Tone { INFO, WARNING, POSITIVE }

@Composable
fun Banner(text: String, tone: Tone = Tone.INFO, icon: ImageVector? = null, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val (bg, fg) = when (tone) {
        Tone.INFO -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        Tone.WARNING -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        Tone.POSITIVE -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
    }
    Surface(
        color = bg, shape = RoundedCornerShape(18.dp),
        modifier = modifier.fillMaxWidth().let { if (onClick != null) it.clip(RoundedCornerShape(18.dp)).clickable(onClick = onClick) else it },
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) { Icon(icon, contentDescription = null, tint = fg); Spacer(Modifier.width(12.dp)) }
            Text(text, color = fg, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
fun StatRow(items: List<Pair<String, String>>, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        items.forEach { (label, value) ->
            Column(Modifier.weight(1f)) {
                Text(value, style = MaterialTheme.typography.titleLarge)
                Muted(label, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

/** Remembered text state for a numeric field bound to persisted data (avoids cursor jumps). */
@Composable
fun rememberFieldText(key: Any, initial: String): androidx.compose.runtime.MutableState<String> =
    remember(key) { mutableStateOf(initial) }

@Composable
fun rememberBoolean(initial: Boolean = false) = remember { mutableStateOf(initial) }
