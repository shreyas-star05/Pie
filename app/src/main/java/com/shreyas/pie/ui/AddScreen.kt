package com.shreyas.pie.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shreyas.pie.Form
import com.shreyas.pie.PieVm
import com.shreyas.pie.Tab
import com.shreyas.pie.core.Category
import com.shreyas.pie.core.Defaults
import com.shreyas.pie.core.Emails
import com.shreyas.pie.core.Expr
import com.shreyas.pie.core.Kind
import com.shreyas.pie.core.Labels
import com.shreyas.pie.core.Money
import com.shreyas.pie.core.PieData
import java.time.LocalDate
import java.time.LocalDateTime

/** The home screen: log a payment in a few taps. */
@Composable
fun AddScreen(vm: PieVm, data: PieData, syncing: Boolean) {
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 2.dp, top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Hi, ${Emails.firstName(data.email)}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("hello"))
                Text(Labels.today(data.entries, LocalDate.now()), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("todayLine"))
            }
            SyncBadge(vm, data, syncing)
            IconButton(onClick = { vm.tab = Tab.HISTORY }, modifier = Modifier.testTag("nav:history")) {
                Icon(Icons.AutoMirrored.Filled.List, contentDescription = "History")
            }
            IconButton(onClick = { vm.tab = Tab.SETTINGS }, modifier = Modifier.testTag("nav:settings")) {
                Icon(Icons.Filled.Settings, contentDescription = "Settings")
            }
        }
        if (data.needsLogin) LoginBanner(vm)
        BillBanner(vm, data)
        EntryForm(vm, data, vm.form, editing = false)
    }
}

/** Changing or deleting a saved entry: the same form, filled in. */
@Composable
fun EditScreen(vm: PieVm, data: PieData, f: Form) {
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        Header("Edit entry", onBack = { vm.edit = null }) {
            TextButton(onClick = { f.editing?.let { vm.ask = com.shreyas.pie.Ask.Delete(it) } }, modifier = Modifier.testTag("delete")) {
                Text("Delete", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
            }
        }
        f.editing?.let { e -> data.failed(e.id)?.let { WarnLine("This entry couldn't be saved online ($it). Fix it and save, or delete it.") } }
        EntryForm(vm, data, f, editing = true)
    }
}

@Composable
fun EntryForm(vm: PieVm, data: PieData, f: Form, editing: Boolean) {
    val compact = LocalConfiguration.current.screenHeightDp < 720
    val kc = PieColors.of(f.kind)
    Column(Modifier.fillMaxSize()) {
        KindToggle(f.kind) { vm.setKind(it, editing) }
        AmountView(f, kc, compact)
        PaidViaRow(vm, data, f, editing, kc)
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp).testTag("catScroll"),
        ) {
            CategoryGrid(vm, data, f, editing, kc, compact)
            Gap(8)
        }
        WhenAndNote(vm, f, editing)
        Keypad(compact) { vm.key(it, editing) }
        SaveButton(f, kc) { vm.save(editing) }
    }
}

@Composable
private fun KindToggle(kind: Kind, onPick: (Kind) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).height(42.dp)
            .clip(RoundedCornerShape(21.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(3.dp),
    ) {
        for (k in Kind.entries) {
            val sel = k == kind
            val c = PieColors.of(k)
            Box(
                Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(18.dp))
                    .background(if (sel) c else Color.Transparent)
                    .clickable { onPick(k) }
                    .semantics { selected = sel }
                    .testTag("kind:" + k.label),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    k.label,
                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                    color = if (sel) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 16.sp,
                )
            }
        }
    }
}

