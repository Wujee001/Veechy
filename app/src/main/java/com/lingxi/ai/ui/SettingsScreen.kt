/**
 * 设置界面模块
 *
 * 提供对话、朗读、课表、桌宠、数据迁移与关于设置。
 * 关于卡片底部将展示运行日志小窗。
 *
 * 作者：      @Wujee
 * 创建日期：  2026-11-15
 * 版本：      1.15.5
 *
 * 许可证：内部使用，未经许可不得传播。
 */

@file:OptIn(ExperimentalMaterial3Api::class)

package com.lingxi.ai.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.lingxi.ai.BuildConfig
import com.lingxi.ai.MainViewModel
import com.lingxi.ai.log.MlnLog
import com.lingxi.ai.pet.PetPrefs
import com.lingxi.ai.pet.PetService
import com.lingxi.ai.data.AppBackup
import com.lingxi.ai.data.Provider
import com.lingxi.ai.ui.theme.Blue
import com.lingxi.ai.ui.theme.Ink
import com.lingxi.ai.ui.theme.InkSoft
import com.lingxi.ai.ui.theme.LineSoft
import com.lingxi.ai.ui.theme.Purple
import com.lingxi.ai.ui.theme.PurpleSoft
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal val Presets = listOf(
    "七牛云" to "https://api.qnaigc.com",
    "千问兼容" to "https://maas.qianwenaiapi.com/compatible-mode/v1",
    "DeepSeek" to "https://api.deepseek.com",
    "OpenAI" to "https://api.openai.com"
)

