/**
 * 应用根组件模块
 *
 * 提供底部导航与页面路由分发。
 * 根据 Screen 状态切换聊天、设置、知识库等页面。
 *
 * 作者：      @Wujee
 * 创建日期：  2026-11-15
 * 版本：      1.15.4
 *
 * 许可证：内部使用，未经许可不得传播。
 */

package com.lingxi.ai.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lingxi.ai.MainViewModel
import com.lingxi.ai.pet.PetBus
import com.lingxi.ai.ui.theme.GradientBackground
import com.lingxi.ai.ui.theme.InkSoft
import com.lingxi.ai.ui.theme.Purple
import com.lingxi.ai.ui.theme.PurpleSoft

private enum class Screen { MAIN, SETTINGS, KNOWLEDGE, TIMETABLE, PROVIDERS }

@Composable
fun App(vm: MainViewModel = viewModel()) {
    var tab by remember { mutableStateOf(1) }
    var screen by remember { mutableStateOf(Screen.MAIN) }
    val snackbar = remember { SnackbarHostState() }

    // 键盘弹出时隐藏底部导航，给输入框腾空间
    val imeBottom = WindowInsets.ime.getBottom(LocalDensity.current)
    val keyboardOpen = imeBottom > 0

    LaunchedEffect(vm.status) {
        val s = vm.status
        if (s != null) {
            snackbar.showSnackbar(s)
            vm.consumeStatus()
        }
    }

    // 桌宠留言：回到前台、或桌宠刚说完话时并入当前对话
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.drainPetMessages() }
    DisposableEffect(vm) {
        val listener = { vm.drainPetMessages() }
        PetBus.register(listener)
        onDispose { PetBus.unregister(listener) }
    }

    // 重新填写完成后回到主界面，不留在设置页
    LaunchedEffect(vm.onboarded) {
        if (vm.onboarded) screen = Screen.MAIN
    }

    val dim = if (vm.nightMode) 0.35f else 0f

    GradientBackground {
        Box(
            Modifier
                .fillMaxSize()
                .drawWithContent {
                    drawContent()
                    if (dim > 0f) drawRect(Color.Black.copy(alpha = dim))
                }
        ) {
        if (!vm.onboarded) {
            OnboardingScreen(vm)
        } else {
        when (screen) {
            Screen.MAIN -> Scaffold(
                modifier = Modifier.imePadding(),
                containerColor = Color.Transparent,
                bottomBar = {
                    if (!keyboardOpen) AppBottomBar(tab) { tab = it }
                }
            ) { inner ->
                Box(Modifier.fillMaxSize().padding(inner)) {
                    when (tab) {
                        0 -> JournalScreen(vm)
                        1 -> ChatScreen(vm, onOpenSettings = { screen = Screen.SETTINGS })
                        else -> VideoScreen(vm, onOpenSettings = { screen = Screen.SETTINGS })
                    }
                }
            }

            Screen.SETTINGS -> SwipeBackContainer(onBack = { screen = Screen.MAIN }) {
                SettingsScreen(
                    vm = vm,
                    onBack = { screen = Screen.MAIN },
                    onOpenKnowledge = { screen = Screen.KNOWLEDGE },
                    onOpenTimetable = { screen = Screen.TIMETABLE },
                    onOpenProviders = { screen = Screen.PROVIDERS }
                )
            }

            Screen.KNOWLEDGE -> SwipeBackContainer(onBack = { screen = Screen.SETTINGS }) {
                KnowledgeScreen(vm = vm, onBack = { screen = Screen.SETTINGS })
            }

            Screen.TIMETABLE -> SwipeBackContainer(onBack = { screen = Screen.SETTINGS }) {
                TimetableScreen(vm = vm, onBack = { screen = Screen.SETTINGS })
            }

            Screen.PROVIDERS -> SwipeBackContainer(onBack = { screen = Screen.SETTINGS }) {
                ProvidersScreen(vm = vm, onBack = { screen = Screen.SETTINGS })
            }
        }

            // 全局提示：任何页面都能看到失败原因
            SnackbarHost(
                hostState = snackbar,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 16.dp, vertical = 96.dp)
            )
        }

            // 老用户一次性名字弹窗：保存或跳过后都不再出现
            if (vm.showNamePrompt) NamePromptDialog(vm)
        }
    }
}

@Composable
private fun NamePromptDialog(vm: MainViewModel) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { vm.saveUserName("") },
        title = { Text("怎么称呼你？") },
        text = {
            Column {
                Text(
                    "告诉我你的名字或昵称，以后就不会把 Veechy 当成你了。只保存在本机。",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkSoft
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("例如：Wujee", style = MaterialTheme.typography.bodySmall) }
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { vm.saveUserName(name) }) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = { vm.saveUserName("") }) { Text("以后再说") }
        }
    )
}

@Composable
private fun AppBottomBar(selected: Int, onSelect: (Int) -> Unit) {
    val items = listOf(
        "手帐" to Icons.Rounded.MenuBook,
        "对话" to Icons.Rounded.ChatBubbleOutline,
        "视觉" to Icons.Rounded.Videocam
    )
    NavigationBar(
        containerColor = Color.White.copy(alpha = 0.82f),
        tonalElevation = 0.dp
    ) {
        items.forEachIndexed { index, item ->
            NavigationBarItem(
                selected = selected == index,
                onClick = { onSelect(index) },
                icon = { Icon(item.second, item.first) },
                label = { Text(item.first, style = MaterialTheme.typography.labelSmall) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = Purple,
                    selectedTextColor = Purple,
                    indicatorColor = PurpleSoft,
                    unselectedIconColor = InkSoft.copy(alpha = 0.75f),
                    unselectedTextColor = InkSoft.copy(alpha = 0.75f)
                )
            )
        }
    }
}
