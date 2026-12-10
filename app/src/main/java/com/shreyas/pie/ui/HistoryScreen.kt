package com.shreyas.pie.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shreyas.pie.PieVm
import com.shreyas.pie.Tab
import com.shreyas.pie.core.DayGroup
import com.shreyas.pie.core.Entry
import com.shreyas.pie.core.Kind
import com.shreyas.pie.core.Labels
import com.shreyas.pie.core.Money
import com.shreyas.pie.core.PieData
import com.shreyas.pie.core.Stats
import com.shreyas.pie.core.Sync
import com.shreyas.pie.core.Totals
import java.time.LocalDate
import java.time.YearMonth

/** This month's entries, day by day, with the month's totals. Tap an entry to fix or delete it. */
@Composable
fun HistoryScreen(vm: PieVm, data: PieData, syncing: Boolean) {
    val list = Stats.month(data.entries, vm.month)
    val totals = Stats.totals(list)
    val thisMonth = YearMonth.now()
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        Header("History", onBack = { vm.tab = Tab.ADD }) {
            IconButton(onClick = { vm.syncSoon(feedback = true) }, modifier = Modifier.testTag("refresh")) {
                if (syncing) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                else Icon(Icons.Filled.Refresh, contentDescription = "Get the latest from the Sheet")
            }
        }
        if (data.needsLogin) LoginBanner(vm)
        Sync.refusedMessage(data)?.let { WarnLine(it, tag = "refused") }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { vm.month = vm.month.minusMonths(1) }, modifier = Modifier.testTag("prevMonth")) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous month")
            }
            Text(
                Labels.month(vm.month),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f).testTag("month"),
            )
            IconButton(onClick = { vm.month = vm.month.plusMonths(1) }, enabled = vm.month < thisMonth, modifier = Modifier.testTag("nextMonth")) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next month")
            }
        }
        TotalsRow(totals)
        StatusLine(data, syncing)
        if (list.isEmpty()) {
            Box(Modifier.fillMaxWidth().weight(1f).padding(32.dp), contentAlignment = Alignment.Center) {
                Text(
                    "Nothing logged in ${Labels.month(vm.month)}.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("empty"),
                )
            }
        } else {
            LazyColumn(Modifier.fillMaxWidth().weight(1f).testTag("historyList"), contentPadding = PaddingValues(bottom = 24.dp)) {
                Stats.days(list).forEach { g ->
                    item(key = "day-" + g.date) { DayHeader(g) }
                    items(g.entries, key = { it.id }) { e -> EntryRow(e, data) { vm.startEdit(e) } }
                }
            }
        }
    }
}

@Composable
private fun TotalsRow(t: Totals) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surface).padding(vertical = 10.dp),
    ) {
        Total("Spent", Money.format(t.spent), PieColors.expense, "totalSpent", Modifier.weight(1f))
        Total("Received", Money.format(t.received), PieColors.income, "totalReceived", Modifier.weight(1f))
        Total("Balance", Money.format(t.balance), MaterialTheme.colorScheme.onSurface, "totalLeft", Modifier.weight(1f))
    }
}

@Composable
private fun Total(label: String, value: String, color: Color, tag: String, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag(tag))
    }
}

@Composable
private fun StatusLine(data: PieData, syncing: Boolean) {
    val n = data.pending.size
    val text = when {
        syncing -> "Talking to the Sheet…"
        data.needsLogin -> if (n > 0) "$n waiting to upload" else null
        n > 0 && data.lastError != null -> "$n waiting to upload: ${data.lastError}"
        n > 0 -> "$n waiting to upload"
        data.lastError != null -> data.lastError
        else -> null
    } ?: return
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = if (n > 0) PieColors.warn else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp).testTag("status"),
    )
}

@Composable
private fun DayHeader(g: DayGroup) {
    val parts = listOfNotNull(
        if (g.totals.spent > 0) "−" + Money.format(g.totals.spent) else null,
        if (g.totals.received > 0) "+" + Money.format(g.totals.received) else null,
    )
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(Labels.day(g.date, LocalDate.now()), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        Text(parts.joinToString("   "), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.surfaceVariant)
}

@Composable
private fun EntryRow(e: Entry, data: PieData, onClick: () -> Unit) {
    val failed = data.failed(e.id)
    val pending = data.isPending(e.id)
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).semantics(mergeDescendants = true) {}
            .padding(horizontal = 16.dp, vertical = 10.dp).testTag("row:" + e.id),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(data.emojiFor(e.kind, e.category), fontSize = 22.sp)
        Column(Modifier.weight(1f)) {
            Text(e.category, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val detail = Labels.detail(e)
            if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                (if (e.kind == Kind.INCOME) "+" else "−") + Money.format(e.paise),
                fontWeight = FontWeight.Bold,
                color = PieColors.of(e.kind),
            )
            when {
                failed != null -> Text("⚠ not in Sheet", fontSize = 11.sp, color = MaterialTheme.colorScheme.error)
                pending -> Text("⏳ uploading", fontSize = 11.sp, color = PieColors.warn, modifier = Modifier.testTag("pending:" + e.id))
            }
        }
    }
}
