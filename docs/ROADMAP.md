# Sonicraft 待办与排期清单（ROADMAP / BACKLOG）

> **本文件是唯一的"未闭环事项"总表**。专项设计文档（`M4_DSP_ROADMAP.md`、`LOOPBACK_POLICY_PLAN.md`、`SCRIPT_EFFECT_ROADMAP.md`、`UI_RESPONSIVE_PLAN.md` 等）只描述各自模块，**是否已完成以本表状态为准**。
>
> 最后更新：2026-11-27（HEAD `c75bb84`，versionCode 11 / 0.4.2）

## 状态图例

| 标记 | 含义 |
|---|---|
| 🔴 **阻塞** | 有明确的外部依赖或未确认前提，无法开工 |
| 🟡 **待做** | 前提已满足，可以随时开始 |
| 🔵 **进行中** | 已开工未闭环 |
| ⚪ **待定** | 需求本身还不明确，需要先讨论 |
| ✅ **已关闭** | 完成或已决策放弃（留档防重复踩） |

---

## P0 · 下一工作日优先（当前仅剩 1 项）

| # | 项 | 状态 | 阻塞点 / 依赖 | 预估 |
|---|---|---|---|---|
| **P0-1** | **OTA 应用内升级** | 🔴 阻塞 | **需你确认 3 件事**：<br>① Gitee 仓库公开还是私有（私有则 API 需 token，不能放客户端）<br>② 是否只发 release 签名包（debug↔release 签名不同，首次切换必须卸载丢数据）<br>③ 自动检查（启动静默）还是纯手动（设置页按钮） | 4~5 轮 |

### P0-1 的详细拆解（确认后即可开工）

| 子项 | 内容 | 备注 |
|---|---|---|
| ① 清单 | `update.json` 放 Gitee 仓库根目录，用 raw 直链读 | 实测 raw 可匿名访问（`200 text/plain`）；注意 CDN 缓存，加 `?t=` 或 `no-cache` |
| ② APK 托管 | Gitee 免费仓库 **Release 不支持自定义附件**（实测 `assets` 只有源码 zip/tar.gz），需放**对象存储**（OSS/COS 免费额度）或 Gitee 仓库直存（会撑大历史） | 三方案见对话记录：A=对象存储(推荐) / B=GitHub Releases(国内慢) / C=Gitee 仓库直存 |
| ③ 检查器 | `UpdateChecker.kt`（约 80 行）：`HttpURLConnection` + `org.json`，**无需新增依赖** | 未认证限流问题因改用 raw 直链而消失 |
| ④ 下载 | 系统 `DownloadManager`（零依赖、断点续传、通知栏进度、App 被杀也能继续） | 目标目录用 `getExternalFilesDir(DIRECTORY_DOWNLOADS)`，勿用 `cacheDir` |
| ⑤ 校验 | 下载后算 APK **SHA-256** 与清单里的 `sha256` 比对，不符拒绝安装 | 防篡改 |
| ⑥ 安装 | `FileProvider` + `Intent.ACTION_VIEW`（`application/vnd.android.package-archive`） | 需新增 `INTERNET`（**当前 AndroidManifest 里没有**）与 `REQUEST_INSTALL_PACKAGES` |
| ⑦ UI | 设置页「检查更新」入口 + 发现新版弹窗（版本号/说明/立即更新） | — |
| ⑧ 发版规范 | `versionCode` 每次 +1；tag 用 `vX.Y.Z`；release 说明附 APK 的 SHA-256 | 当前 `versionCode=9` / `0.4.0` |

---

## P1 · 近期（P0 之后）

