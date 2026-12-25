package ru.garagecontroller.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Dialpad
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.garagecontroller.app.model.AppScreen
import ru.garagecontroller.app.telecom.CallManager
import ru.garagecontroller.app.ui.GarageControllerViewModel
import ru.garagecontroller.app.ui.components.CallStatusBanner
import ru.garagecontroller.app.ui.screens.AccessMenuScreen
import ru.garagecontroller.app.ui.screens.MainControlScreen
import ru.garagecontroller.app.ui.screens.PinChangeScreen
import ru.garagecontroller.app.ui.screens.PinEntryScreen
import ru.garagecontroller.app.ui.screens.SettingsScreen
import ru.garagecontroller.app.ui.theme.GarageControllerTheme

class MainActivity : ComponentActivity() {

    private val viewModel: GarageControllerViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            GarageControllerTheme {
                val state by viewModel.uiState.collectAsStateWithLifecycle()

                val permissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestMultiplePermissions()
                ) {
                    viewModel.refreshDialerRole(this)
                }

                val roleLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.StartActivityForResult()
                ) {
                    viewModel.refreshDialerRole(this)
                }

                LaunchedEffect(Unit) {
                    val missing = requiredPermissions().filter {
                        ContextCompat.checkSelfPermission(this@MainActivity, it) !=
                            PackageManager.PERMISSION_GRANTED
                    }
                    if (missing.isNotEmpty()) {
                        permissionLauncher.launch(missing.toTypedArray())
                    }
                    viewModel.refreshDialerRole(this@MainActivity)
                }

                Scaffold(
                    bottomBar = {
                        NavigationBar {
                            NavigationBarItem(
                                selected = state.screen != AppScreen.SETTINGS,
                                onClick = { viewModel.navigateTo(AppScreen.MAIN) },
                                icon = {
                                    Icon(
                                        imageVector = Icons.Outlined.Dialpad,
                                        contentDescription = "Управление"
                                    )
                                },
                                label = { Text("Управление") }
                            )
                            NavigationBarItem(
                                selected = state.screen == AppScreen.SETTINGS,
                                onClick = { viewModel.navigateTo(AppScreen.SETTINGS) },
                                icon = {
                                    Icon(
                                        imageVector = Icons.Outlined.Settings,
                                        contentDescription = "Настройки"
                                    )
                                },
                                label = { Text("Настройки") }
                            )
                        }
                    }
                ) { innerPadding ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        CallStatusBanner(
                            phoneNumber = state.phoneNumber,
                            callState = state.callState,
                            durationSeconds = state.callDurationSeconds,
                            isSpeakerEnabled = state.isSpeakerEnabled,
                            isSendingDtmf = state.isSendingDtmf,
                            isDefaultDialer = state.isDefaultDialer,
                            onRequestDialerRole = {
                                CallManager.createDefaultDialerRequestIntent(this@MainActivity)
                                    ?.let(roleLauncher::launch)
                            },
                            onCallClick = { viewModel.startCall(this@MainActivity) },
                            onToggleSpeaker = { viewModel.toggleSpeakerphone() },
                            onHangUpClick = { viewModel.endCall() }
                        )

                        Box(modifier = Modifier.weight(1f)) {
                            when (state.screen) {
                                AppScreen.MAIN -> MainControlScreen(
                                    state = state,
                                    onCommandClick = { digit ->
                                        viewModel.onMainCommandClick(this@MainActivity, digit)
                                    }
                                )
                                AppScreen.PIN_ENTRY -> PinEntryScreen(
                                    state = state,
                                    onDigitClick = { viewModel.onPinDigitClick(it) },
                                    onOpenAccessMenu = { viewModel.openAccessMenuAfterVoiceConfirmation() },
                                    onBack = { viewModel.navigateTo(AppScreen.MAIN) }
                                )
                                AppScreen.ACCESS_MENU -> AccessMenuScreen(
                                    state = state,
                                    onCommandClick = { viewModel.onAccessCommandClick(it) },
                                    onBack = { viewModel.navigateTo(AppScreen.MAIN) }
                                )
                                AppScreen.PIN_CHANGE -> PinChangeScreen(
                                    state = state,
                                    onDigitClick = { viewModel.onPinChangeDigitClick(it) },
                                    onFinish = { viewModel.navigateTo(AppScreen.ACCESS_MENU) }
                                )
                                AppScreen.SETTINGS -> SettingsScreen(
                                    phoneNumber = state.phoneNumber,
                                    onSave = { viewModel.savePhoneNumber(it) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshDialerRole(this)
    }

    private fun requiredPermissions(): List<String> = buildList {
        add(Manifest.permission.CALL_PHONE)
        add(Manifest.permission.READ_PHONE_STATE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
