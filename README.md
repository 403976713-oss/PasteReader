# 粘贴朗读（PasteReader）

> **AI 制作声明**：本项目由 AI 独立设计、编写并构建，代码开源免费，供个人学习与使用。
> **适用系统**：小米澎湃 OS 4（HyperOS 4），依赖系统自带中文文字转语音引擎。

一个极简的「粘贴文字 → 语音读出来」安卓小工具。直接调用系统已有的中文 TTS 引擎，**无需下载语音模型、无需联网、无广告、无第三方依赖**，安装包仅约 18 KB。

## 功能

- 打开即自动预填剪贴板文字；点「粘贴」可一键读取剪贴板并自动开始朗读（可关闭）
- 下方「正在朗读」一行实时显示当前朗读的句子，输入框内对应句子同步浅蓝高亮
- 语速 0.5x – 2.0x 可调，支持「朗读 / 暂停·继续 / 停止 / 粘贴 / 清空」
- 暂停后再次点「继续」从当前句接着读，不会从头开始；「停止」则回到开头
- 长文本自动按标点分句，采用**串行单段播放**（引擎队列里永远只有当前一句），停止/切换内容可立即中断，避免被引擎截断或旧队列继续吐字
- 活动为 `singleTask` 单实例，TTS 客户端与播放状态为进程级单例，不会出现多份朗读互相打架
- 自动选择系统内可用的离线中文声音（`zh`）

## 运行环境

- **小米澎湃 OS 4（HyperOS 4）** 已实测可用，使用系统默认引擎 `com.xiaomi.mibrain.speech`（小爱语音引擎）
- 系统设置中需保持 TTS 引擎可用：`设置 → 无障碍 → 视觉 → 文字转语音输出`
- 其他安卓 7.0+ 设备只要装有可用的中文 TTS 引擎也可运行，但本项目主要针对澎湃 OS 4 适配
- `targetSdk 33`，已在 Manifest 中声明 `<queries>` 的 `android.intent.action.TTS_SERVICE`，以满足 Android 11+ 的包可见性要求

### 已知限制

系统 TTS 引擎不提供字级时间戳（`onWordBoundary`），也不支持原生暂停，因此朗读进度跟随与暂停续读均为**句 / 段级**：无法做到逐字光标跟随，继续朗读时可能重复当前句已读的部分（不会从头开始，也不会漏句）。

## 安装

到 [Releases](../../releases) 下载最新 `PasteReader-x.x.apk` 安装即可。小米手机首次安装需允许「安装未知应用」。

## 从源码构建

纯 Java 原生工程，零第三方库：JDK 17 + Gradle 8.7 + Android Gradle Plugin 8.5.2 + compileSdk 34 + minSdk 24。

```bash
# 在项目根目录创建 local.properties，写入本机 Android SDK 路径
# sdk.dir=C:/path/to/Android/Sdk
gradle assembleRelease
```

生成的未签名 APK 位于 `app/build/outputs/apk/release/app-release-unsigned.apk`，可用 `zipalign` + `apksigner` 自行签名。仓库不包含签名密钥。

## 许可

MIT License。由 AI 生成，不附带任何担保；如使用系统语音服务，请同时遵守相应系统引擎的服务条款。
