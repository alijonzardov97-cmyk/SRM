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
import com.srm.app.ui.DosingScreen
import com.srm.app.ui.HomeScreen
import com.srm.app.ui.RecipesScreen
import com.srm.app.ui.SrmBottomBar
import com.srm.app.ui.SrmColors
import com.srm.app.ui.SrmTheme

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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

                BackHandler(enabled = screen != Screen.Home) { vm.back() }

                Column(Modifier.fillMaxSize().background(SrmColors.Bg).statusBarsPadding()) {
                    Column(Modifier.weight(1f)) {
                        when (screen) {
                            Screen.Home -> HomeScreen(vm, connect)
                            Screen.Recipes -> RecipesScreen(vm)
                            Screen.Batch -> BatchScreen(vm)
                            Screen.Dosing -> DosingScreen(vm)
                            Screen.Calib -> CalibScreen(vm)
                            Screen.Test -> TestScreen(vm, connect)
                        }
                    }
                    SrmBottomBar(screen, batch.active) { vm.go(it) }
                }
            }
        }
    }

    override fun onStop() {
        // ушли с экрана: все узлы стоп, партия прерывается
        vm.emergencyStop()
        super.onStop()
    }
}
