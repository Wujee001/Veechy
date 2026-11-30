/**
 * 桌面宠物服务模块
 *
 * 实现悬浮窗桌宠、互动气泡与前台通知。
 * 作为前台 Service 运行，接收 ACTION_STOP。
 * 戳一下会顺着当前对话生成 20~30 字短回复，显示在脑袋旁边的小气泡里。
 *
 * 作者：      @Wujee
 * 创建日期：  2026-11-23
 * 版本：      1.15.2
 *
 * 许可证：内部使用，未经许可不得传播。
 */

package com.lingxi.ai.pet

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.graphics.drawable.Icon
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.TypedValue
import android.view.Choreographer
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.LinearLayout
import androidx.core.app.ServiceCompat
import com.lingxi.ai.MainActivity
import com.lingxi.ai.R
import com.lingxi.ai.pet.chibi.VeechyView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt

/**
 * 桌面小 Veechy：约 1.2 cm 高的立绘小人。
 *
 * 人物由 VeechyView 以静态立绘差分呈现（呼吸/浮动/眨眼由代码补足），
 * 会跳、坐、躺、挥手；不左右走动。点她会先显示“打字中……”，再把按人设与
 * 当前时段生成的短消息显示在脑袋旁的小气泡里，同时并入当前对话。
 */
class PetService : Service() {

    companion object {
        const val ACTION_STOP = "com.lingxi.ai.pet.STOP"
    }

    private lateinit var wm: WindowManager
    private var root: LinearLayout? = null
    private lateinit var chibi: VeechyView
    private lateinit var params: WindowManager.LayoutParams

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var pokeJob: Job? = null

    // 拖动：收集每帧位移，只在 Choreographer 回调里更新一次 WindowManager，避免卡顿。
    private var pendingDx = 0f
    private var pendingDy = 0f
    private var layoutPending = false

    // 只有从立绘可见像素上按下才开始手势；透明区域直接放过。
    private var touchActive = false

