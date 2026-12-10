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
            body = "${Money.format(a.entry.paise)} · ${a.entry.category} on ${Labels.day(a.entry.date, LocalDate.now())}.",
            yes = "Delete", no = "Keep", tag = "delete",
            onYes = { vm.confirmDelete(a.entry) }, onNo = { vm.ask = null },
        )
        is Ask.Create -> Question(
            title = "New to Pie?",
            body = "Make a Pie account for ${a.email}?\n\nAlready made one? Check the email for typos.",
            yes = "Yes, make it", no = "Fix email", tag = "create",
            onYes = { vm.create(a.email) }, onNo = { vm.ask = null },
        )
        Ask.Logout -> {
            val n = data.pending.size
            Question(
                title = "Log out of Pie?",
                body = if (n > 0) "$n ${if (n == 1) "entry has" else "entries have"} not been saved online yet. Logging out now loses ${if (n == 1) "it" else "them"}. Get online first to keep ${if (n == 1) "it" else "them"}."
                else "Your entries stay saved. Log in again any time with the same email and password.",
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

/** Log in again after the owner changed the password. Every entry stays on the phone meanwhile. */
@Composable
fun ReloginDialog(vm: PieVm, data: PieData) {
    var email by remember { mutableStateOf(data.email) }
    var pw by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { vm.reloginOpen = false },
        title = { Text("Log in again") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Your Pie password was changed. Type the new one. Ask the person who gave you Pie if you don't know it.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = email, onValueChange = { email = it }, label = { Text("Email") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier.fillMaxWidth().testTag("reloginEmail"),
                )
                OutlinedTextField(
                    value = pw, onValueChange = { pw = it }, label = { Text("Password") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth().testTag("reloginPassword"),
                )
                vm.setupError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("reloginError")) }
            }
        },
        confirmButton = { TextButton(onClick = { vm.relogin(email, pw) }, enabled = !vm.busy, modifier = Modifier.testTag("reloginGo")) { Text("Log in") } },
        dismissButton = { TextButton(onClick = { vm.reloginOpen = false }) { Text("Later") } },
    )
}
