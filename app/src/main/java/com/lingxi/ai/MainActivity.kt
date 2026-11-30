/**
 * 应用入口模块
 *
 * 承载 Compose 界面并设置沉浸式窗口。
 * 作为 Android 启动 Activity，加载 LingXiTheme 与根组件 App。
 *
 * 作者：      @Wujee
 * 创建日期：  2026-11-15
 * 版本：      1.9.0
 *
 * 许可证：内部使用，未经许可不得传播。
 */

package com.lingxi.ai

import android.os.Bundle
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import com.lingxi.ai.log.MlnLog
import com.lingxi.ai.ui.App
import com.lingxi.ai.ui.theme.LingXiTheme

class MainActivity : FragmentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MlnLog.init(applicationContext)
        MlnLog.i("App", "Veechy 启动 ${BuildConfig.VERSION_NAME}")
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContent {
            LingXiTheme {
                App()
            }
        }
    }
}
