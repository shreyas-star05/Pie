package com.shreyas.pie.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shreyas.pie.PieVm
import com.shreyas.pie.core.PieData
import java.time.LocalDateTime

@Composable
fun Header(title: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack, modifier = Modifier.testTag("back")) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
        }
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        actions()
    }
}

/** A tap-to-choose chip. */
@Composable
fun Pill(text: String, selected: Boolean, color: Color, tag: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Text(
        text,
        fontSize = 15.sp,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        modifier = Modifier
            .clip(shape)
            .background(if (selected) color else MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .testTag(tag),
    )
}

/** A small outlined chip for the date and the note; highlighted when it holds something picked by hand. */
@Composable
fun SmallChip(text: String, highlighted: Boolean, tag: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    val c = if (highlighted) PieColors.warn else MaterialTheme.colorScheme.outline
    Text(
        text,
        fontSize = 14.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        color = if (highlighted) PieColors.warn else MaterialTheme.colorScheme.onSurface,
        fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Normal,
        modifier = modifier
            .clip(shape)
            .border(if (highlighted) 2.dp else 1.dp, c, shape)
            .background(if (highlighted) PieColors.warn.copy(alpha = 0.08f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp)
            .testTag(tag),
    )
}

/** "✓ In Sheet", "⏳ 2 to upload", "⚠ Offline": tap to sync now. */
@Composable
fun SyncBadge(vm: PieVm, data: PieData, syncing: Boolean) {
    val n = data.pending.size
    val (text, color) = when {
        syncing -> "Saving…" to MaterialTheme.colorScheme.onSurfaceVariant
        data.needsLogin -> "⚠ Log in" to MaterialTheme.colorScheme.error
        data.pending.any { it.error != null } -> "⚠ Check" to MaterialTheme.colorScheme.error
        n > 0 -> "⏳ $n to upload" to PieColors.warn
        data.lastSyncAt > 0 -> "✓ In Sheet" to PieColors.income
        else -> "" to Color.Transparent
    }
    if (text.isEmpty()) return
    Text(
        text,
        fontSize = 13.sp,
        color = color,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { vm.syncSoon(feedback = true) }.padding(horizontal = 8.dp, vertical = 6.dp).testTag("sync"),
    )
}

/** Shown when the Sheet no longer takes the saved name or password. Nothing is lost meanwhile. */
@Composable
fun LoginBanner(vm: PieVm) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.error.copy(alpha = 0.1f)).padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "The Sheet did not accept your password (was it changed?). Your entries are safe on the phone.",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f).padding(vertical = 8.dp),
        )
        TextButton(onClick = { vm.reloginOpen = true }, modifier = Modifier.testTag("reloginOpen")) { Text("Log in") }
    }
}

@Composable
fun WarnLine(text: String, tag: String = "warn") {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).testTag(tag),
    )
}

@Composable
fun Gap(h: Int = 8) = Spacer(Modifier.height(h.dp))

@Composable
fun HGap(w: Int = 8) = Spacer(Modifier.width(w.dp))

/** The phone's own date picker, then its time picker. Dates after today cannot be picked. */
fun pickDateTime(ctx: Context, start: LocalDateTime, onPicked: (LocalDateTime) -> Unit) {
    val d = DatePickerDialog(ctx, { _, y, m, day ->
        TimePickerDialog(ctx, { _, h, min -> onPicked(LocalDateTime.of(y, m + 1, day, h, min)) }, start.hour, start.minute, DateFormat.is24HourFormat(ctx)).show()
    }, start.year, start.monthValue - 1, start.dayOfMonth)
    d.datePicker.maxDate = System.currentTimeMillis()
    d.show()
}

fun pickTime(ctx: Context, minuteOfDay: Int, onPicked: (Int) -> Unit) {
    TimePickerDialog(ctx, { _, h, m -> onPicked(h * 60 + m) }, minuteOfDay / 60, minuteOfDay % 60, DateFormat.is24HourFormat(ctx)).show()
}

/** One text box in a dialog: for a note, a new "paid via" option and so on. */
@Composable
fun TextDialog(
    title: String,
    initial: String,
    label: String,
    maxLen: Int,
    confirm: String,
    tag: String,
    onDismiss: () -> Unit,
    extra: (@Composable () -> Unit)? = null,
    onConfirm: (String) -> String?,
) {
    var text by remember { mutableStateOf(initial) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(maxLen); error = null },
                    label = { Text(label) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    supportingText = { Text(error ?: "${text.length}/$maxLen") },
                    isError = error != null,
                    modifier = Modifier.fillMaxWidth().testTag("$tag:text"),
                )
                extra?.invoke()
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val problem = onConfirm(text)
                if (problem == null) onDismiss() else error = problem
            }, modifier = Modifier.testTag("$tag:ok")) { Text(confirm) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.testTag("$tag:cancel")) { Text("Cancel") }
        },
    )
}