| # | 项 | 状态 | 说明 | 预估 |
|---|---|---|---|---|
| ~~P1-1~~ | ~~音量基线恢复确认~~ | ✅ 已关闭 | 根因＝`sound_effects_enabled=0` + `com.dts.dtsxultra` 被禁（已恢复）。后续「音量偏小」由输出级内建基准解决：`98ed285` +3 dB，2026-11-27 用户装机确认通过 | — |
| ~~P1-2~~ | ~~GitHub Release 附件上传~~ | ✅ 已关闭 | 用户 2026-11-27 确认已上传 | — |
| ~~P1-3~~ | ~~ScKnob 滚动误触~~ | ✅ 已决策（2026-11-27）：**保持现状不修** | `ScKnob` 是全项目旋钮的共用组件（`ui/components/ScKnob.kt`，545 行，7 个文件 50 处调用），手势为 `detectVerticalDragGestures`（L183）。用户裁定：旋钮手感优先，接受"页面滚动时划到旋钮会改值"，不做方向判别/长按阈值改造。日后若反悔，改动点只有这一处，改完全局生效 | — |
| ~~P1-4~~ | ~~`backup-full-20261116` 分支去留~~ | ✅ 已决策 | 用户 2026-11-27：**保留作历史留档**，不删不合并 | — |
| ~~P1-5~~ | ~~`pollOnce` 拆分~~（技术债 P1-#2） | ✅ 已完成（2026-11-27，`025e95e`） | `pollOnce` 308 行拆为调度壳 + 7 个 private 方法（自愈探针 / 挂起空转 / dumpsys 快照 / 消失回滚 / 接管扫描 / 静音监测 / 心跳日志），新增 `PollSnapshot`、`ScanCounters` 承载跨段数据；语句级比对确认零业务丢失；`compileDebugKotlin` + `check_all.py` 通过 | — |
| **P1-6** | **参数「三处各写一遍」表驱动根治**（技术债 P1-#5） | ✅ **三批完成**（`004879a` / `ecabb11` / `a405643`） | `ParamReplay` 现覆盖：虚拟环绕（含 ambi/hrtf/trim/mute）、限幅器、增益/平衡/宽度、压限器、多段、卷积+FDN、低频三节点、S71、多段 EQ（按 `eq_mode` 动态段数 + Q/频率/类型/预增益 + AutoEQ 旁路）。`replaySettings` 582 → 280 行；三批均经真机 `kill -9` 自愈验证（第二轮抓出并修复 `fdn_mode` 类型错）。**唯一遗留**：脚本机架（lane 拓扑/滑块掩码属状态型，需先把重放逻辑下沉到共享层） | 待设计 |

---

## P2 · 中期

| # | 项 | 状态 | 说明 |
|---|---|---|---|
| ~~P2-1~~ | ~~v0.4.1 发版~~ | ✅ 已过时 | 已进入 v0.4.2（versionCode 11）；发版节奏改为**攒批发布**（`feedback_push_authority` / `project_release_cadence`），不因领先 tag 就催发版 |
| ~~P2-2~~ | ~~S71 空间环绕收尾~~ | ✅ 已关闭 | 用户 2026-11-27 明确：**不做了**。历史结论：S4 六段 EQ 不做（已删除）、S6 频谱 pass、S7 已做 |
| **P2-3** | **`docs/DEVELOPMENT.md` 的 OTA 章节** | 🟡 待做 | P0-1 落地后补文档 |

---

## 已关闭（留档，防重复踩）

