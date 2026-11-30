/**
 * 课表界面模块
 *
 * 支持截图导入与课程增删改查。
 * 调用 Timetable 解析与 MediaUtil 加载图片。
 *
 * 作者：      @Wujee
 * 创建日期：  2026-11-16
 * 版本：      1.11.6
 *
 * 许可证：内部使用，未经许可不得传播。
 */

@file:OptIn(ExperimentalMaterial3Api::class)

package com.lingxi.ai.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lingxi.ai.MainViewModel
import com.lingxi.ai.data.Course
import com.lingxi.ai.data.Timetable
import com.lingxi.ai.media.MediaUtil
import com.lingxi.ai.ui.theme.Blue
import com.lingxi.ai.ui.theme.Ink
import com.lingxi.ai.ui.theme.InkSoft
import com.lingxi.ai.ui.theme.Purple
import com.lingxi.ai.ui.theme.PurpleSoft

@Composable
fun TimetableScreen(vm: MainViewModel, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var imagePath by remember { mutableStateOf<String?>(null) }
    var rules by remember { mutableStateOf(vm.timetableRules) }
    var editing by remember { mutableStateOf<Course?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) imagePath = MediaUtil.saveFromUri(ctx, uri)?.absolutePath
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = { Text("课表", color = Ink) },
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

            SoftCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("在对话中启用课表", style = MaterialTheme.typography.bodyMedium, color = Ink)
                        Text(
                            "打开可让 TA 了解你的日程",
                            style = MaterialTheme.typography.labelSmall,
                            color = InkSoft
                        )
                    }
                    Switch(
                        checked = vm.timetableEnabled,
                        onCheckedChange = vm::updateTimetableEnabled,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = Purple
                        )
                    )
                }
                Spacer(Modifier.height(14.dp))
                Text("导入课表", style = MaterialTheme.typography.titleSmall, color = Ink)
                Spacer(Modifier.height(4.dp))
                Text(
                    "上传课表截图，再把学校作息写清楚（每节课时长、各节起止时间、大课间），模型会把节次换算成具体时间。",
                    style = MaterialTheme.typography.labelSmall,
                    color = InkSoft
                )

                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = rules,
                    onValueChange = {
                        rules = it
                        vm.updateTimetableRules(it)
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 90.dp, max = 220.dp),
                    minLines = 3,
                    maxLines = 8,
                    placeholder = {
                        Text(
                            "例如：每节课 45 分钟，第 1 节 08:00–08:45，第 2 节 08:50–09:35……",
                            style = MaterialTheme.typography.bodySmall
                        )
                    },
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Purple.copy(alpha = 0.55f),
                        unfocusedBorderColor = Color(0xFFEDEAF7),
                        focusedContainerColor = Color.White,
                        unfocusedContainerColor = Color(0xFFF8F7FD)
                    )
                )

                Spacer(Modifier.height(10.dp))

                imagePath?.let { path ->
                    val bmp = remember(path) { MediaUtil.loadScaled(path, 600) }
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(140.dp)
                                .clip(RoundedCornerShape(10.dp))
                        )
                        Spacer(Modifier.height(10.dp))
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { picker.launch("image/*") },
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Rounded.Image, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("选择截图", style = MaterialTheme.typography.labelSmall)
                    }
                    Button(
                        onClick = { vm.parseTimetable(imagePath) },
                        enabled = !vm.ttBusy,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Purple,
                            contentColor = Color.White
                        )
                    ) {
                        if (vm.ttBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = Color.White
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        Text("解析并保存", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
            SectionTitle("已保存", "${vm.courses.size} 节")

            if (vm.courses.isEmpty()) {
                SoftCard {
                    Text(
                        "还没有课表。导入后，我会在合适的时候提醒你上课。",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkSoft
                    )
                }
            } else {
                vm.courses.groupBy { it.weekday }.toSortedMap().forEach { (day, list) ->
                    Text(
                        Timetable.weekdayName(day),
                        style = MaterialTheme.typography.titleSmall,
                        color = Purple,
                        modifier = Modifier.padding(start = 4.dp, top = 6.dp, bottom = 4.dp)
                    )
                    SoftCard {
                        list.forEachIndexed { i, c ->
                            CourseRow(c) { editing = c }
                            if (i != list.lastIndex) {
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .height(0.5.dp)
                                        .background(Color(0xFFEDEAF7))
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }

                OutlinedButton(
                    onClick = { vm.clearTimetable() },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0x33E5484D))
                ) { Text("清空课表", color = Color(0xFFE5484D), style = MaterialTheme.typography.labelSmall) }
            }
        }
    }

    editing?.let { c ->
        CourseEditDialog(
            course = c,
            onDismiss = { editing = null },
            onSave = { updated ->
                vm.updateCourse(c, updated)
                editing = null
            },
            onDelete = {
                vm.deleteCourse(c)
                editing = null
            }
        )
    }
}

@Composable
private fun CourseRow(c: Course, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.width(84.dp)) {
            Text(
                c.start,
                style = MaterialTheme.typography.bodySmall,
                color = Ink
            )
            Text(c.end, style = MaterialTheme.typography.labelSmall, color = InkSoft)
        }
        Column(Modifier.weight(1f)) {
            Text(
                c.name,
                style = MaterialTheme.typography.bodyMedium,
                color = Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val sub = listOf(c.place, c.teacher, c.weeks).filter { it.isNotBlank() }.joinToString(" · ")
            if (sub.isNotBlank()) {
                Text(
                    sub,
                    style = MaterialTheme.typography.labelSmall,
                    color = InkSoft,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Badge("${c.weeks}".ifBlank { "每周" }, Blue)
    }
}

// ---------------------------------------------------------------- 编辑课程

@Composable
private fun CourseEditDialog(
    course: Course,
    onDismiss: () -> Unit,
    onSave: (Course) -> Unit,
    onDelete: () -> Unit
) {
    var weekday by remember(course) { mutableStateOf(course.weekday) }
    var name by remember(course) { mutableStateOf(course.name) }
    var start by remember(course) { mutableStateOf(course.start) }
    var end by remember(course) { mutableStateOf(course.end) }
    var place by remember(course) { mutableStateOf(course.place) }
    var teacher by remember(course) { mutableStateOf(course.teacher) }
    var weeks by remember(course) { mutableStateOf(course.weeks) }
    var confirmDelete by remember { mutableStateOf(false) }

    val timeOk = Regex("^\\d{1,2}:\\d{2}$").matches(start.trim()) &&
        Regex("^\\d{1,2}:\\d{2}$").matches(end.trim()) &&
        Timetable.toMin(end) > Timetable.toMin(start)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("修改课程") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("星期", style = MaterialTheme.typography.labelSmall, color = InkSoft)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (d in 1..7) {
                        val on = weekday == d
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (on) Purple else Color(0xFFF3F1FB))
                                .clickable { weekday = d }
                                .padding(horizontal = 7.dp, vertical = 6.dp)
                        ) {
                            Text(
                                Timetable.weekdayName(d).removePrefix("周"),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (on) Color.White else InkSoft
                            )
                        }
                    }
                }

                EditField("课程名称", name) { name = it }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) { EditField("开始", start) { start = it } }
                    Box(Modifier.weight(1f)) { EditField("结束", end) { end = it } }
                }
                if (!timeOk) {
                    Text(
                        "时间格式用 08:00，结束要晚于开始",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFE5484D)
                    )
                    Spacer(Modifier.height(6.dp))
                }
                EditField("地点", place) { place = it }
                EditField("教师", teacher) { teacher = it }
                EditField("周次", weeks) { weeks = it }

                if (confirmDelete) {
                    Text(
                        "删除这节课？",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFE5484D),
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && timeOk,
                onClick = {
                    onSave(
                        course.copy(
                            weekday = weekday,
                            name = name.trim(),
                            start = start.trim(),
                            end = end.trim(),
                            place = place.trim(),
                            teacher = teacher.trim(),
                            weeks = weeks.trim()
                        )
                    )
                }
            ) { Text("保存", color = if (name.isNotBlank() && timeOk) Purple else InkSoft) }
        },
        dismissButton = {
            Row {
                TextButton({ if (confirmDelete) onDelete() else confirmDelete = true }) {
                    Text(if (confirmDelete) "确认删除" else "删除", color = Color(0xFFE5484D))
                }
                TextButton(onDismiss) { Text("取消", color = InkSoft) }
            }
        }
    )
}

@Composable
private fun EditField(label: String, value: String, onChange: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = InkSoft)
        OutlinedTextField(
            value = value,
            onValueChange = onChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            textStyle = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
            shape = RoundedCornerShape(10.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Purple.copy(alpha = 0.55f),
                unfocusedBorderColor = Color(0xFFEDEAF7),
                focusedContainerColor = Color.White,
                unfocusedContainerColor = Color(0xFFF8F7FD)
            )
        )
    }
}