/** The amount, big, with its words under it so an extra zero is easy to spot. */
@Composable
private fun AmountView(f: Form, kc: Color, compact: Boolean) {
    val p = f.paise
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (f.expr.hasOperator) {
            Text(f.expr.display(), style = MaterialTheme.typography.titleMedium, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("amountExpr"))
            Text(
                "= " + Money.format(p ?: 0),
                fontSize = if (compact) 32.sp else 38.sp,
                fontWeight = FontWeight.Bold,
                color = if ((p ?: 0) > 0) kc else MaterialTheme.colorScheme.error,
                maxLines = 1,
                modifier = Modifier.testTag("amount"),
            )
        } else {
            val shown = if (f.expr.isEmpty) "₹0" else "₹" + f.expr.display()
            Text(
                shown,
                fontSize = when {
                    shown.length > 12 -> 32.sp
                    compact -> 36.sp
                    else -> 44.sp
                },
                fontWeight = FontWeight.Bold,
                color = if (f.expr.isEmpty) muted.copy(alpha = 0.45f) else kc,
                maxLines = 1,
                modifier = Modifier.testTag("amount"),
            )
        }
        Text(
            Money.words(p ?: 0).ifEmpty { " " },
            style = MaterialTheme.typography.bodyMedium,
            color = muted,
            textAlign = TextAlign.Center,
            maxLines = 2,
            modifier = Modifier.testTag("amountWords"),
        )
    }
}

@Composable
private fun PaidViaRow(vm: PieVm, data: PieData, f: Form, editing: Boolean, kc: Color) {
    // an entry from the Sheet may use an option this phone does not list: show it too
    val options = if (f.paidVia.isNotBlank() && f.paidVia !in data.paidVia) data.paidVia + f.paidVia else data.paidVia
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(if (f.kind == Kind.INCOME) "Into" else "Paid by", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        options.forEach { p -> Pill(p, selected = f.paidVia == p, color = kc, tag = "pay:$p") { vm.pickPaidVia(p, editing) } }
    }
}