| # | 项 | 结论 | 依据 |
|---|---|---|---|
| ✅ 1 | **REMOTE_SUBMIX 全局 force-use（澄音式）** | **判死**。枚举 `setForceUse(FOR_MEDIA, 8..16)`：8/9/10 被接受但 `recRms=0`，11~16 被系统拒绝；合法范围仅 0~10。澄音硬编码的 `10` 在 AOSP 里是 `FORCE_NO_BT_A2DP`，本 ROM 无 REMOTE_SUBMIX 私有扩展 | `docs/REMOTE_SUBMIX_PROBE_RESULT.md`（`2fad890`） |
| ✅ 2 | **澄音是否走 MP / LOOP_BACK** | **澄音走的是 `AudioPolicy(route flags=0x3) + REMOTE_SUBMIX 录音`，与我们架构相同**，没有黑科技；它的 `setForceUse(10)` 是旧 ROM 兼容残留、在本机无效也不影响 | `dumpsys audio` 实测 |
| ✅ 3 | **虚拟低音 2（自研 7 阶 Chebyshev + 位移/热保护）** | **用户否决，已全部删除**（文件/节点/Kotlin/UI/prefs 共 −2255 行）。客观指标全面优于 早期定制版 版（谐波频段 +16 dB、THD 0.02% vs 1.31%、有保护）但**主观听感不达预期** | `2c35dad` |
| ✅ 4 | **等响度补偿（LoudnessNode）** | **用户判定"没起作用"，已删除**。实测 `vol=0.20 → 60Hz +6.6dB`、`vol=1.00 → 0.00dB` 完全透明，但用户不认可 | `2c35dad` |
| ✅ 5 | **`TRANSIENT_PROTECT` 假开关** | 已修（补启动下发 + `pushAllVsParams` 重推） | `4c32a7d`（已随 A2 回退删除，但结论有效：**新增参数必须同时接启动链与 pushAll**） |
| ✅ 6 | **`vs_mode` 等 5 个键的类型不匹配（P0）** | 已修并**保留**（`putInt` 存 / `getFloat` 读 → `ClassCastException` → 被 `runCatching` 吞掉 → **整段参数重放静默中断**）。改 `getInt` / `getBoolean` | `a454cfc` |
| ✅ 7 | **0x2 + DP 双声验证** | **用户否决，不再验证**。<br>代码现状保持 `0x2(LOOP_BACK) 优先 + nodp 默认 false（挂 DP）`（`a8e8f18`），0x3 与 DP 相关代码全部保留未删。<br>留档技术结论：`0x3` = `RENDER(0x1) + LOOP_BACK(0x2)` 两个位**同时置位**，是「重定向 + 复制双路」，并非「RENDER 替代 LOOP_BACK」，故双声比 0x2 更严重；0x2 是复制语义、原声仍在，必须靠 session 级 DP 压掉原声 | `a8e8f18` |
| ✅ 8 | **dumpsys / AppOps 解析 4~5 套实现合一**（技术债 P1-#3） | **用户裁定忽略**（2026-11-27：「看不懂，不做」）。现状保留：`TakeoverController.parseActiveUsages`（唯一有单测）与 MainViewModel 三处自写解析并存 | — |
| ✅ 9 | **S71 空间环绕收尾** | **用户明确不做**（2026-11-27） | — |
| ✅ 10 | **环绕 / HRIR 四项验收**（557 tap CPU、5 套 HRIR A/B、Ambisonic 12 方位自检、VBAP 听感） | **用户 2026-11-27 全部确认通过**（口述确认，未重新测量） | `pending_verify_checklist.md` |
| ✅ 11 | **ScKnob 滚动误触**（技术债） | **用户裁定保持现状不修**（2026-11-27）：旋钮手感优先；已知副作用是页面滚动时手指划过旋钮会改值（曾把 VB2 分频误拖到 213 Hz）。单点改动部位：`ScKnob.kt:183` | — |

---

## 关键教训（写进表里，避免复发）

| # | 教训 | 出处 |
|---|---|---|
| 1 | **客观指标好 ≠ 听感好**。改音功能以用户实听为最终裁定；移植第三方算法前先确认要不要 A/B 盲听 | `feedback_objective_metrics_not_enough.md` |
| 2 | **新增 DSP 节点必须同时接**：`native_audio_engine.cpp` 装配、`AudioEngine.kt` 常量、`AudioChainManager` 启动重放、`EffectGroups` slot、VM 快照/恢复。漏任一处 = 假开关 | `TRANSIENT_PROTECT` / `AutoEQ` 两次事故 |
| 3 | **改 C++ 后必须确认 `.o` 真的重编**。曾因源文件 mtime 未变，Gradle 复用旧产物，装机后节点数仍是旧的（诊断 `graph assembled: 18 nodes` 而代码是 19） | 2026-11-23 VB2/loudness 装机 |
| 4 | **整体音量变小先查系统**：`sound_effects_enabled`、`com.dts.dtsxultra` 是否被禁用，**不要先改 DSP 输出增益** | `project_device_volume_trap.md` |
| 5 | **文档/记忆写入前先查历史结论**。REMOTE_SUBMIX 曾差点白跑一遍（项目里已两次判死记录） | `REMOTE_SUBMIX_RESEARCH_PLAN.md` 第零节 |

---

## 排期建议（顺序，不含日期）

```
① P1-5 pollOnce 拆分             ← 纯搬移，风险最低，已获授权
② P1-6 参数表驱动根治            ← 先写等价性 harness，再切两条重放路径
③ 你确认 OTA 三件事 → P0-1       ← 唯一 P0，4~5 轮
④ 发版（攒批，等你令）           ← 上线前先补 PRIVACY_POLICY 的联系邮箱
```

**说明**：P1-1 / P1-2 / P1-3 / P1-4 / P2-1 / P2-2 已于 2026-11-27 全部关闭或决策，不再排期；
`P1-3 ScKnob` 按用户裁定**保持现状**，如日后要改，只需动 `ScKnob.kt:183` 一处。

