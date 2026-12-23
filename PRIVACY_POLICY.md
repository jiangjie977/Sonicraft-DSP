# Sonicraft 隐私政策 / Sonicraft Privacy Policy

**语言 / Language：** [简体中文](#zh) ｜ [English](#en)

<a id="zh"></a>

# Sonicraft 隐私政策

**生效日期**：2026-12-20
**版本**：v2
**开发者**：jiangjie（个人开发者）
**联系方式**：GitHub Issues（https://github.com/jiangjie977/Sonicraft-DSP/issues）

> 本政策适用于 Android 应用「Sonicraft」（包名 `com.jiangjie.Sonicraft`）。
> 我们把它写得尽量短：**这个应用不收集、不上传你的任何信息；只有在你检查更新/下载更新包时才会访问公开网络**。

---

## 一、我们不收集什么

以下内容**一项都没有**收集：

- 个人身份信息（姓名、手机号、邮箱、身份证、地址）
- 设备标识符（IMEI、IMSI、Android ID、OAID、MAC、序列号）
- 位置信息（GPS、基站、WiFi 定位）
- 通讯录、短信、通话记录、相册、日历
- 应用安装列表（仅在你主动打开「接管清单」时于本机读取并展示，不上传）
- 使用行为、崩溃统计、页面埋点

**本应用不含任何第三方 SDK**（无统计、无广告、无推送、无社交分享、无崩溃上报）。

## 二、音频是怎么处理的

这是本应用唯一涉及"敏感数据"的功能，说明如下：

1. **处理对象**：通过系统内录接口（AudioPlaybackCapture / 特权 LOOP_BACK）获取的
   **本机正在播放的音频**，用途是实时加音效后送回本机播放设备。
2. **不涉及麦克风通话录音**：默认不采集麦克风环境声；仅在早期调试版本中存在过麦克风
   测量功能，正式版不含。
3. **处理位置**：全部在本机内存与本机 DSP 引擎中完成。
4. **是否上传**：**不上传**。音频处理全程不联网；仅在应用内检查更新/下载更新包时访问
   Gitee/GitHub 的公开更新清单与 APK 下载地址，不向任何服务器发送音频、日志或个人信息。
5. **是否留存**：默认不留存。仅当你主动点击诊断页的「抓取音频样本」时，样本文件写入
   应用私有目录（`/data/data/com.jiangjie.Sonicraft/files/crash/`），供你自己排查问题；
   该目录**已被排除在系统云备份与换机迁移之外**，卸载应用即删除。

## 三、权限清单与用途

| 权限 | 用途 | 何时申请 |
|---|---|---|
| `RECORD_AUDIO` | 捕获系统播放音频用于实时音效处理（非麦克风录音） | 首次点击「启动音效」时 |
| `FOREGROUND_SERVICE` 及相关类型 | 息屏后保持音效不中断 | 启动音效时 |
| `POST_NOTIFICATIONS` | 显示前台服务运行状态 | 启动音效时（Android 13+） |
| `MODIFY_AUDIO_SETTINGS` | 建立内录所需的音频通道 | 启动音效时 |
| `QUERY_ALL_PACKAGES` | 列出可被接管的播放器应用，供你勾选 | 打开「接管清单」时 |
| `RECEIVE_BOOT_COMPLETED` | 开机后恢复上次运行状态提示 | 开机时 |
| `SCHEDULE_EXACT_ALARM` / `USE_EXACT_ALARM` | 夜间息屏后维持音效链路（保活哨兵） | 启动音效时 |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | 同上，避免系统回收进程 | 你主动点击「电池优化」时 |
| `INTERNET` | 仅用于应用内检查更新与下载更新包（公开的更新清单与 APK） | 每日自动检查更新或你点击「检查更新」时 |
| `REQUEST_INSTALL_PACKAGES` | 下载完成并校验通过后调起系统安装器安装更新（是否安装由你确认） | 你点击安装更新时 |

以上权限**均在你同意本政策后才可能被申请**，且仅在对应功能被实际使用时触发。
所有权限都可在系统设置中随时撤销。

## 四、数据存储与保留

| 数据 | 位置 | 保留 | 删除方式 |
|---|---|---|---|
| 音效参数与预设 | 应用私有 SharedPreferences | 直到你卸载 | 卸载即删 |
| 导入的脉冲响应文件 | 应用外部私有目录（`Android/data/...`） | 直到你删除 | 应用内删除或卸载 |
| 诊断日志 / 音频样本 | 应用私有目录 `files/crash/` | 直到你删除 | 应用内清空或卸载 |
| 更新检查请求 | 向 Gitee/GitHub 公开更新清单与 APK 地址发起的 HTTPS 请求（只含当前版本号等必要请求信息，不含个人信息） | 不保存服务端数据；下载的更新包存于应用私有目录 `files/updates/` | 应用内清理、安装后或卸载即删除 |

**云备份**：仅音效参数与预设会随系统备份保留；诊断日志、音频样本、脉冲文件均已在
备份规则中排除（`data_extraction_rules.xml` / `backup_rules.xml`）。

## 五、未成年人

本应用为音频处理工具，不含社交、支付、内容推荐功能，不面向未成年人专门设计。
我们不收集任何年龄段信息。

## 六、你的权利

- 随时停止音效、关闭前台服务
- 在应用内清空诊断数据、删除导入的脉冲文件
- 在系统设置中撤销任一权限
- 卸载应用以删除全部本地数据
- 通过上方联系方式（GitHub Issues）联系我们，询问数据处理相关问题

## 七、政策变更

若未来版本新增需要处理个人信息的功能（例如账号、云同步），我们会在应用内以显著方式
通知并重新征得同意，同时更新本政策与生效日期。

## 八、特别说明：内部录音功能的合规边界

本应用的「内录」是指**捕获本机自身的音频播放流**（类似录音笔对扬声器外放内容录音，
但通过系统接口在数字域完成），仅用于给用户自己的音频加音效。我们**不提供**：

- 通话录音
- 对他人设备或远程音频的捕获
- 音频内容的对外传播、分享、上传能力

请在使用时遵守当地法律法规，不要将本应用用于侵犯他人隐私或著作权的内容获取。

## 九、应用内更新

应用提供应用内更新功能：仅在检查更新/下载更新包时访问 Gitee/GitHub 公开的更新清单与 APK 地址，
用于判断是否有新版本并下载安装包。更新清单只包含版本号、版本名、更新说明、APK 下载地址、
文件大小与 SHA-256 校验值；本应用不上传任何音频、日志、设备标识或个人信息。
下载完成后会校验安装包 SHA-256、包名与签名（必须与当前安装的应用一致）及版本号，
校验通过后由你确认调起系统安装器完成安装；你也可以不安装并删除更新包。

---

<a id="en"></a>

# Sonicraft Privacy Policy

**Effective date**: 2026-12-20
**Version**: v2
**Developer**: jiangjie (individual developer)
**Contact**: GitHub Issues (https://github.com/jiangjie977/Sonicraft-DSP/issues)

> This policy applies to the Android app "Sonicraft" (package `com.jiangjie.Sonicraft`).
> We keep it as short as possible: **this app does not collect or upload any of your information; it only accesses the public network when you check for updates or download update packages**.

---

## 1. What We Do Not Collect

**None** of the following is collected:

- Personal identity information (name, phone number, email, ID card, address)
- Device identifiers (IMEI, IMSI, Android ID, OAID, MAC, serial number)
- Location information (GPS, cell towers, Wi-Fi positioning)
- Contacts, SMS, call logs, albums, calendar
- Installed app list (read locally and shown only when you open the "Takeover list"; never uploaded)
- Usage behavior, crash statistics, page analytics

**This app contains no third-party SDKs** (no analytics, no ads, no push, no social sharing, no crash reporting).

## 2. How Audio Is Processed

This is the only feature of the app that touches "sensitive data". It works as follows:

1. **What is processed**: **audio playing on this device**, captured through system internal-audio interfaces
   (AudioPlaybackCapture / privileged LOOP_BACK), used to apply real-time effects and send the result back to
   the device's playback output.
2. **No microphone call recording**: ambient microphone audio is not collected by default; only early debug
   builds had a microphone measurement feature, and release builds do not contain it.
3. **Where it is processed**: entirely in local memory and the local DSP engine.
4. **Whether it is uploaded**: **No**. Audio processing never uses the network; the app only visits the public
   update manifests and APK download URLs on Gitee/GitHub when checking for updates or downloading update
   packages inside the app. It sends no audio, logs or personal information to any server.
5. **Whether it is retained**: Not retained by default. Only when you actively tap "Capture audio sample" on the
   diagnostics page is a sample file written to the app-private directory
   (`/data/data/com.jiangjie.Sonicraft/files/crash/`) for your own troubleshooting; this directory is
   **excluded from system cloud backup and device migration**, and is deleted when you uninstall the app.

## 3. Permission List and Purpose

| Permission | Purpose | When requested |
|---|---|---|
| `RECORD_AUDIO` | Capture system playback audio for real-time effect processing (not microphone recording) | The first time you tap "Start effects" |
| `FOREGROUND_SERVICE` and related types | Keep effects running when the screen is off | When effects are started |
| `POST_NOTIFICATIONS` | Show foreground service status | When effects are started (Android 13+) |
| `MODIFY_AUDIO_SETTINGS` | Create the audio path required for internal capture | When effects are started |
| `QUERY_ALL_PACKAGES` | List player apps that can be taken over, for you to select | When you open the "Takeover list" |
| `RECEIVE_BOOT_COMPLETED` | Restore the previous running state after boot | At boot |
| `SCHEDULE_EXACT_ALARM` / `USE_EXACT_ALARM` | Keep the audio effect chain alive after screen-off at night (keep-alive watchdog) | When effects are started |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | As above, to prevent the system from reclaiming the process | When you actively tap "Battery optimization" |
| `INTERNET` | Only for in-app update checks and downloading update packages (public update manifest and APK) | Daily automatic update check or when you tap "Check for updates" |
| `REQUEST_INSTALL_PACKAGES` | Launch the system installer to install an update after download and verification (you confirm installation) | When you tap to install an update |

All of the above permissions **can only be requested after you agree to this policy**, and are triggered only
when the corresponding feature is actually used. All permissions can be revoked at any time in system settings.

## 4. Data Storage and Retention

| Data | Location | Retention | Deletion |
|---|---|---|---|
| Effect settings and presets | App-private SharedPreferences | Until you uninstall | Deleted on uninstall |
| Imported impulse response files | App external-private directory (`Android/data/...`) | Until you delete them | Deleted in-app or on uninstall |
| Diagnostic logs / audio samples | App-private directory `files/crash/` | Until you delete them | Cleared in-app or on uninstall |
| Update check requests | HTTPS requests to public Gitee/GitHub update manifests and APK URLs (only necessary request information such as the current version number, no personal information) | No server-side data is stored; downloaded update packages are stored in the app-private directory `files/updates/` | Deleted by in-app cleanup, after installation, or on uninstall |

**Cloud backup**: only effect settings and presets are kept in system backup; diagnostic logs, audio samples and
impulse response files are excluded from backup rules (`data_extraction_rules.xml` / `backup_rules.xml`).

## 5. Minors

This app is an audio processing tool with no social, payment or content recommendation features. It is not
specifically designed for minors. We do not collect any age information.

## 6. Your Rights

- Stop effects and foreground service at any time
- Clear diagnostic data and delete imported impulse response files in the app
- Revoke any permission in system settings
- Uninstall the app to delete all local data
- Contact us through the contact method above (GitHub Issues) with questions about data processing

## 7. Policy Changes

If a future version adds features that process personal information (for example accounts or cloud sync), we
will notify you prominently in the app, ask for your consent again, and update this policy and its effective
date.

## 8. Special Note: Compliance Boundaries of Internal Audio Capture

"Internal capture" in this app means **capturing this device's own audio playback stream** (similar to recording
speaker output with a voice recorder, but done digitally through system interfaces), only for applying effects
to the user's own audio. We **do not provide**:

- Call recording
- Capture of other people's devices or remote audio
- Any ability to distribute, share or upload captured audio content

Please comply with local laws and regulations when using the app, and do not use it to obtain content that
infringes others' privacy or copyright.

## 9. In-App Updates

The app provides an in-app update feature: it only accesses public Gitee/GitHub update manifests and APK URLs
when checking for updates or downloading update packages, to determine whether a new version exists and to
download the installer. The update manifest contains only the version code, version name, update notes, APK
download URL, file size and SHA-256 checksum; the app does not upload any audio, logs, device identifiers or
personal information. After downloading, the APK's SHA-256, package name and signature (which must match the
currently installed app) and version code are verified; after verification passes, you confirm and the system
installer completes the installation. You may also choose not to install and delete the update package.
