package com.srm.app

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.srm.app.test.TestScreen
import com.srm.app.ui.BatchScreen
import com.srm.app.ui.CalibScreen
import com.srm.app.ui.JournalScreen
import com.srm.app.ui.WizardScreen
import com.srm.app.ui.AboutScreen
import com.srm.app.ui.MenuScreen
import com.srm.app.ui.CapsScreen
import com.srm.app.ui.PrefsScreen
import com.srm.app.ui.ProcessScreen
import com.srm.app.update.UpdateState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.srm.app.ui.DosingScreen
import com.srm.app.ui.HomeScreen
import com.srm.app.ui.RecipesScreen
import com.srm.app.ui.SrmBottomBar
import com.srm.app.ui.SrmColors
import com.srm.app.ui.SrmTheme

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(Loc.wrap(newBase, global = false))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33) {
            registerForActivityResult(ActivityResultContracts.RequestPermission()) { }.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent {
            SrmTheme {
                val perms = if (Build.VERSION.SDK_INT >= 31)
                    arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
                else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
                val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
                    if (granted.values.all { it }) vm.ble.connectToFirst()
                }
                val connect = { launcher.launch(perms) }
                val screen by vm.screen.collectAsState()
                val batch by vm.runner.ui.collectAsState()

                val up by vm.updater.state.collectAsState()
                var dismissed by remember { mutableStateOf(false) }
                (up as? UpdateState.Available)?.takeIf { !dismissed && !batch.active }?.let { a ->
                    AlertDialog(
                        onDismissRequest = { dismissed = true },
                        title = { Text(S(R.string.s023)) },
                        text = { Text(S(R.string.s024, a.info.versionName) + if (a.info.notes.isNotBlank()) "\n\n${a.info.notes}" else "") },
                        confirmButton = { TextButton(onClick = { dismissed = true; vm.installUpdate(a.info) }) { Text(S(R.string.s025)) } },
                        dismissButton = { TextButton(onClick = { dismissed = true }) { Text(S(R.string.s026)) } },
                    )
                }

                BackHandler(enabled = screen != Screen.Home) { vm.back() }

                val alarm by vm.alarm.collectAsState()
                Column(Modifier.fillMaxSize().background(SrmColors.Bg).statusBarsPadding()) {
                    if (alarm) {
                        Row(
                            Modifier.fillMaxWidth().background(SrmColors.Danger).padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(S(R.string.s027), color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                                Text(batch.error ?: S(R.string.s028), color = Color.White, fontSize = 13.sp)
                            }
                            Button(
                                onClick = { vm.resetAlarm() },
                                colors = ButtonDefaults.buttonColors(Color.White, SrmColors.Danger),
                            ) { Text(S(R.string.s029), fontWeight = FontWeight.Bold) }
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        when (screen) {
                            Screen.Home -> HomeScreen(vm, connect)
                            Screen.Recipes -> RecipesScreen(vm)
                            Screen.Batch -> BatchScreen(vm)
                            Screen.Dosing -> DosingScreen(vm)
                            Screen.Service -> com.srm.app.ui.ServiceScreen(vm)
                            Screen.Menu -> MenuScreen(vm)
                            Screen.Calib -> CalibScreen(vm)
                            Screen.Test -> TestScreen(vm)
                            Screen.Caps -> CapsScreen(vm)
                            Screen.Prefs -> PrefsScreen(vm)
                            Screen.Process -> ProcessScreen(vm)
                            Screen.About -> AboutScreen(vm)
                            Screen.Wizard -> WizardScreen(vm)
                            Screen.Journal -> JournalScreen(vm)
                        }
                    }
                    val calibNow by vm.calib.collectAsState()
                    val marksNow by vm.marks.collectAsState()
                    SrmBottomBar(screen, batch.active, com.srm.app.ui.calibMissing(calibNow, marksNow).isNotEmpty()) { vm.go(it) }
                }
            }
        }
    }

    override fun onStop() {
        // экран погас или приложение свернули: партия и обслуживание продолжаются (процесс держит KeepAliveService),
        // а ручные включения узлов на экране проверки гасим
        if (!vm.runner.isActive && !vm.service.isActive) vm.emergencyStop()
        super.onStop()
    }
}