---

## 2026-11-28 第三方审查报告 · 遗留修复计划

> 来源：`Sonicraft深度代码缺陷审查报告_20261128.md`（7 P1 / 10 P2 / 6 疑似）。
> 已修 6 P1 + 2 P2（`cfb5028` / `2f69afe`），本节只列**未修部分**。
> 每条都标注「怎么验证」——没有判据的不开工。

### 第一批 · 防复发（先做，后面几条都靠它兜底）

| # | 项 | 为什么先做 | 验证判据 | 预估 |
|---|---|---|---|---|
| ✅ A1 | **参数级检查升级**（`check_param_wiring.py`） | 已完成 `d0c5d48`；上线即抓到 S71 两个漏参。**并修正过一次假阳性**（把整个 ParamReplay 算作覆盖 → 改为只认实际调用的 applyX），修正后又抓出前台低频/7.1/环绕三处漏参（`6c4e546`） | `check_param_wiring --self-test` 双场景通过 | ✅ |
| A2 | ~~删除 `SilentProjectionFactory.kt`（P2-1）~~ **复盘后不删** | 原文称「死代码」**不成立**：`MainViewModel:3730 → PrivilegeBroker → PrivilegedClient / ShizukuPrivilegedClient → createMediaProjectionSilently → SilentProjectionFactory.create`，每次进 MP 模式都会走一次，删它会波及两个后端与接口 | 已在文件头写明复盘结论（路线判死、实现恒失败、hidden API 三重签名错故意不修）；真要动应整体删除该路径 | ✅ 2026-11-29 |

### 第二批 · DSP 实时路径（需要回归 + 真机）

| # | 项 | 风险点 | 验证判据 | 预估 |
|---|---|---|---|---|
| ✅ B1 | **P1-7 `cvm.hpp` 每 hop 零堆分配** | 已完成 `e40ff34`：4 个 vector 改成员预分配、out 固定长度、hist 用 copy。harness convfft 用例覆盖延迟与输出 | **真机 convfft 直测未做**（设备无 convfft 脚本，需用户存一个再开脚本） | ✅ 代码 / ⬜ 真机 |
| ~~B2~~ | ~~压缩器前瞻 off-by-one~~ **复查：误报** | `la_size_ = 10ms* sr *2 + 2 = 962`，`la_n` 上限 `lookahead(480) * os_factor(2) = 960`，余量 2；`os_factor` 只可能 1/2（L401 `value>=1.5f ? 2 : 1`）。报告按「无 +2」推算才得出相等 | 无需修；如需保险可加一条 `assert(la_n < la_size_)` | ✅ 关闭 |
| ~~B0~~ | ~~蓝牙下 mix 路由失败~~ **复查后：非根因，不改代码** | `setTargetMixRole` 抛 `Target mix role is not compatible with mix rules` 在历史日志里出现 **15 次**，最早 `ts=1795697509092` ≈ 11-26 17:11，而 11-26~11-28 用户多次实测都正常；且 11-29 18:33 那次异常出现时，上一行就是「建链后副本电平=0.323655（进入正常接管）」—— 异常与故障同时存在但互不相关。11-29 那次「音效失灵」更符合「装机 force-stop 后立刻重启 + 蓝牙在切」的建链窗口，切一次模式即恢复 | 不改路由代码；若再遇到先切模式重建，并抓 `inputLevel`/`underrun` 时间线 | 已复查 |

### 第三批 · 状态机与并发（需构造复现）

