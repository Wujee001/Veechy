// ===========================================================================
// 项目设置脚本
// 
// 声明依赖仓库与 app 模块。
// Gradle 启动时读取，当前项目名为 WujeesAI。
// 
// 作者：      @Wujee
// 创建日期：  2026-11-15
// 版本：      1.1.0
// 
// 许可证：内部使用，未经许可不得传播。
// ===========================================================================

pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "WujeesAI"
include(":app")