@Composable
fun SettingsScreen(
    vm: MainViewModel,
    onBack: () -> Unit,
    onOpenKnowledge: () -> Unit = {},
    onOpenTimetable: () -> Unit = {},
    onOpenProviders: () -> Unit = {}
) {
    var showReset by remember { mutableStateOf(false) }
    val context = LocalContext.current
    var logLines by remember { mutableStateOf<List<String>>(emptyList()) }
    val logScroll = rememberScrollState()

    LaunchedEffect(Unit) {
        logLines = withContext(Dispatchers.IO) { MlnLog.readRecent(context.applicationContext) }
    }
    LaunchedEffect(logLines) {
        logScroll.scrollTo(logScroll.maxValue)
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = { Text("设置", color = Ink) },
                navigationIcon = {
                    IconButton(onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回", tint = Ink)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
            )
        }
    ) { inner ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(inner)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp)
                .padding(bottom = 32.dp)
        ) {

            Spacer(Modifier.height(20.dp))
            SectionTitle("对话")
            SoftCard {
                Text("系统提示词", style = MaterialTheme.typography.bodySmall, color = InkSoft)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = vm.systemPrompt,
                    onValueChange = vm::updateSystemPrompt,
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    maxLines = 5,
                    shape = RoundedCornerShape(12.dp),
                    colors = fieldColors()
                )

                Spacer(Modifier.height(14.dp))
                SliderRow(
                    label = "温度",
                    value = vm.temperature.toDouble(),
                    range = 0.0..1.5,
                    steps = 14,
                    display = String.format("%.1f", vm.temperature)
                ) { vm.updateTemperature(it.toFloat()) }

                SliderRow(
                    label = "携带历史轮数",
                    value = vm.contextTurns.toDouble(),
                    range = 0.0..30.0,
                    steps = 29,
                    display = "${vm.contextTurns} 轮"
                ) { vm.updateContextTurns(it.roundToInt()) }
            }

            Spacer(Modifier.height(20.dp))
            SectionTitle("朗读")
            SoftCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("自动朗读回复", style = MaterialTheme.typography.bodyMedium, color = Ink)
                        Text(
                            "语音 / 视觉对话中总是朗读",
                            style = MaterialTheme.typography.labelSmall,
                            color = InkSoft
                        )
                    }
                    Switch(
                        checked = vm.autoSpeak,
                        onCheckedChange = vm::updateAutoSpeak,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = Purple
                        )
                    )
                }
                Spacer(Modifier.height(10.dp))
                SliderRow(
                    label = "语速",
                    value = vm.tts.rate.toDouble(),
                    range = 0.6..1.8,
                    steps = 11,
                    display = String.format("%.1fx", vm.tts.rate)
                ) { vm.updateSpeechRate(it.toFloat()) }

            }

            Spacer(Modifier.height(20.dp))
            SectionTitle("课表")
            SoftCard {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onOpenTimetable)
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.CalendarMonth, null, tint = Purple, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("上课时间", style = MaterialTheme.typography.bodyMedium, color = Ink)
                        Text(
                            if (vm.courses.isEmpty()) "导入课表，聊天时按时间提醒"
                            else "${vm.courses.size} 节课 · 已按时间生效",
                            style = MaterialTheme.typography.labelSmall,
                            color = InkSoft
                        )
                    }
                    Icon(Icons.Rounded.ChevronRight, null, tint = InkSoft, modifier = Modifier.size(20.dp))
                }
            }

            Spacer(Modifier.height(20.dp))
            SectionTitle("知识库")
            SoftCard {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onOpenKnowledge)
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.MenuBook, null, tint = Purple, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("管理知识库", style = MaterialTheme.typography.bodyMedium, color = Ink)
                        Text(
                            "${vm.kbDocs.size} 份资料 · 长期保存在本机",
                            style = MaterialTheme.typography.labelSmall,
                            color = InkSoft
                        )
                    }
                    Icon(Icons.Rounded.ChevronRight, null, tint = InkSoft, modifier = Modifier.size(20.dp))
                }
            }

            Spacer(Modifier.height(20.dp))
            SectionTitle("天气")
            SoftCard {
                val (locOk, askLoc) = rememberPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                var pendingWeather by remember { mutableStateOf(false) }

                LaunchedEffect(locOk) {
                    if (locOk && pendingWeather) {
                        vm.updateWeatherEnabled(true)
                        pendingWeather = false
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("天气", style = MaterialTheme.typography.bodyMedium, color = Ink)
                        Text(
                            "按定位查实时气温与降水，Open-Meteo免密钥",
                            style = MaterialTheme.typography.labelSmall,
                            color = InkSoft
                        )
                    }
                    Switch(
                        checked = vm.weatherEnabled,
                        onCheckedChange = { on ->
                            when {
                                !on -> vm.updateWeatherEnabled(false)
                                locOk -> vm.updateWeatherEnabled(true)
                                else -> {
                                    pendingWeather = true
                                    askLoc()
                                }
                            }
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = Purple
                        )
                    )
                }

                if (vm.weatherEnabled) {
                    Text(
                        "状态：" + vm.weatherStatus,
                        style = MaterialTheme.typography.labelSmall,
                        color = InkSoft,
                        modifier = Modifier.padding(start = 2.dp, top = 4.dp)
                    )
                }

            }

            Spacer(Modifier.height(20.dp))
            SectionTitle("夜间模式")
            SoftCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("夜间模式", style = MaterialTheme.typography.bodyMedium, color = Ink)
                        Text(
                            "仅整体调暗",
                            style = MaterialTheme.typography.labelSmall,
                            color = InkSoft
                        )
                    }
                    Switch(
                        checked = vm.nightMode,
                        onCheckedChange = vm::updateNightMode,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = Purple
                        )
                    )
                }
            }

            Spacer(Modifier.height(20.dp))
            SectionTitle("桌面小 Veechy")
            SoftCard {
                val ctx = LocalContext.current
                var petOn by remember { mutableStateOf(PetPrefs.enabled(ctx)) }
                var petMsg by remember { mutableStateOf(PetPrefs.messagesEnabled(ctx)) }

                val notifyLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) {}

                val overlayLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.StartActivityForResult()
                ) {
                    if (Settings.canDrawOverlays(ctx)) {
                        PetPrefs.setEnabled(ctx, true)
                        petOn = true
                        startPet(ctx)
                        askNotify(ctx, notifyLauncher::launch)
                    } else {
                        petOn = false
                        vm.say("没有「显示在其他应用上层」权限，桌宠无法出现")
                    }
                }

                fun enablePet() {
                    PetPrefs.setEnabled(ctx, true)
                    petOn = true
                    startPet(ctx)
                    askNotify(ctx, notifyLauncher::launch)
                }

                // 部分系统在授予悬浮窗权限时会重启 App：回到设置页后补上启动
                LaunchedEffect(Unit) {
                    if (PetPrefs.takePending(ctx) && Settings.canDrawOverlays(ctx)) {
                        enablePet()
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("放在桌面上", style = MaterialTheme.typography.bodyMedium, color = Ink)
                        Text(
                            "1.2 cm 立绘小人，会跳会躺会挥手，点一下回你一句",
                            style = MaterialTheme.typography.labelSmall,
                            color = InkSoft
                        )
                    }
                    Switch(
                        checked = petOn,
                        onCheckedChange = { on ->
                            if (on) {
                                if (Settings.canDrawOverlays(ctx)) enablePet()
                                else runCatching {
                                    PetPrefs.markPending(ctx)
                                    overlayLauncher.launch(
                                        Intent(
                                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                            Uri.parse("package:${ctx.packageName}")
                                        )
                                    )
                                }.onFailure {
                                    vm.say("请在系统设置里允许「显示在其他应用上层」")
                                }
                            } else {
                                PetPrefs.setEnabled(ctx, false)
                                petOn = false
                                runCatching { ctx.stopService(Intent(ctx, PetService::class.java)) }
                            }
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = Purple
                        )
                    )
                }

                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("戳一下回一句", style = MaterialTheme.typography.bodyMedium, color = Ink)
                        Text(
                            "戳她时顺当前会话回 20~30 字，走模型、会耗少量 token；关闭后静默",
                            style = MaterialTheme.typography.labelSmall,
                            color = InkSoft
                        )
                    }
                    Switch(
                        checked = petMsg,
                        onCheckedChange = { on ->
                            PetPrefs.setMessagesEnabled(ctx, on)
                            petMsg = on
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = Purple
                        )
                    )
                }

                if (petOn) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "小提示：点一下会回应，双击打开 App，拖动可换位置。部分系统需再允许「后台弹出界面 / 自启动」，否则清理后台后桌宠会消失。",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkSoft
                    )
                }
            }

            Spacer(Modifier.height(20.dp))
            SectionTitle("API 供应商")
            SoftCard {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onOpenProviders)
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Key, null, tint = Purple, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("供应商与模型", style = MaterialTheme.typography.bodyMedium, color = Ink)
                        Text(
                            "${vm.providers.size} 个供应商 · ${vm.activeModelLabel}",
                            style = MaterialTheme.typography.labelSmall,
                            color = InkSoft,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(Icons.Rounded.ChevronRight, null, tint = InkSoft, modifier = Modifier.size(20.dp))
                }
            }

            Spacer(Modifier.height(20.dp))
            SectionTitle("反馈")
            SoftCard {
                Text(
                    "如有反馈和建议可以邮箱发送至 001@jmu.edu.cn",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkSoft
                )
            }

            Spacer(Modifier.height(20.dp))
            SectionTitle("数据迁移")
            SoftCard {
                val scope = rememberCoroutineScope()
                var busy by remember { mutableStateOf(false) }
                var showImportConfirm by remember { mutableStateOf(false) }
                var showRestart by remember { mutableStateOf(false) }

                val exportLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.CreateDocument("application/zip")
                ) { uri ->
                    if (uri == null || busy) return@rememberLauncherForActivityResult
                    busy = true
                    scope.launch {
                        val r = withContext(Dispatchers.IO) {
                            runCatching { AppBackup.export(context, uri) }
                        }
                        busy = false
                        val ok = r.getOrNull()
                        if (ok != null && ok.files > 0) {
                            vm.say("已导出 ${ok.files} 个文件 · ${AppBackup.readable(ok.bytes)}")
                        } else {
                            vm.say("导出失败，换个保存位置再试一次")
                        }
                    }
                }

                val importLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.OpenDocument()
                ) { uri ->
                    if (uri == null || busy) return@rememberLauncherForActivityResult
                    busy = true
                    scope.launch {
                        val r = withContext(Dispatchers.IO) {
                            runCatching { AppBackup.import(context, uri) }
                        }
                        busy = false
                        val ok = r.getOrNull()
                        if (ok != null && ok.files > 0) {
                            showRestart = true
                        } else {
                            vm.say("导入失败，这个文件可能不是 Veechy 导出的 zip")
                        }
                    }
                }

                Text(
                    "换包名、换手机时把数据搬走。zip 里是设置、对话、手帐、知识库与图片；导入会覆盖本机，覆盖前先把现有数据复制一份到 _prev_data 兜底。",
                    style = MaterialTheme.typography.labelSmall,
                    color = InkSoft
                )
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        onClick = { runCatching { exportLauncher.launch("veechy-backup.zip") } },
                        enabled = !busy
                    ) { Text("导出数据") }
                    Spacer(Modifier.width(10.dp))
                    OutlinedButton(
                        onClick = { showImportConfirm = true },
                        enabled = !busy
                    ) { Text("导入数据") }
                }
                if (busy) {
                    Spacer(Modifier.height(8.dp))
                    Text("正在处理，别退出…", style = MaterialTheme.typography.labelSmall, color = Purple)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "zip 里有 API Key，别发给别人。",
                    style = MaterialTheme.typography.labelSmall,
                    color = InkSoft
                )

                if (showImportConfirm) {
                    AlertDialog(
                        onDismissRequest = { showImportConfirm = false },
                        title = { Text("导入数据") },
                        text = {
                            Text(
                                "会用 zip 里的内容覆盖这台手机上的设置、对话、手帐、知识库与图片。\n\n" +
                                    "_prev_data 只是本机的临时副本，回不去就算没了。确认导入？"
                            )
                        },
                        confirmButton = {
                            TextButton({
                                showImportConfirm = false
                                runCatching {
                                    importLauncher.launch(
                                        arrayOf(
                                            "application/zip",
                                            "application/x-zip-compressed",
                                            "application/octet-stream"
                                        )
                                    )
                                }
                            }) { Text("导入") }
                        },
                        dismissButton = { TextButton({ showImportConfirm = false }) { Text("取消") } }
                    )
                }

                if (showRestart) {
                    AlertDialog(
                        onDismissRequest = {},
                        title = { Text("导入完成") },
                        text = { Text("数据已写入，要重启 App 才会读到新的设置和对话。") },
                        confirmButton = {
                            TextButton({ AppBackup.restartSelf(context) }) { Text("立即重启") }
                        },
                        dismissButton = {
                            TextButton({ showRestart = false }) { Text("稍后手动重启") }
                        }
                    )
                }
            }

            Spacer(Modifier.height(20.dp))
            SectionTitle("关于")
            SoftCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GradientDot(28)
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("Veechy ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleSmall, color = Ink)
                        Text(
                            "本地运行 · API Key 只存在本机",
                            style = MaterialTheme.typography.labelSmall,
                            color = InkSoft
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    "朗读使用系统自带的 TTS 引擎；用户填写的资料都只保存在本机，API Key 不会上传到任何第三方。",
                    style = MaterialTheme.typography.labelSmall,
                    color = InkSoft
                )
                Spacer(Modifier.height(10.dp))
                Text("运行日志（最近）", style = MaterialTheme.typography.labelSmall, color = InkSoft)
                Spacer(Modifier.height(6.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(88.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFFF1EEF9))
                        .verticalScroll(logScroll)
                        .padding(8.dp)
                ) {
                    if (logLines.isEmpty()) {
                        Text("暂无日志", style = MaterialTheme.typography.labelSmall, color = InkSoft)
                    } else {
                        Text(
                            logLines.joinToString("\n"),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            lineHeight = 17.sp,
                            color = InkSoft
                        )
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    "重新填写资料",
                    style = MaterialTheme.typography.labelSmall,
                    color = InkSoft.copy(alpha = 0.75f),
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { showReset = true }
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                )
            }
        }
    }

    if (showReset) {
        ResetProfileDialog(vm = vm, onDismiss = { showReset = false })
    }

}

