package com.shreyas.pie

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.shreyas.pie.core.Kind
import com.shreyas.pie.core.PieData
import com.shreyas.pie.ui.AddScreen
import com.shreyas.pie.ui.AskDialogs
import com.shreyas.pie.ui.CardsScreen
import com.shreyas.pie.ui.EditScreen
import com.shreyas.pie.ui.HistoryScreen
import com.shreyas.pie.ui.PieTheme
import com.shreyas.pie.ui.ReloginDialog
import com.shreyas.pie.ui.SettingsScreen
import com.shreyas.pie.ui.SetupScreen
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    val vm: PieVm by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handle(intent)
        Reminder.schedule(this, vm.data.value)
        BillReminder.schedule(this, vm.data.value)
        setContent { PieTheme { PieRoot(vm) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    override fun onResume() {
        super.onResume()
        vm.onResume()
    }

    override fun onPause() {
        super.onPause()
        vm.onPause()
    }

    /** Shortcuts and the reminder open Pie on the right screen. */
    fun handle(i: Intent?) {
        when (i?.action) {
            Shortcuts.ADD_EXPENSE -> vm.openAdd(Kind.EXPENSE)
            Shortcuts.ADD_INCOME -> vm.openAdd(Kind.INCOME)
            Shortcuts.HISTORY -> { vm.edit = null; vm.tab = Tab.HISTORY }
            BillReminder.OPEN_CARDS -> { vm.edit = null; vm.tab = Tab.CARDS }
        }
    }
}

@Composable
fun PieRoot(vm: PieVm) {
    val data by vm.data.collectAsState()
    val syncing by vm.repo.syncing.collectAsState()
    val host = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    // a message about one person's entry never stays up for the next person
    LaunchedEffect(data.email) { host.currentSnackbarData?.dismiss() }

    LaunchedEffect(Unit) {
        vm.snacks.collect { s ->
            scope.launch {
                host.currentSnackbarData?.dismiss()
                val r = host.showSnackbar(s.text, actionLabel = if (s.undo != null) "Undo" else null, duration = SnackbarDuration.Short)
                if (r == SnackbarResult.ActionPerformed) s.undo?.invoke()
            }
        }
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        val editing = vm.edit
        when {
            !data.loggedIn -> SetupScreen(vm)
            editing != null -> EditScreen(vm, data, editing)
            vm.tab == Tab.HISTORY -> HistoryScreen(vm, data, syncing)
            vm.tab == Tab.SETTINGS -> SettingsScreen(vm, data, syncing)
            vm.tab == Tab.CARDS -> CardsScreen(vm, data)
            else -> AddScreen(vm, data, syncing)
        }
        // on Add it shows at the top, so it never covers Save while the next entry is typed
        val top = data.loggedIn && editing == null && vm.tab == Tab.ADD
        SnackbarHost(
            host,
            Modifier.align(if (top) Alignment.TopCenter else Alignment.BottomCenter)
                .then(if (top) Modifier.statusBarsPadding() else Modifier.navigationBarsPadding())
                .testTag("snack"),
        )
    }

    AskDialogs(vm, data)
    if (vm.reloginOpen && data.loggedIn) ReloginDialog(vm, data)
    NotificationAsk(vm, data)

    BackHandler(enabled = data.loggedIn && (vm.edit != null || vm.tab != Tab.ADD)) {
        if (vm.edit != null) vm.edit = null else vm.tab = Tab.ADD
    }
}

/** Asks once, after the first login, to allow the evening reminder's notification (Android 13 and newer). */
@Composable
private fun NotificationAsk(vm: PieVm, data: PieData) {
    if (Build.VERSION.SDK_INT < 33) return
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.markAskedNotifications() }
    LaunchedEffect(data.loggedIn, data.askedNotifications, data.reminderOn) {
        if (data.loggedIn && data.reminderOn && !data.askedNotifications) {
            vm.markAskedNotifications()
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