| # | 项 | 现状 | 验证判据 | 预估 |
|---|---|---|---|---|
| ~~C1~~ | ~~Stellar 后端 `getSystemService` 未包 `StellarBinderWrapper`~~ **复查：不修** | 属实（Shizuku 侧包了、Stellar 侧没包、wrapper 全仓零引用），但唯一调用方是 `SilentProjectionFactory`，那条路线已判死；修 1 行也无任何收益 | 真要动应在整体删除免弹窗路径时一并处理 | ⛔ 不修 |
| ~~C2~~ | ~~suspend 门控只覆盖 captureSource~~ **复查：死路径，不修** | `engine.suspend()` 全仓**零调用**（`grep "\.suspend()" app/src core/engine` 无命中），修了没有用户可见收益 | — | ✅ 关闭 |
| ✅ C3 | `replaySettings` 单层 runCatching | 已修 `9d3f524`：9 个 `ParamReplay.applyX` 各自 `runCatching` + 单行 diag | 注入异常后后续组仍执行 | ✅ |
| ❌ C4 | ~~loopbackRerouted 复位分散~~ **改动已回滚，不做** | 首次实现把 `loopbackRerouted=false` 加进 `releaseLoopbackMutes()`，而该函数在建链/轮询路径也会被调用 → 下一轮 `detectReroute` 再判「已重路由」并重复「释放静音」，形成 压原声↔释放 的每秒抖动（两种模式都断续、无音效）。已 revert（`dcf1b19`），只保留 `releaseLoopbackMutesNow()` 里的原始复位 | 若将来重做，落点必须是 `stopAndRollback()` 内部 | ❌ 回滚 |
| ~~C5~~ | ~~参数队列满静默丢参~~ **复查：理论风险，不修** | 确认 `PushCommand` 返回值被丢弃；但队列深度 256、每块处理时全清（~250Hz），单块内连发 >256 才可能满。加计数需改 stats 数组协议（Kotlin 解析同步），风险高于收益 | — | ✅ 关闭 |

### 第四批 · 需先构造复现（成本高，收益待评估）

| # | 项 | 复现方式 | 预估 |
|---|---|---|---|
| ✅ D1 | `cvm` VM 栈无边界检查 | **属实**：`kMaxStack=512`、`st_[sp++]` 无检查、parser 也没有表达式深度限制（只有 func_depth）。已修：`Exec` 主循环每步加 `sp<0||sp>=kMaxStack-1` 就 return（1 次比较，可忽略） | harness ALL PASS | ✅ |
| D2 | 疑似 2 push 回调绕过 `nativeLock` 的 UAF 窗口 | **半属实**：`pushInput` 刻意不加 Kotlin 锁（实时路径加锁会优先级反转），竞态在「`handle != 0L` 判断后、native 调用前被 close 释放」；`stop()` 只 `job?.cancel()` 不 join。修法需改并发（`cancelAndJoin` / 引用计数），**风险高于收益，暂不修** | 若将来重现 SIGSEGV 且堆栈指向 `nativePushInput`，再按此线索处理 | ⬜ 暂不做 |
| ✅ D3 | limiter/compressor 时间参数无 native clamp | 已修 `9d3f524`：`release_ms` 钳 [1,5000]、`attack_ms` 钳 [0.1,500] | harness ALL PASS | ✅ |
| ~~D4~~ | ~~multiband 分频点无 Nyquist 上限~~ **复查：误报** | `multiband.hpp` 的参数全是三段压缩器的 threshold/ratio/attack/release/knee/gain，**没有可调分频点**（分频固定，不接收 freq 参数） | — | ✅ 关闭 |
| ✅ D5 | `sh()` 只读 stdout 不读 stderr | 已修 `9d3f524`：`redirectErrorStream(true)` | 编译 + harness 通过 | ✅ |
| D6 | 超时 `destroy()` 不杀子进程树 | 属实（`consumeProcess` 只 `destroy()` 直接子进程）。但只在「命令超时且产生孙进程持有 stdout」时触发；修法需 `ProcessHandle.descendants()`（API 30+）+ 逐个 destroy，收益低于成本 | 暂不修，观察 | ⬜ |

### 第五批 · 架构级（不做也行，做要分批）

| # | 项 | 说明 |
|---|---|---|
| E1 | 静默吞异常清理 | 属实但需逐处判断（哪些该吞、哪些该报）。笼统改会把「本来该忽略的探测失败」变成噪声 | 只在用户可感知路径补日志，分批做 | ⬜ |
| ~~E2~~ | ~~主 UI 线程 IO 检查~~ **复查：未发现问题** | `grep writeDiag app/src/main/java/com/jiangjie/Sonicraft/ui/*.kt` 零命中；`setParam` 的 EQ 诊断已降为每 20 条采样 | — | ✅ 关闭 |

### 执行建议

```
明天从 A1 → A2 → B1 开始：
A1 做完后，后面所有"改参数"的改动都有参数级兜底；
B1（cvm）是唯一还剩的真 P1，且用户日常若不用脚本，可插队到任意位置。
```

**收工状态**：dev HEAD `0524729`，工作区干净；`check_all` / `harness` 全绿；未推送、镜像未同步。