// ---------------------------------------------------------------- 供应商卡片

@Composable
internal fun FieldLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = InkSoft,
        modifier = Modifier.padding(bottom = 4.dp, start = 2.dp)
    )
}

@Composable
private fun SliderRow(
    label: String,
    value: Double,
    range: ClosedFloatingPointRange<Double>,
    steps: Int,
    display: String,
    onChange: (Double) -> Unit
) {
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = Ink, modifier = Modifier.weight(1f))
            Text(display, style = MaterialTheme.typography.labelSmall, color = Purple)
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { onChange(it.toDouble()) },
            valueRange = range.start.toFloat()..range.endInclusive.toFloat(),
            steps = steps,
            colors = SliderDefaults.colors(
                thumbColor = Purple,
                activeTrackColor = Purple,
                inactiveTrackColor = LineSoft
            )
        )
    }
}

@Composable
private fun ResetProfileDialog(vm: MainViewModel, onDismiss: () -> Unit) {
    var step by remember { mutableStateOf(1) }
    val count = vm.conversations.size

    if (step == 1) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("重新填写资料") },
            text = {
                Text(
                    "更改性别会清空所有对话记录，且无法恢复。\n\n" +
                        "课表、知识库、API 供应商不受影响。\n\n" +
                        "当前共 $count 个会话。"
                )
            },
            confirmButton = { TextButton({ step = 2 }) { Text("继续") } },
            dismissButton = { TextButton(onDismiss) { Text("取消") } }
        )
    } else {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("再确认一次") },
            text = { Text("$count 个会话将被永久删除，无法找回。确认继续？") },
            confirmButton = {
                TextButton({
                    vm.resetProfile()
                    onDismiss()
                }) { Text("清空并继续", color = Color(0xFFE5484D)) }
            },
            dismissButton = { TextButton(onDismiss) { Text("取消") } }
        )
    }
}

@Composable
internal fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Purple.copy(alpha = 0.55f),
    unfocusedBorderColor = LineSoft,
    focusedContainerColor = Color(0xFFFBFAFF),
    unfocusedContainerColor = Color(0xFFF8F7FD),
    focusedTextColor = Ink,
    unfocusedTextColor = Ink,
    cursorColor = Purple
)


private fun startPet(ctx: android.content.Context) {
    runCatching {
        ContextCompat.startForegroundService(ctx, Intent(ctx, PetService::class.java))
    }
}

private fun askNotify(ctx: android.content.Context, launch: (String) -> Unit) {
    if (Build.VERSION.SDK_INT >= 33 &&
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) !=
        PackageManager.PERMISSION_GRANTED
    ) {
        launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}
