package com.shreyas.pie.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.shreyas.pie.Ask
import com.shreyas.pie.PieVm
import com.shreyas.pie.core.Labels
import com.shreyas.pie.core.Money
import com.shreyas.pie.core.PieData
import java.time.LocalDate

/** The questions Pie asks before going on: big amount, double tap, delete, new person, log out. */
@Composable
fun AskDialogs(vm: PieVm, data: PieData) {
    when (val a = vm.ask) {
        null -> {}
        is Ask.Big -> Question(
            title = "Is ${Money.format(a.paise)} right?",
            body = "${Money.words(a.paise)}.\n\nBig amounts get a second look, so an extra zero never lands in the Sheet.",
            yes = "Yes, save", no = "Fix it", tag = "big",
            onYes = { vm.save(a.editing, skipBig = true) }, onNo = { vm.ask = null },
        )
        is Ask.Twin -> Question(
            title = "Save it again?",
            body = "You saved ${Money.format(a.twin.paise)} · ${a.twin.category} a moment ago. Is this a second, separate payment?",
            yes = "Yes, save again", no = "No", tag = "twin",
            onYes = { vm.save(a.editing, skipBig = true, skipTwin = true) }, onNo = { vm.ask = null },
        )
        is Ask.Delete -> Question(
            title = "Delete this entry?",
            body = "${Money.format(a.entry.paise)} · ${a.entry.category} on ${Labels.day(a.entry.date, LocalDate.now())}. It is removed from the Sheet too.",
            yes = "Delete", no = "Keep", tag = "delete",
            onYes = { vm.confirmDelete(a.entry) }, onNo = { vm.ask = null },
        )
        is Ask.Create -> Question(
            title = "New here?",
            body = "Nobody called ${a.name} is in this Sheet yet. Make a new page for ${a.name}?\n\nIf you joined before, check how you spelled your name.",
            yes = "Yes, make my page", no = "Fix the name", tag = "create",
            onYes = { vm.create(a.name) }, onNo = { vm.ask = null },
        )
        Ask.Logout -> {
            val n = data.pending.size
            Question(
                title = "Log out of Pie?",
                body = if (n > 0) "$n ${if (n == 1) "entry has" else "entries have"} not reached the Sheet yet. Logging out now loses ${if (n == 1) "it" else "them"}. Connect to the internet first to keep ${if (n == 1) "it" else "them"}."
                else "Your entries stay safe in the Sheet. Log in again any time with the same name and password.",
                yes = if (n > 0) "Log out anyway" else "Log out", no = "Stay", tag = "logout",
                onYes = { vm.logout() }, onNo = { vm.ask = null },
            )
        }
    }
}

@Composable
private fun Question(title: String, body: String, yes: String, no: String, tag: String, onYes: () -> Unit, onNo: () -> Unit) {
    AlertDialog(
        onDismissRequest = onNo,
        title = { Text(title, fontWeight = FontWeight.SemiBold) },
        text = { Text(body, modifier = Modifier.testTag("$tag:text")) },
        confirmButton = { TextButton(onClick = onYes, modifier = Modifier.testTag("${tag}Yes")) { Text(yes, fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = onNo, modifier = Modifier.testTag("${tag}No")) { Text(no) } },
    )
}

/** Log in again after the password was changed in the Sheet. Every entry stays on the phone meanwhile. */
@Composable
fun ReloginDialog(vm: PieVm, data: PieData) {
    var name by remember { mutableStateOf(data.name) }
    var pw by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { vm.reloginOpen = false },
        title = { Text("Log in again") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("The Sheet did not accept the saved password. Ask the Sheet's owner if it was changed.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Your name") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("reloginName"))
                OutlinedTextField(
                    value = pw, onValueChange = { pw = it }, label = { Text("Password") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth().testTag("reloginPassword"),
                )
                vm.setupError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("reloginError")) }
            }
        },
        confirmButton = { TextButton(onClick = { vm.relogin(name, pw) }, enabled = !vm.busy, modifier = Modifier.testTag("reloginGo")) { Text("Log in") } },
        dismissButton = { TextButton(onClick = { vm.reloginOpen = false }) { Text("Later") } },
    )
}
