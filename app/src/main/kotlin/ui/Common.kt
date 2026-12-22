package app.stepduel.ui

import android.text.format.DateFormat
import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.stepduel.R
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle
import java.util.Locale

// ---- Text and numbers in the reader's language

@Composable
fun currentLocale(): Locale = LocalConfiguration.current.locales[0]

@Composable
fun number(value: Int): String = NumberFormat.getIntegerInstance(currentLocale()).format(value)

@Composable
fun decimal(value: Double, digits: Int): String = NumberFormat.getNumberInstance(currentLocale())
    .apply { minimumFractionDigits = digits; maximumFractionDigits = digits }.format(value)

@Composable
fun kilometers(meters: Double): String = stringResource(R.string.km, decimal(meters / 1000, 2))

/** 7:05, or 1:02:30 from an hour up. */
@Composable
fun clock(totalSeconds: Long): String {
    val two = NumberFormat.getIntegerInstance(currentLocale()).apply { minimumIntegerDigits = 2 }
    val one = NumberFormat.getIntegerInstance(currentLocale())
    val h = totalSeconds / 3600; val m = totalSeconds / 60 % 60; val s = totalSeconds % 60
    return if (h > 0) "${one.format(h)}:${two.format(m)}:${two.format(s)}" else "${one.format(m)}:${two.format(s)}"
}

@Composable
fun datePattern(pattern: String): DateTimeFormatter =
    DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(currentLocale(), pattern), currentLocale())
        .withDecimalStyle(DecimalStyle.of(currentLocale()))

@Composable
fun dateTime(ms: Long): String {
    val time = if (DateFormat.is24HourFormat(LocalContext.current)) "Hm" else "hma"
    return Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(datePattern("EEEdMMM$time"))
}

@Composable
fun timeRange(fromMs: Long, toMs: Long): String {
    val pattern = datePattern(if (DateFormat.is24HourFormat(LocalContext.current)) "Hm" else "hma")
    val zone = ZoneId.systemDefault()
    return Instant.ofEpochMilli(fromMs).atZone(zone).format(pattern) + " – " + Instant.ofEpochMilli(toMs).atZone(zone).format(pattern)
}

@Composable
fun speedText(mps: Double?): String = stringResource(R.string.kmh, mps?.let { decimal(it * 3.6, 1) } ?: "–")

@Composable
fun hourLabel(hour: Int): String =
    LocalTime.of(hour, 0).format(datePattern(if (DateFormat.is24HourFormat(LocalContext.current)) "H" else "ha"))

@Composable
fun duration(ms: Long): String {
    val minutes = (ms.coerceAtLeast(0) + 59_999) / 60_000
    val d = (minutes / 1440).toInt(); val h = (minutes / 60 % 24).toInt(); val m = (minutes % 60).toInt()
    return when {
        d > 0 && h > 0 -> stringResource(R.string.days_hours, pluralStringResource(R.plurals.days, d, number(d)), number(h))
        d > 0 -> pluralStringResource(R.plurals.days, d, number(d))
        h > 0 && m > 0 -> stringResource(R.string.hours_minutes, number(h), number(m))
        h > 0 -> stringResource(R.string.hours, number(h))
        else -> stringResource(R.string.minutes_short, number(m))
    }
}

/** Digits of equal width, so changing numbers don't shake. */
val Figures = TextStyle(fontFeatureSettings = "tnum", fontWeight = FontWeight.Bold)

@Composable
fun RollingNumber(value: Int, style: TextStyle, modifier: Modifier = Modifier) {
    val shown by animateIntAsState(value, tween(700), label = "number")
    val exact = number(value)
    Text(number(shown), modifier.clearAndSetSemantics { contentDescription = exact }, style = style.merge(Figures), maxLines = 1)
}

// ---- Screen frame

