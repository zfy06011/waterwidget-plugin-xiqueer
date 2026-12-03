# WaterWidget 喜鹊儿插件

独立 Android 插件，提供课表、考试、成绩等个人校园信息页面，支持在 WaterWidget 中导入。

当前版本 2.0.5。公开版需要在本地配置获授权的协议参数才能使用需要认证的功能。

## 本地构建

需要 JDK 21、Android SDK Platform 36 和 Build Tools 36.0.0。设置本机的 `ANDROID_HOME`，或通过 Android Studio 配置 SDK 路径。

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug
```

macOS / Linux 可运行 `./gradlew :app:testDebugUnitTest :app:assembleDebug`。

调试 APK 输出到 `app/build/outputs/apk/debug/app-debug.apk`。可以单独安装查看插件界面，或在 WaterWidget 插件页导入。覆盖安装需要使用与设备上已安装版本相同的签名证书。

## 本地服务配置

可在构建环境提供获授权的 `XQ_ENVELOPE_KEY`、`XQ_RESPONSE_KEY`、`XQ_RESPONSE_IV` 和 `XQ_ENCRYPTED_SECRET`。响应密钥与 IV 各需 16 个 UTF-8 字节。配置好的值会编进本机 APK，分享 APK 前请先移除私有配置。

在 `app/src/main/assets/schools.json` 放入自己获授权使用的学校列表 JSON，以启用本地学校选择。支持从 `schools.example.json` 查看结构。示例条目用于演示数据格式。

发布构建可通过环境变量 `XQ_KEYSTORE`、`XQ_KEYSTORE_PASSWORD`、`XQ_KEY_ALIAS` 和 `XQ_KEY_PASSWORD` 提供本机签名配置。

## 许可证

源码采用 MIT 许可证。详见 [LICENSE](LICENSE)。

## 隐私与测试

公开版不包含学校数据快照、个人响应样本、协议密钥或签名材料。签到解析和课表周次回归使用合成数据；在线登录与真实账号流程需自行配置并单独验证。源码为独立 Android 插件，不是 Runtime V2 .wplug。
