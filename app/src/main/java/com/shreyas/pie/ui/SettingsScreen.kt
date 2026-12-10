package com.shreyas.pie.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shreyas.pie.Ask
import com.shreyas.pie.BuildConfig
import com.shreyas.pie.PieVm
import com.shreyas.pie.Reminder
import com.shreyas.pie.Shortcuts
import com.shreyas.pie.Tab
import com.shreyas.pie.core.Defaults
import com.shreyas.pie.core.Kind
import com.shreyas.pie.core.PieData
import com.shreyas.pie.core.ReminderTime

@Composable
fun SettingsScreen(vm: PieVm, data: PieData, syncing: Boolean) {
    val ctx = LocalContext.current
    var catKind by remember { mutableStateOf(Kind.EXPENSE) }
    var addingCat by remember { mutableStateOf(false) }
    var addingPay by remember { mutableStateOf(false) }
    var notifyTick by remember { mutableIntStateOf(0) }
    val askNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { notifyTick++ }
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        Header("Settings", onBack = { vm.tab = Tab.ADD })
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp).testTag("settingsList"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Card("You") {
                Text(data.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.testTag("me"))
                Text("Sheet: ${data.sheetName.ifBlank { "connected" }}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                val status = when {
                    syncing -> "Talking to the Sheet…"
                    data.pending.isNotEmpty() -> "${data.pending.size} waiting to upload"
                    data.lastSyncAt > 0 -> "Everything is in the Sheet"
                    else -> "Not synced yet"
                }
                Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { vm.syncSoon(feedback = true) }, modifier = Modifier.testTag("syncNow")) { Text("Sync now") }
                    OutlinedButton(onClick = { vm.ask = Ask.Logout }, modifier = Modifier.testTag("logout")) { Text("Log out") }
                }
            }

            Card("Evening reminder") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Every day at ${ReminderTime.label(data.reminderMinute)}", fontWeight = FontWeight.Medium)
                        Text("Only on days you haven't logged anything.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = data.reminderOn, onCheckedChange = { on ->
                        vm.setReminder(on = on)
                        if (on && Build.VERSION.SDK_INT >= 33) askNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }, modifier = Modifier.testTag("reminderSwitch"))
                }
                TextButton(onClick = { pickTime(ctx, data.reminderMinute) { vm.setReminder(minute = it) } }, modifier = Modifier.testTag("reminderTime")) { Text("Change time") }
                // notifyTick changes after the permission answer, so this is checked again then
                if (data.reminderOn && notifyTick >= 0 && !Reminder.canNotify(ctx)) {
                    Text("Notifications are off for Pie, so the reminder can't show.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = {
                        ctx.startActivity(
                            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }) { Text("Turn on notifications") }
                }
            }

            Card("Categories") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("Expense", catKind == Kind.EXPENSE, PieColors.expense, "catKind:Expense") { catKind = Kind.EXPENSE }
                    Pill("Income", catKind == Kind.INCOME, PieColors.income, "catKind:Income") { catKind = Kind.INCOME }
                }
                val cats = data.cats(catKind)
                cats.forEachIndexed { i, c ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(c.emoji, fontSize = 20.sp)
                        Text(c.name, modifier = Modifier.weight(1f).padding(start = 12.dp))
                        if (i > 0) IconButton(onClick = { vm.moveCategoryUp(catKind, c.name) }, modifier = Modifier.testTag("catUp:${c.name}")) {
                            Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Move ${c.name} up")
                        }
                        if (cats.size > 1) IconButton(onClick = { vm.removeCategory(catKind, c.name) }, modifier = Modifier.testTag("catRemove:${c.name}")) {
                            Icon(Icons.Filled.Close, contentDescription = "Remove ${c.name}")
                        }
                    }
                }
                Text("Removing one keeps old entries as they are.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedButton(onClick = { addingCat = true }, modifier = Modifier.testTag("addCategory")) { Text("Add a category") }
            }

            Card("Paid by") {
                data.paidVia.forEach { p ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(p, modifier = Modifier.weight(1f))
                        if (data.paidVia.size > 1) IconButton(onClick = { vm.removePaidVia(p) }, modifier = Modifier.testTag("payRemove:$p")) {
                            Icon(Icons.Filled.Close, contentDescription = "Remove $p")
                        }
                    }
                }
                Text("Add your own, like a card's name, to see later which one you used.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedButton(onClick = { addingPay = true }, modifier = Modifier.testTag("addPay")) { Text("Add an option") }
            }

            Card("Shortcuts") {
                Text("Long-press the Pie icon for Add expense, Add income and History.")
                if (Shortcuts.canPin(ctx)) {
                    OutlinedButton(onClick = { Shortcuts.pinAddExpense(ctx) }, modifier = Modifier.testTag("pinShortcut")) {
                        Text("Put \"Add expense\" on the home screen")
                    }
                }
            }

            Card("About") {
                Text("Pie ${BuildConfig.VERSION_NAME}")
                Text("Every entry goes to your family Google Sheet: one tab per person, plus an All tab.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("made by Shreyas", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = {
                    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://docs.google.com/spreadsheets/")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }) { Text("Open Google Sheets") }
            }
            Gap(24)
        }
    }
    if (addingCat) AddCategoryDialog(catKind, onDismiss = { addingCat = false }) { name, emoji -> vm.addCategory(catKind, name, emoji) }
    if (addingPay) {
        TextDialog(
            title = "New way to pay",
            initial = "",
            label = "For example: Octane card",
            maxLen = Defaults.PAID_VIA_MAX,
            confirm = "Add",
            tag = "newPay",
            onDismiss = { addingPay = false },
        ) { vm.addPaidVia(it) }
    }
}

@Composable
private fun Card(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surface).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        content()
    }
}
