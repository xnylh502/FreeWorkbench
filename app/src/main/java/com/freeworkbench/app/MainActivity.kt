package com.freeworkbench.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.freeworkbench.app.data.model.ThemeMode
import com.freeworkbench.app.ui.components.AppDrawerContent
import com.freeworkbench.app.ui.screens.ChannelRadarScreen
import com.freeworkbench.app.ui.screens.ChatScreen
import com.freeworkbench.app.ui.screens.ImageStudioScreen
import com.freeworkbench.app.ui.screens.SettingsSheet
import com.freeworkbench.app.ui.screens.VideoStudioScreen
import com.freeworkbench.app.ui.state.WorkbenchViewModel
import com.freeworkbench.app.ui.state.WorkspaceTab
import com.freeworkbench.app.ui.theme.FreeWorkbenchTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val viewModel: WorkbenchViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val state by viewModel.uiState.collectAsState()
            val systemDark = isSystemInDarkTheme()
            val useDark = when (state.settings.themeMode) {
                ThemeMode.SYSTEM -> systemDark
                ThemeMode.LIGHT -> false
                ThemeMode.DARK_CHARCOAL, ThemeMode.DARK_OLED -> true
            }

            LaunchedEffect(useDark) {
                enableEdgeToEdge(
                    statusBarStyle = if (useDark) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                    },
                    navigationBarStyle = if (useDark) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                    },
                )
            }

            FreeWorkbenchTheme(themeMode = state.settings.themeMode) {
                WorkbenchRoot(viewModel = viewModel)
            }
        }
    }
}

@Composable
private fun WorkbenchRoot(viewModel: WorkbenchViewModel) {
    val state by viewModel.uiState.collectAsState()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var showSettings by remember { mutableStateOf(false) }

    LaunchedEffect(state.toastMessage) {
        val msg = state.toastMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearToast()
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            AppDrawerContent(
                state = state,
                onSelectTab = { tab ->
                    viewModel.selectTab(tab)
                    scope.launch { drawerState.close() }
                },
                onNewChat = {
                    viewModel.newConversation()
                    scope.launch { drawerState.close() }
                },
                onSelectConversation = { id ->
                    viewModel.selectConversation(id)
                    scope.launch { drawerState.close() }
                },
                onDeleteConversation = { viewModel.deleteConversation(it) },
                onOpenSettings = {
                    scope.launch { drawerState.close() }
                    showSettings = true
                },
            )
        },
    ) {
        Scaffold(
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(bottom = innerPadding.calculateBottomPadding()),
            ) {
                val openDrawer: () -> Unit = { scope.launch { drawerState.open() } }

                when (state.activeTab) {
                    WorkspaceTab.CHAT -> ChatScreen(
                        state = state,
                        onOpenDrawer = openDrawer,
                        onNewChat = viewModel::newConversation,
                        onSendMessage = viewModel::sendChatMessage,
                        onStopGeneration = viewModel::stopChatGeneration,
                        onRegenerate = viewModel::regenerateAssistantMessage,
                        onPinChannel = viewModel::pinChatChannel,
                        onDiscover = { viewModel.discoverChannels(silent = false) },
                        onResetCooldowns = viewModel::resetAllCooldowns,
                        onSelectTab = viewModel::selectTab,
                        onCopyToast = viewModel::showToast,
                    )
                    WorkspaceTab.IMAGE -> ImageStudioScreen(
                        state = state,
                        onOpenDrawer = openDrawer,
                        onGenerate = viewModel::generateImage,
                        onStop = viewModel::stopImageGeneration,
                        onSave = viewModel::saveImageToGallery,
                        onDelete = viewModel::deleteImageItem,
                        onSendToVideo = viewModel::sendImageToVideoStudio,
                        onPinChannel = viewModel::pinImageChannel,
                        onDiscover = { viewModel.discoverChannels(silent = false) },
                        onToggleAutoTranslate = viewModel::toggleAutoTranslateMediaPrompts,
                        onCopyToast = viewModel::showToast,
                    )
                    WorkspaceTab.VIDEO -> VideoStudioScreen(
                        state = state,
                        onOpenDrawer = openDrawer,
                        onGenerate = viewModel::generateVideo,
                        onStop = viewModel::stopVideoGeneration,
                        onImportSourceUri = viewModel::importVideoSourceUri,
                        onClearSourceImage = viewModel::clearPendingVideoSourceImage,
                        onSave = viewModel::saveVideoToGallery,
                        onDelete = viewModel::deleteVideoItem,
                        onPinChannel = viewModel::pinVideoChannel,
                        onDiscover = { viewModel.discoverChannels(silent = false) },
                        onToggleAutoTranslate = viewModel::toggleAutoTranslateMediaPrompts,
                        onCopyToast = viewModel::showToast,
                    )
                    WorkspaceTab.RADAR -> ChannelRadarScreen(
                        state = state,
                        onOpenDrawer = openDrawer,
                        onDiscover = { viewModel.discoverChannels(silent = false) },
                        onResetAllCooldowns = viewModel::resetAllCooldowns,
                        onToggleChannel = viewModel::toggleChannelEnabled,
                        onResetChannelCooldown = viewModel::resetChannelCooldown,
                        onBoostChannel = viewModel::boostChannelPriority,
                        onAddCustomSource = viewModel::addCustomSource,
                        onRemoveCustomSource = viewModel::removeCustomSource,
                    )
                }
            }
        }
    }

    if (showSettings) {
        SettingsSheet(
            settings = state.settings,
            onUpdateTheme = viewModel::updateThemeMode,
            onUpdateStrategy = viewModel::updateRoutingStrategy,
            onToggleAutoTranslate = viewModel::toggleAutoTranslateMediaPrompts,
            onToggleHybridVideo = viewModel::toggleHybridVideoFallback,
            onToggleTinyModels = viewModel::toggleIncludeTinyModels,
            onUpdateSystemPrompt = viewModel::updateDefaultSystemPrompt,
            onExportBackup = viewModel::exportBackupToUri,
            onImportBackup = viewModel::importBackupFromUri,
            onDismiss = { showSettings = false },
        )
    }
}
