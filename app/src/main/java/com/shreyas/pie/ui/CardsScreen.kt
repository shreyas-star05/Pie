package com.shreyas.pie.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.shreyas.pie.PieVm
import com.shreyas.pie.Tab
import com.shreyas.pie.core.BillState
import com.shreyas.pie.core.BillStatus
import com.shreyas.pie.core.Bills
import com.shreyas.pie.core.CardBill
import com.shreyas.pie.core.Money
import com.shreyas.pie.core.PieData
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)

/** Card bills: each card's statement and due date, a tick when it's paid. Reminders only. */
@Composable
fun CardsScreen(vm: PieVm, data: PieData) {
    val today = LocalDate.now()
    var editing by remember { mutableStateOf<CardBill?>(null) }
    var adding by remember { mutableStateOf(false) }
    var paying by remember { mutableStateOf<BillStatus?>(null) }
    var removing by remember { mutableStateOf<CardBill?>(null) }
    val statuses = Bills.statuses(data.cards, data.billsPaid, today).sortedWith(compareBy<BillStatus>({ it.state == BillState.PAID }, { it.due }))

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).testTag("cards")) {
        Header("Card bills", onBack = { vm.tab = Tab.ADD })
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Pie reminds you before each bill is due. Tick it when you've paid. Paying a card bill is never logged as spending, because the purchases already are.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (statuses.isEmpty()) {
                Text("No cards yet. Add one with its statement day and due day from the bill.", modifier = Modifier.testTag("noCards"))
            }
            statuses.forEach { s ->
                CardRow(
                    s,
                    onPaid = { paying = s },
                    onUndo = { vm.unmarkPaid(s.card.id, s.due) },
                    onEdit = { editing = s.card },
                    onRemove = { removing = s.card },
                )
            }
            Button(onClick = { adding = true }, modifier = Modifier.testTag("addCard")) { Text("Add a card") }
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surface).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Morning nudges", fontWeight = FontWeight.Medium)
                    Text(
                        "At 10 AM on the statement day, 3 days before it's due, on the due day and the day after, until you tick it.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = data.cardReminders, onCheckedChange = { vm.setCardReminders(it) }, modifier = Modifier.testTag("cardReminderSwitch"))
            }
            Gap(24)
        }
    }

    if (adding || editing != null) {
        CardDialog(
            initial = editing,
            onDismiss = { adding = false; editing = null },
        ) { name, bill, due -> vm.saveCard(editing?.id, name, bill, due) }
    }
    paying?.let { s ->
        PaidDialog(s, onDismiss = { paying = null }) { paise, note -> vm.markPaid(s.card.id, s.due, paise, note) }
    }
    removing?.let { c ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Remove ${c.name}?") },
            text = { Text("Its reminders stop. Your spending entries aren't touched.") },
            confirmButton = {
                TextButton(onClick = { vm.removeCard(c.id); removing = null }, modifier = Modifier.testTag("cardRemove:ok")) {
                    Text("Remove", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Keep it") } },
        )
    }
}

private fun stateColor(s: BillState): Color = when (s) {
    BillState.PAID -> Color(0xFF2E7D32)
    BillState.OPEN -> Color(0xFF5C6BC0)
    BillState.SOON -> Color(0xFFEF8F00)
    BillState.TODAY -> Color(0xFFD84315)
    BillState.OVERDUE -> Color(0xFFC62828)
}

private fun stateLabel(s: BillStatus): String = when (s.state) {
    BillState.PAID -> "Paid"
    BillState.OPEN -> "In ${s.daysLeft} days"
    BillState.SOON -> if (s.daysLeft == 1L) "Tomorrow" else "In ${s.daysLeft} days"
    BillState.TODAY -> "Due today"
    BillState.OVERDUE -> "Overdue"
}

@Composable
private fun CardRow(s: BillStatus, onPaid: () -> Unit, onUndo: () -> Unit, onEdit: () -> Unit, onRemove: () -> Unit) {
    val name = s.card.name
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surface).padding(16.dp).testTag("card:$name"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text(
                stateLabel(s),
                color = Color.White,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(stateColor(s.state)).padding(horizontal = 10.dp, vertical = 4.dp).testTag("cardState:$name"),
            )
        }
        Text(
            "Statement on the ${Bills.ordinal(s.card.billDay)} · due on the ${Bills.ordinal(s.card.dueDay)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val paid = s.paid
        if (paid != null) {
            val amount = paid.paise?.let { " · ${Money.format(it)}" }.orEmpty()
            Text("Bill of ${s.statement.format(DAY)} paid on ${paid.paidOn.format(DAY)}$amount", modifier = Modifier.testTag("cardLine:$name"))
            if (paid.note.isNotBlank()) Text(paid.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Next statement ${s.nextStatement.format(DAY)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Text(
                if (s.state == BillState.OVERDUE) "Bill of ${s.statement.format(DAY)} was due ${s.due.format(DAY)}"
                else "Bill of ${s.statement.format(DAY)}: pay by ${s.due.format(DAY)}",
                color = if (s.needsYou) stateColor(s.state) else MaterialTheme.colorScheme.onSurface,
                fontWeight = if (s.needsYou) FontWeight.SemiBold else FontWeight.Normal,
                modifier = Modifier.testTag("cardLine:$name"),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (paid == null) {
                Button(onClick = onPaid, modifier = Modifier.testTag("cardPaid:$name")) { Text("Mark paid") }
            } else {
                OutlinedButton(onClick = onUndo, modifier = Modifier.testTag("cardUndo:$name")) { Text("Undo tick") }
            }
            TextButton(onClick = onEdit, modifier = Modifier.testTag("cardEdit:$name")) { Text("Edit") }
            TextButton(onClick = onRemove, modifier = Modifier.testTag("cardRemove:$name")) { Text("Remove", color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
private fun CardDialog(initial: CardBill?, onDismiss: () -> Unit, onSave: (String, Int?, Int?) -> String?) {
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var bill by remember { mutableStateOf(initial?.billDay?.toString().orEmpty()) }
    var due by remember { mutableStateOf(initial?.dueDay?.toString().orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add a card" else "Change ${initial.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(Bills.NAME_MAX); error = null },
                    label = { Text("Card name, for example Axis MY Zone") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    modifier = Modifier.fillMaxWidth().testTag("cardForm:name"),
                )
                OutlinedTextField(
                    value = bill,
                    onValueChange = { bill = it.filter(Char::isDigit).take(2); error = null },
                    label = { Text("Statement day (1 to 31)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth().testTag("cardForm:bill"),
                )
                OutlinedTextField(
                    value = due,
                    onValueChange = { due = it.filter(Char::isDigit).take(2); error = null },
                    label = { Text("Payment due day (1 to 31)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth().testTag("cardForm:due"),
                )
                Text(
                    error ?: "Both are on your card statement. A due day before the statement day means the next month.",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val problem = onSave(name, bill.toIntOrNull(), due.toIntOrNull())
                if (problem == null) onDismiss() else error = problem
            }, modifier = Modifier.testTag("cardForm:ok")) { Text(if (initial == null) "Add" else "Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss, modifier = Modifier.testTag("cardForm:cancel")) { Text("Cancel") } },
    )
}

@Composable
private fun PaidDialog(s: BillStatus, onDismiss: () -> Unit, onSave: (Long?, String) -> Unit) {
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${s.card.name} bill paid?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("The bill of ${s.statement.format(DAY)}, due ${s.due.format(DAY)}. Both boxes are optional and nothing is added to your spending.")
                OutlinedTextField(
                    value = amount,
                    onValueChange = { v -> amount = v.filter { it.isDigit() || it == '.' || it == ',' }.take(12) },
                    label = { Text("Amount paid (optional)") },
                    prefix = { Text("₹") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth().testTag("payForm:amount"),
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it.take(80) },
                    label = { Text("Note (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("payForm:note"),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val paise = amount.replace(",", "").toDoubleOrNull()?.takeIf { it > 0 }?.let { Money.paise(it) }
                onSave(paise, note)
                onDismiss()
            }, modifier = Modifier.testTag("payForm:ok")) { Text("Mark paid") }
        },
        dismissButton = { TextButton(onClick = onDismiss, modifier = Modifier.testTag("payForm:cancel")) { Text("Cancel") } },
    )
}

/** On the Add screen: a quiet line when a card bill needs you, until you tick it. */
@Composable
fun BillBanner(vm: PieVm, data: PieData) {
    if (data.cards.isEmpty()) return
    val today = LocalDate.now()
    val due = Bills.statuses(data.cards, data.billsPaid, today).filter { it.needsYou }.sortedBy { it.due }
    if (due.isEmpty()) return
    val first = due.first()
    val more = if (due.size > 1) " (+${due.size - 1} more)" else ""
    Text(
        "💳 ${Bills.line(first)}$more · tick it when paid",
        color = Color.White,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(stateColor(first.state))
            .clickable { vm.tab = Tab.CARDS }
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag("billBanner"),
    )
}