@Composable
private fun CategoryGrid(vm: PieVm, data: PieData, f: Form, editing: Boolean, kc: Color, compact: Boolean) {
    var adding by remember { mutableStateOf(false) }
    val base = data.cats(f.kind)
    val chosen = f.category
    val cats = if (chosen != null && base.none { it.name == chosen }) base + Category(chosen, data.emojiFor(f.kind, chosen)) else base
    val tiles: List<Category?> = cats + listOf(null)   // null: the "New" tile
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tiles.chunked(4).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { c ->
                    if (c == null) NewTile(Modifier.weight(1f), compact) { adding = true }
                    else CatTile(c, selected = chosen == c.name, kc = kc, compact = compact, modifier = Modifier.weight(1f)) { vm.pickCategory(c.name, editing) }
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
    if (adding) AddCategoryDialog(f.kind, onDismiss = { adding = false }) { name, emoji -> vm.addCategory(f.kind, name, emoji, selectIn = editing) }
}

@Composable
private fun CatTile(c: Category, selected: Boolean, kc: Color, compact: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier
            .height(if (compact) 64.dp else 72.dp)
            .clip(shape)
            .background(if (selected) kc.copy(alpha = 0.15f) else MaterialTheme.colorScheme.surfaceVariant)
            .then(if (selected) Modifier.border(2.dp, kc, shape) else Modifier)
            .clickable(onClick = onClick)
            .semantics { this.selected = selected }
            .testTag("cat:" + c.name)
            .padding(horizontal = 2.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(c.emoji, fontSize = if (compact) 20.sp else 24.sp)
        Text(
            c.name,
            fontSize = 12.sp,
            lineHeight = 14.sp,
            maxLines = 2,
            textAlign = TextAlign.Center,
            overflow = TextOverflow.Ellipsis,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = if (selected) kc else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun NewTile(modifier: Modifier, compact: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier.height(if (compact) 64.dp else 72.dp).clip(shape).border(1.dp, MaterialTheme.colorScheme.outline, shape)
            .clickable(onClick = onClick).testTag("cat:new"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text("+", fontSize = 22.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("New", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun AddCategoryDialog(kind: Kind, onDismiss: () -> Unit, onAdd: (String, String) -> String?) {
    var emoji by remember { mutableStateOf(Defaults.EMOJIS.first()) }
    TextDialog(
        title = if (kind == Kind.INCOME) "New income type" else "New category",
        initial = "",
        label = "Name",
        maxLen = Defaults.CATEGORY_MAX,
        confirm = "Add",
        tag = "newCat",
        onDismiss = onDismiss,
        extra = {
            Text("Pick a picture", style = MaterialTheme.typography.labelLarge)
            Defaults.EMOJIS.chunked(8).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    row.forEach { e ->
                        Box(
                            Modifier.size(32.dp).clip(RoundedCornerShape(8.dp))
                                .background(if (e == emoji) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                                .clickable { emoji = e },
                            contentAlignment = Alignment.Center,
                        ) { Text(e, fontSize = 18.sp) }
                    }
                }
            }
        },
    ) { name -> onAdd(name, emoji) }
}

@Composable
private fun WhenAndNote(vm: PieVm, f: Form, editing: Boolean) {
    val ctx = LocalContext.current
    var noting by remember { mutableStateOf(false) }
    val today = LocalDate.now()
    val at = f.whenAt
    val orig = f.editing
    val whenLabel = when {
        at != null -> Labels.day(at.toLocalDate(), today) + ", " + Labels.time(hhmm(at))
        orig != null -> Labels.day(orig.date, today) + if (orig.time.isNotBlank()) ", " + Labels.time(orig.time) else ""
        else -> "Today, now"
    }
    val picked = at != null && at.toLocalDate() != today
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SmallChip("📅 $whenLabel", highlighted = picked, tag = "when", modifier = Modifier.weight(1f)) {
            val start = at ?: orig?.let { o -> o.date.atTime(timeOr(o.time)) } ?: LocalDateTime.now()
            pickDateTime(ctx, start) { vm.setWhen(it, editing) }
        }
        if (at != null && !editing) {
            SmallChip("✕ Now", highlighted = false, tag = "whenReset") { vm.setWhen(null, editing) }
        }
        SmallChip(if (f.note.isBlank()) "📝 Note" else "📝 ${f.note}", highlighted = false, tag = "note", modifier = Modifier.weight(1f)) { noting = true }
    }
    if (noting) {
        TextDialog(
            title = "Note",
            initial = f.note,
            label = "What was it for? (optional)",
            maxLen = Defaults.NOTE_MAX,
            confirm = "Done",
            tag = "noteDialog",
            onDismiss = { noting = false },
        ) { vm.setNote(it.trim(), editing); null }
    }
}

private fun hhmm(t: LocalDateTime) = t.hour.toString().padStart(2, '0') + ":" + t.minute.toString().padStart(2, '0')

private fun timeOr(hhmm: String): java.time.LocalTime =
    runCatching { java.time.LocalTime.parse(hhmm) }.getOrDefault(java.time.LocalTime.NOON)

private val KEYS = listOf(
    listOf("1", "2", "3", Expr.BACK),
    listOf("4", "5", "6", Expr.PLUS),
    listOf("7", "8", "9", Expr.MINUS),
    listOf(Expr.DOUBLE_ZERO, "0", Expr.DOT, Expr.CLEAR),
)

@Composable
private fun Keypad(compact: Boolean, onKey: (String) -> Unit) {
    val haptic = LocalHapticFeedback.current
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 2.dp).testTag("keypad"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        KEYS.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { k ->
                    Key(k, compact, Modifier.weight(1f)) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onKey(k)
                    }
                }
            }
        }
    }
}

@Composable
private fun Key(k: String, compact: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val (label, spoken) = when (k) {
        Expr.BACK -> "⌫" to "Delete last digit"
        Expr.PLUS -> "+" to "Plus"
        Expr.MINUS -> "−" to "Minus"
        Expr.CLEAR -> "C" to "Clear amount"
        Expr.DOT -> "." to "Point"
        else -> k to k
    }
    val op = k == Expr.BACK || k == Expr.PLUS || k == Expr.MINUS || k == Expr.CLEAR
    Box(
        modifier
            .height(if (compact) 42.dp else 50.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (op) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .semantics { contentDescription = spoken }
            .testTag("key:$k"),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontSize = 22.sp, fontWeight = FontWeight.Medium, color = if (op) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun SaveButton(f: Form, kc: Color, onSave: () -> Unit) {
    val p = f.paise
    val ok = Labels.canSave(p, f.category)
    Button(
        onClick = onSave,
        enabled = ok,
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(containerColor = kc, contentColor = Color.White),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).height(54.dp).testTag("save"),
    ) {
        Text(
            Labels.saveButton(f.kind, p, f.category, editing = f.editing != null, paidVia = f.paidVia),
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