    private fun mm(v: Float): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_MM, v, resources.displayMetrics
    ).toInt()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        ServiceCompat.startForeground(
            this,
            1,
            buildNotification(),
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            PetPrefs.setEnabled(this, false)
            stopSelf()
            return START_NOT_STICKY
        }

        if (!Settings.canDrawOverlays(this) || !PetPrefs.enabled(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (root == null) attach()
        return START_STICKY
    }

    override fun onDestroy() {
        // 戳一下的回复若还在生成，给 2 秒宽限，避免整条消息被取消丢弃
        val finishing = pokeJob
        if (finishing != null && finishing.isActive) {
            CoroutineScope(Dispatchers.Main.immediate).launch {
                withTimeoutOrNull(2000) { finishing.join() }
                scope.cancel()
            }
        } else {
            scope.cancel()
        }
        root?.let { runCatching { wm.removeView(it) } }
        root = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    // ------------------------------------------------------------ 悬浮窗

    private fun attach() {
        val metrics = resources.displayMetrics

        // 窗口只比人物略宽，避免一大块透明矩形把桌宠“顶”在离屏幕边缘很远的位置。
        chibi = VeechyView(this).apply {
            layoutParams = LinearLayout.LayoutParams(mm(20f), mm(19f))
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            clipChildren = false
            addView(chibi)
        }

        params = WindowManager.LayoutParams(
            mm(20f),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            val saved = PetPrefs.position(this@PetService)
            // 旧版窗口 40mm，最左/最右会离屏幕很远；一次性把靠边的位置吸附到真正边缘。
            val oldMax = metrics.widthPixels - mm(40f)
            x = when {
                saved == null -> maxX()
                saved.first <= mm(20f) -> minX()
                saved.first >= oldMax - mm(20f) -> maxX()
                else -> saved.first
            }
            y = saved?.second ?: (metrics.heightPixels / 3)
        }

        val gesture = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true

            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                react()
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                openApp()
                return true
            }

            override fun onLongPress(e: MotionEvent) {
                chibi.showBubble(PetMessages.longPress(this@PetService), 5000)
            }

            override fun onScroll(
                e1: MotionEvent?,
                e2: MotionEvent,
                distanceX: Float,
                distanceY: Float
            ): Boolean {
                pendingDx += distanceX
                pendingDy += distanceY
                scheduleLayout()
                return true
            }
        })

        container.setOnTouchListener { _, ev ->
            if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
                val localX = ev.x - chibi.left
                val localY = ev.y - chibi.top
                touchActive = chibi.hitTest(localX, localY)
                if (!touchActive) return@setOnTouchListener false
            }
            if (!touchActive) return@setOnTouchListener false

            when (ev.actionMasked) {
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    applyPendingLayout()
                    // 拖到屏幕左右边缘时让立绘真正贴边，而不是停在窗口内边距上。
                    if (ev.actionMasked == MotionEvent.ACTION_UP) snapToScreenEdge(ev.rawX)
                    root?.let { runCatching { wm.updateViewLayout(it, params) } }
                    PetPrefs.savePosition(this, params.x, params.y)
                    touchActive = false
                }
            }
            gesture.onTouchEvent(ev)
            true
        }

        runCatching { wm.addView(container, params) }
        root = container
        clamp()
        runCatching { wm.updateViewLayout(container, params) }
    }

    private fun scheduleLayout() {
        if (layoutPending) return
        layoutPending = true
        Choreographer.getInstance().postFrameCallback { applyPendingLayout() }
    }

    private fun applyPendingLayout() {
        layoutPending = false
        if (pendingDx == 0f && pendingDy == 0f) return
        params.x -= pendingDx.roundToInt()
        params.y -= pendingDy.roundToInt()
        pendingDx = 0f
        pendingDy = 0f
        clamp()
        root?.let { runCatching { wm.updateViewLayout(it, params) } }
    }

    /** 窗口比人物宽出的那部分：贴边时允许窗口部分伸到屏幕外。 */
    private fun sidePad(): Int {
        // 首帧还没绘制时用 10mm 估算人物宽度，避免 attach 阶段按 0 算出过大的内边距。
        val fig = chibi.figureWidth().roundToInt()
            .let { if (it > 0) it else mm(10f) }
            .coerceIn(1, mm(20f))
        return ((mm(20f) - fig) / 2f).roundToInt().coerceAtLeast(0)
    }

    private fun minX(): Int = -sidePad()

    private fun maxX(): Int {
        val m = resources.displayMetrics
        return (m.widthPixels - mm(20f) + sidePad()).coerceAtLeast(minX())
    }

    private fun clamp() {
        val m = resources.displayMetrics
        params.x = params.x.coerceIn(minX(), maxX())
        params.y = params.y.coerceIn(0, (m.heightPixels - mm(19f)).coerceAtLeast(0))
    }

    /** 手指拖到屏幕边缘时吸附，保证“最左/最右”就是人物贴着屏幕。 */
    private fun snapToScreenEdge(rawX: Float) {
        val edge = mm(4f)
        val w = resources.displayMetrics.widthPixels
        params.x = when {
            rawX <= edge -> minX()
            rawX >= w - edge -> maxX()
            else -> params.x
        }
    }

    private fun openApp() {
        runCatching {
            startActivity(
                Intent(this, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
            )
        }
    }

    // ------------------------------------------------------------ 互动

    private fun react() {
        chibi.poke()
        // 关闭“戳一下回一句”后只做互动动作，不显示任何回复，保持静默。
        if (!PetPrefs.messagesEnabled(this)) return
        pokeJob?.cancel()
        // 模型要等一会儿，先给个“打字中……”，返回后替换；失败则静默清掉。
        chibi.showTyping()
        pokeJob = scope.launch {
            val text = PetLineGenerator.generatePoke(this@PetService)
            // 被下一次戳取消后，旧任务不许清掉新任务的“打字中……”或回复。
            if (!isActive) return@launch
            if (text.isNotBlank()) {
                // 先落盘再展示：服务销毁打断时不丢这条回复
                PetOutbox.push(this@PetService, text)
                PetBus.emit()
                if (root != null) chibi.showBubble(text, 7000)
            } else {
                chibi.clearBubble()
            }
        }
    }

    // ------------------------------------------------------------ 通知

    private fun buildNotification(): Notification {
        val channelId = "vee_pet"
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(channelId, "桌面小 Veechy", NotificationManager.IMPORTANCE_LOW).apply {
                description = "桌宠与戳一戳互动"
                setShowBadge(false)
            }
        )

        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val close = PendingIntent.getService(
            this, 1,
            Intent(this, PetService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return Notification.Builder(this, channelId)
            .setContentTitle("Veechy 在桌面上")
            .setContentText("点她一下试试")
            .setSmallIcon(R.drawable.ic_pet_notify)
            .setContentIntent(open)
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, R.drawable.ic_pet_notify),
                    "关闭桌宠",
                    close
                ).build()
            )
            .setOngoing(true)
            .build()
    }
}
