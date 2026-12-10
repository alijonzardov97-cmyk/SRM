package com.srm.app

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import com.srm.app.test.TestScreen
import com.srm.app.test.TestViewModel
import com.srm.app.ui.SrmTheme

class MainActivity : ComponentActivity() {
    private val vm: TestViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            SrmTheme {
                val perms = if (Build.VERSION.SDK_INT >= 31)
                    arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
                else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
                val launcher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions()
                ) { granted ->
                    if (granted.values.all { it }) vm.ble.connectToFirst()
                }
                TestScreen(vm, onConnect = { launcher.launch(perms) })
            }
        }
    }

    override fun onStop() {
        // уходим с экрана — останавливаем все узлы
        vm.stopAll()
        super.onStop()
    }
}