/** Large title that collapses while scrolling. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Screen(
    title: String, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {},
    bottom: @Composable () -> Unit = {}, content: @Composable ColumnScope.() -> Unit,
) {
    val behavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        Modifier.nestedScroll(behavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text(title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    if (onBack != null) IconButton(onBack) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back)) }
                },
                actions = actions, scrollBehavior = behavior, expandedHeight = if (onBack != null) 136.dp else 104.dp,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
            )
        },
        bottomBar = bottom, contentWindowInsets = WindowInsets(0),
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()), Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 640.dp).padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
                Arrangement.spacedBy(14.dp), content = content,
            )
        }
    }
}

@Composable
fun Section(text: String, action: String? = null, onAction: () -> Unit = {}) = Row(
    Modifier.fillMaxWidth().padding(start = 4.dp, top = 10.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Text(text, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    if (action != null) androidx.compose.material3.TextButton(onAction) { Text(action) }
}

@Composable
fun Panel(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) = Surface(
    modifier.fillMaxWidth(), MaterialTheme.shapes.large, MaterialTheme.colorScheme.surfaceContainer,
) { Column((if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(20.dp), content = content) }

/** Rows in one rounded group with inset dividers. */
@Composable
fun Group(rows: List<@Composable () -> Unit>) = Surface(
    Modifier.fillMaxWidth(), MaterialTheme.shapes.large, MaterialTheme.colorScheme.surfaceContainer,
) {
    Column {
        rows.forEachIndexed { i, row ->
            if (i > 0) HorizontalDivider(Modifier.padding(start = 20.dp), color = MaterialTheme.colorScheme.outlineVariant)
            row()
        }
    }
}

@Composable
fun GroupRow(
    title: String, subtitle: String? = null, onClick: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null, trailing: (@Composable RowScope.() -> Unit)? = null,
) = Row(
    Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
        .heightIn(min = 60.dp).padding(horizontal = 20.dp, vertical = 10.dp),
    Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
) {
    leading?.invoke()
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
        if (subtitle != null) Muted(subtitle)
    }
    trailing?.invoke(this)
}

