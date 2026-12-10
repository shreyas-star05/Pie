package com.shreyas.pie.ui

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shreyas.pie.PieVm
import com.shreyas.pie.core.Defaults
import com.shreyas.pie.core.PieData

/** First run: the Sheet link once, then your name and a password (a new name gets its own tab in the Sheet). */
@Composable
fun SetupScreen(vm: PieVm, data: PieData) {
    val linkStep = data.url.isEmpty() || vm.changingLink
    Column(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Gap(24)
        Text("🥧", fontSize = 56.sp)
        Text("Pie", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
        Text(
            "Note every payment in a few taps. It all goes into your family's Google Sheet.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Gap(8)
        if (linkStep) LinkStep(vm, data) else WhoStep(vm, data)
        vm.setupError?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("setupError"))
        }
        if (vm.busy) CircularProgressIndicator(Modifier.size(28.dp).align(Alignment.CenterHorizontally))
    }
}

/** Closes the keyboard, so it doesn't stay up over the keypad once Pie opens. */
@Composable
private fun rememberCloseKeyboard(): () -> Unit {
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    return {
        focus.clearFocus()
        keyboard?.hide()
    }
}

@Composable
private fun LinkStep(vm: PieVm, data: PieData) {
    val ctx = LocalContext.current
    val closeKeyboard = rememberCloseKeyboard()
    Text("1. Connect to the Sheet", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    OutlinedTextField(
        value = vm.linkText,
        onValueChange = { vm.linkText = it; vm.setupError = null },
        label = { Text("Sheet link") },
        placeholder = { Text("https://script.google.com/macros/s/…/exec") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
        keyboardActions = KeyboardActions(onGo = { closeKeyboard(); vm.connect() }),
        modifier = Modifier.fillMaxWidth().testTag("link"),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = {
            clipboardText(ctx)?.let { vm.linkText = it.trim(); vm.setupError = null }
        }, modifier = Modifier.testTag("paste")) { Text("Paste") }
        if (vm.changingLink && data.url.isNotEmpty()) TextButton(onClick = { vm.changingLink = false; vm.linkText = data.url }) { Text("Keep the old link") }
    }
    Button(
        onClick = { closeKeyboard(); vm.connect() },
        enabled = !vm.busy && vm.linkText.isNotBlank(),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().height(52.dp).testTag("connect"),
    ) { Text("Connect", fontSize = 16.sp) }
    Text(
        "Ask the person who set up your family Sheet for this link. They get it in the Sheet under Extensions > Apps Script > Deploy > Manage deployments.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun WhoStep(vm: PieVm, data: PieData) {
    var show by remember { mutableStateOf(false) }
    val closeKeyboard = rememberCloseKeyboard()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            "✓ Connected to ${data.sheetName.ifBlank { "your Sheet" }}",
            color = PieColors.income,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f).testTag("connected"),
        )
        TextButton(onClick = { vm.changingLink = true; vm.setupError = null }, modifier = Modifier.testTag("changeLink")) { Text("Change") }
    }
    Text("2. Who are you?", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    OutlinedTextField(
        value = vm.nameText,
        onValueChange = { vm.nameText = it.take(Defaults.NAME_MAX); vm.setupError = null },
        label = { Text("Your name") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
        modifier = Modifier.fillMaxWidth().testTag("name"),
    )
    OutlinedTextField(
        value = vm.passwordText,
        onValueChange = { vm.passwordText = it.take(40); vm.setupError = null },
        label = { Text("Password") },
        singleLine = true,
        visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { closeKeyboard(); vm.join() }),
        trailingIcon = { TextButton(onClick = { show = !show }) { Text(if (show) "Hide" else "Show") } },
        modifier = Modifier.fillMaxWidth().testTag("password"),
    )
    Text(
        "Pick a password just for Pie, not your bank or UPI PIN. The Sheet's owner can see it there if you ever forget it.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Button(
        onClick = { closeKeyboard(); vm.join() },
        enabled = !vm.busy,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().height(52.dp).testTag("continue"),
    ) { Text("Continue", fontSize = 16.sp) }
    Text(
        "New here? Type your name and a password, and Pie makes your own page in the Sheet. Already joined? Use the same name and password.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

private fun clipboardText(ctx: Context): String? {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
    val clip = cm.primaryClip ?: return null
    if (clip.itemCount == 0) return null
    return clip.getItemAt(0).coerceToText(ctx)?.toString()
}