@Composable
fun Chevron() = Icon(painterResource(R.drawable.ic_forward), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
fun Muted(text: String, modifier: Modifier = Modifier, align: TextAlign? = null) = Text(
    text, modifier, MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, textAlign = align,
)

@Composable
fun Stat(label: String, value: String, modifier: Modifier = Modifier) = Column(modifier.semantics(mergeDescendants = true) {}) {
    Text(value, style = MaterialTheme.typography.titleLarge.merge(Figures))
    Muted(label)
}

// ---- Controls

@Composable
fun BigButton(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier, @DrawableRes icon: Int? = null, enabled: Boolean = true,
) = Button(onClick, modifier.fillMaxWidth().heightIn(min = 56.dp), enabled, MaterialTheme.shapes.medium) {
    if (icon != null) { Icon(painterResource(icon), null); Spacer(Modifier.width(10.dp)) }
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
}

/** Segmented control with a sliding thumb. */
@Composable
fun <T> Segments(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    val haptics = LocalHapticFeedback.current
    BoxWithConstraints(
        modifier.fillMaxWidth().height(48.dp).clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceVariant).padding(4.dp),
    ) {
        val width: Dp = maxWidth / options.size
        val x by animateDpAsState(
            width * options.indexOfFirst { it.first == selected }.coerceAtLeast(0),
            spring(0.8f, Spring.StiffnessMediumLow), label = "thumb",
        )
        Box(
            Modifier.offset(x = x).width(width).fillMaxHeight().shadow(2.dp, MaterialTheme.shapes.small)
                .background(MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.shapes.small),
        )
        Row(Modifier.selectableGroup()) {
            for ((value, label) in options) Box(
                Modifier.width(width).fillMaxHeight().clip(MaterialTheme.shapes.small)
                    .selectable(value == selected, role = Role.RadioButton) {
                        if (value != selected) { haptics.performHapticFeedback(HapticFeedbackType.SegmentTick); onSelect(value) }
                    },
                Alignment.Center,
            ) {
                val color by animateColorAsState(
                    if (value == selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant, label = "label",
                )
                Text(label, color = color, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
fun Avatar(name: String, color: Color, size: Dp = 44.dp, @DrawableRes icon: Int? = null) = Box(
    Modifier.size(size).background(color.copy(alpha = 0.16f), CircleShape).clearAndSetSemantics {}, Alignment.Center,
) {
    if (icon != null) Icon(painterResource(icon), null, tint = color)
    else Text(name.trim().take(1).uppercase(), color = color, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
}

@Composable
fun Badge(text: String, color: Color) = Text(
    text, Modifier.background(color.copy(alpha = 0.14f), CircleShape).padding(horizontal = 12.dp, vertical = 5.dp),
    color, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1,
)

@Composable
fun EmptyState(@DrawableRes icon: Int, title: String, body: String, action: (@Composable () -> Unit)? = null) = Panel {
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
        Box(Modifier.size(68.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape), Alignment.Center) {
            Icon(painterResource(icon), null, Modifier.size(32.dp), MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Muted(body, align = TextAlign.Center)
        if (action != null) Box(Modifier.padding(top = 6.dp)) { action() }
    }
}

// ---- Data display

/** The one card on a screen that should be seen first. Dark in both themes. */
@Composable
fun Hero(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = StepDuelTheme(dark = true) {
    Surface(modifier.fillMaxWidth(), MaterialTheme.shapes.extraLarge, Color.Transparent, Color.White) {
        Column(
            Modifier.background(Brush.linearGradient(listOf(Color(0xFF2C56D6), Color(0xFF102678)))).padding(24.dp), content = content,
        )
    }
}

@Composable
fun StatTile(@DrawableRes icon: Int, tint: Color, label: String, value: String, modifier: Modifier = Modifier) = Surface(
    modifier.semantics(mergeDescendants = true) {}, MaterialTheme.shapes.large, MaterialTheme.colorScheme.surfaceContainer,
) {
    Column(Modifier.padding(18.dp)) {
        Box(Modifier.size(38.dp).background(tint.copy(alpha = 0.15f), CircleShape), Alignment.Center) {
            Icon(painterResource(icon), null, Modifier.size(20.dp), tint)
        }
        Text(value, Modifier.padding(top = 14.dp), style = MaterialTheme.typography.titleLarge.merge(Figures), maxLines = 1)
        Muted(label)
    }
}

/** Scoreboard for two. The bar is one rope: the more of it is yours, the further you lead. */
@Composable
fun Scoreboard(me: String, rival: String, mine: Int, theirs: Int, format: @Composable (Int) -> String) {
    val share by animateFloatAsState(
        if (mine + theirs == 0) 0.5f else (mine.toFloat() / (mine + theirs)).coerceIn(0.04f, 0.96f), spring(0.8f, Spring.StiffnessLow), label = "share",
    )
    @Composable
    fun RowScope.Side(name: String, value: Int, color: Color, ahead: Boolean) = Column(
        Modifier.weight(1f).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally,
    ) {
        Avatar(name, color, 60.dp)
        Text(name, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            format(value), style = MaterialTheme.typography.headlineMedium.merge(Figures), maxLines = 1,
            fontWeight = if (ahead) FontWeight.Black else FontWeight.Medium,
            color = if (ahead) color else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Side(me, mine, duelColors.me, mine >= theirs)
            Text(
                stringResource(R.string.versus), Modifier.background(MaterialTheme.colorScheme.surfaceVariant, CircleShape).padding(horizontal = 12.dp, vertical = 8.dp),
                MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Black,
            )
            Side(rival, theirs, duelColors.rival, theirs >= mine)
        }
        Row(Modifier.fillMaxWidth().height(14.dp), Arrangement.spacedBy(4.dp)) {
            Box(Modifier.weight(share).fillMaxHeight().background(duelColors.me, CircleShape))
            Box(Modifier.weight(1f - share).fillMaxHeight().background(duelColors.rival, CircleShape))
        }
    }
}

/** One runner's lane. All lanes in a challenge share a scale, so their lengths compare directly. */
@Composable
fun Lane(name: String, value: String, fraction: Float, color: Color, leading: Boolean, note: String? = null, @DrawableRes icon: Int? = null) {
    val length by animateFloatAsState(fraction.coerceIn(0f, 1f), spring(0.85f, Spring.StiffnessLow), label = "lane")
    val track = MaterialTheme.colorScheme.surfaceVariant
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Avatar(name, color, icon = icon)
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    fontWeight = if (leading) FontWeight.Bold else FontWeight.Medium,
                )
                Text(value, style = MaterialTheme.typography.titleMedium.merge(Figures))
            }
            Canvas(Modifier.fillMaxWidth().padding(top = 6.dp).height(12.dp)) {
                val r = CornerRadius(size.height / 2)
                drawRoundRect(track, cornerRadius = r)
                if (length > 0f) {
                    val w = maxOf(size.width * length, size.height)
                    drawRoundRect(color, Offset(if (rtl) size.width - w else 0f, 0f), Size(w, size.height), r)
                }
            }
            if (note != null) Muted(note, Modifier.padding(top = 4.dp))
        }
    }
}

/** Tap a bar to read it. Time runs in reading direction, so right to left in Arabic. */
@Composable
fun BarChart(
    values: List<Int>, labels: List<String>, describe: @Composable (Int) -> String, modifier: Modifier = Modifier, goal: Int? = null,
) {
    var selected by remember(values.size) { mutableStateOf<Int?>(null) }
    val haptics = LocalHapticFeedback.current
    val top = values.maxOrNull() ?: 0
    val max = maxOf(top, goal ?: 0, 1)
    val summary = stringResource(R.string.chart_summary, number(top))
    val bar = MaterialTheme.colorScheme.primary
    val empty = MaterialTheme.colorScheme.surfaceVariant
    val line = duelColors.win
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Column(modifier.semantics { contentDescription = summary }) {
        val at = selected?.takeIf { it in values.indices }
        Text(
            if (at == null) stringResource(R.string.chart_hint) else describe(at) + " · " + number(values[at]),
            Modifier.padding(bottom = 10.dp), style = MaterialTheme.typography.bodyMedium.merge(TextStyle(fontFeatureSettings = "tnum")),
            color = if (at == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        )
        Canvas(
            Modifier.fillMaxWidth().height(150.dp).pointerInput(values.size, rtl) {
                detectTapGestures { tap ->
                    val i = (tap.x / size.width * values.size).toInt().coerceIn(values.indices)
                    val index = if (rtl) values.size - 1 - i else i
                    selected = if (selected == index) null else index
                    haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                }
            },
        ) {
            val slot = size.width / values.size
            val width = minOf(slot * 0.66f, 28.dp.toPx())
            values.forEachIndexed { i, v ->
                val h = maxOf(size.height * v / max, 4.dp.toPx())
                val index = if (rtl) values.size - 1 - i else i
                val color = if (v == 0) empty else if (at == null || at == i) bar else bar.copy(alpha = 0.35f)
                drawRoundRect(
                    color, Offset(slot * index + (slot - width) / 2, size.height - h), Size(width, h),
                    CornerRadius(minOf(width / 2, 6.dp.toPx())),
                )
            }
            if (goal != null) {
                val y = size.height * (1 - goal.toFloat() / max)
                drawLine(line, Offset(0f, y), Offset(size.width, y), 1.5.dp.toPx())
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            for (label in labels) Text(
                label, Modifier.weight(1f), MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall, maxLines = 1,
                textAlign = if (labels.size == values.size) TextAlign.Center else null,
            )
        }
    }
}
