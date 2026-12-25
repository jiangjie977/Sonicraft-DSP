/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * 部分交互与布局参照作者本人维护的定制分支。
 */

package com.jiangjie.Sonicraft.ui

import android.Manifest

import com.jiangjie.Sonicraft.R
import com.jiangjie.Sonicraft.EqMath
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import com.jiangjie.Sonicraft.ForegroundDspService
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material3.TextField
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import kotlin.math.abs
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import com.jiangjie.Sonicraft.ui.glass.backdrop.backdrops.LayerBackdrop
import com.jiangjie.Sonicraft.ui.glass.backdrop.backdrops.layerBackdrop
import com.jiangjie.Sonicraft.ui.glass.backdrop.backdrops.rememberLayerBackdrop
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.jiangjie.Sonicraft.MainViewModel
import com.jiangjie.Sonicraft.core.engine.AudioEngine
import com.jiangjie.Sonicraft.core.engine.EngineState
import com.jiangjie.Sonicraft.ui.components.ScAvatar
import com.jiangjie.Sonicraft.ui.components.ScCard
import com.jiangjie.Sonicraft.ui.components.ScCardHeader
import com.jiangjie.Sonicraft.ui.ScDeviceHealthCards
import com.jiangjie.Sonicraft.ui.components.ScKnob
import com.jiangjie.Sonicraft.ui.components.ScMeter
import com.jiangjie.Sonicraft.ui.components.ScTabBar
import com.jiangjie.Sonicraft.ui.components.ScEffectCard
import com.jiangjie.Sonicraft.ui.components.ScEffectIconKind
import com.jiangjie.Sonicraft.ui.components.ScInset
import com.jiangjie.Sonicraft.ui.theme.AdaptiveTextScope
import com.jiangjie.Sonicraft.ui.theme.ScAdaptiveRole
import com.jiangjie.Sonicraft.ui.theme.adaptiveText
import com.jiangjie.Sonicraft.ui.theme.ScCardBrush
import com.jiangjie.Sonicraft.ui.theme.CurrentAppearance
import com.jiangjie.Sonicraft.ui.theme.ScColors
import com.jiangjie.Sonicraft.ui.theme.ScType
import com.jiangjie.Sonicraft.ui.theme.ScElevation
import com.jiangjie.Sonicraft.update.UpdateCenter
import com.jiangjie.Sonicraft.ui.theme.ScPrimaryBrush
import com.jiangjie.Sonicraft.ui.theme.ScRadius
import kotlinx.coroutines.delay
import com.jiangjie.Sonicraft.ui.components.ScAlertDialog
import com.jiangjie.Sonicraft.ui.components.LocalScGlassDialog
import com.jiangjie.Sonicraft.ui.components.ScGlassDialogController
import com.jiangjie.Sonicraft.ui.components.ScGlassDialogHost
import com.jiangjie.Sonicraft.ui.theme.LocalLiquidGlassBackdrop

/**
 * 界面缩放层。
 *
 * **为什么不用改 LocalDensity**：改 density 会让 dp 与 sp 一起变，但系统给的
 * `screenWidthDp` 也跟着变 → 算 scale 时读到被自己影响过的值（循环依赖）；
 * 而且 MaterialTheme 的 typography 已经用 sp 定义，双重缩放会失控。
 *
 * 早期定制版 的做法是给子树一块**更大的逻辑画布**（宽 = 实际宽 / scale），
 * 再用 FittedBox 缩回屏幕。Compose 的等价物：
 *   `requiredSize(逻辑尺寸) + graphicsLayer(scale, origin=TopStart)`
 * 子树所有 dp/sp 按比例放大，布局计算仍在「逻辑像素」里完成，不会被二次缩放。
 *
 * 触摸坐标由 graphicsLayer 的变换矩阵自动换算，无需手动映射。
 */
@Composable
private fun ScUiScaleLayer(totalScale: Float, content: @Composable () -> Unit) {
    if (kotlin.math.abs(totalScale - 1f) < 0.001f) {
        content()
        return
    }
    val base = LocalDensity.current
    // **只乘 density，不动 fontScale**：
    //   dp.toPx = dp * density              → 乘一次 ✓
    //   sp.toPx = sp * fontScale * density  → 也乘一次 ✓
    // 若两个都乘，sp 会变成 totalScale²，字号会过度缩放。
    CompositionLocalProvider(
        LocalDensity provides Density(
            density = base.density * totalScale,
            fontScale = base.fontScale,
        ),
    ) {
        content()
    }
}

@Composable
fun MainScreen(viewModel: MainViewModel = viewModel()) {
    val engineState by viewModel.engineState.collectAsStateWithLifecycle()
    val stats by viewModel.stats.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    val mpm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
    LaunchedEffect(Unit) {
        viewModel.refreshDiagnostics()
        viewModel.refreshBatteryState()
    }
    // 每日一次自动检查更新（仅在隐私同意后的 MainScreen 才触发；失败静默，不打扰）。
    // 延迟 4s 再发：避开冷启动建链/首帧渲染与首次 HTTPS 握手争抢，避免「正在检查…」挂太久。
    LaunchedEffect(Unit) {
        UpdateCenter.init(context)
        kotlinx.coroutines.delay(4000L)
        UpdateCenter.autoCheckIfDue(context)
    }

    // ---- 自动备份恢复提示 ----
    // 卸载重装 / pm clear 会清空内部 prefs（全部参数），但外部私有目录的 autobackup.json
    // 不会被清。这里检测「当前无任何自定义配置」→ 提示从备份恢复。
    var restoreLabel by remember { mutableStateOf<String?>(null) }
    var restoreChecked by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (restoreChecked) return@LaunchedEffect
        restoreChecked = true
        // 等 1.5s：让 VM 的自动备份先跑完，避免把空配置误写进备份
        kotlinx.coroutines.delay(1500L)
        restoreLabel = viewModel.pendingAutoRestoreLabel()
    }
    restoreLabel?.let { label ->
        ScAlertDialog(
            onDismissRequest = { restoreLabel = null },
            title = { Text(stringResource(R.string.home_restore_title)) },
            text = {
                Text(
                    stringResource(R.string.home_restore_msg, label),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    restoreLabel = null
                    if (viewModel.restoreFromAutoBackup().isSuccess) {
                        context.packageManager.getLaunchIntentForPackage(context.packageName)
                            ?.let { context.startActivity(it) }
                        Runtime.getRuntime().exit(0)
                    }
                }) { Text(stringResource(R.string.home_restore_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { restoreLabel = null }) { Text(stringResource(R.string.home_restore_decline)) }
            },
        )
    }

    // 首次授权引导：首次使用 + 特权未就绪时引导授权（检测顺序由 Broker 保证先 root 后 shell）
    val privState by viewModel.privilegeState.collectAsStateWithLifecycle()
    var showAuthGuide by remember { mutableStateOf(false) }
    var authGuideChecked by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (authGuideChecked) return@LaunchedEffect
        authGuideChecked = true
        val p = context.getSharedPreferences("sonicraft_settings", Context.MODE_PRIVATE)
        if (!p.getBoolean("onboarding_auth_done", false) && !privState.permissionGranted) {
            showAuthGuide = true
        }
    }
    if (showAuthGuide) {
        val backendLabel = when (privState.backend) {
            com.jiangjie.Sonicraft.privilege.BackendKind.ROOT -> "Root"
            com.jiangjie.Sonicraft.privilege.BackendKind.STELLAR -> "Stellar"
            com.jiangjie.Sonicraft.privilege.BackendKind.SHIZUKU -> "Shizuku"
            else -> stringResource(R.string.home_no_backend)
        }
        ScAlertDialog(
            onDismissRequest = {
                showAuthGuide = false
                context.getSharedPreferences("sonicraft_settings", Context.MODE_PRIVATE)
                    .edit().putBoolean("onboarding_auth_done", true).apply()
            },
            title = { Text(stringResource(R.string.auth_guide_title)) },
            text = { Text(stringResource(R.string.auth_guide_msg, backendLabel)) },
            confirmButton = {
                TextButton(onClick = {
                    showAuthGuide = false
                    context.getSharedPreferences("sonicraft_settings", Context.MODE_PRIVATE)
                        .edit().putBoolean("onboarding_auth_done", true).apply()
                    viewModel.requestPermission()
                }) { Text(stringResource(R.string.auth_guide_go)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    showAuthGuide = false
                    context.getSharedPreferences("sonicraft_settings", Context.MODE_PRIVATE)
                        .edit().putBoolean("onboarding_auth_done", true).apply()
                }) { Text(stringResource(R.string.auth_guide_later)) }
            },
        )
    }

    UpdateCenterDialog()

    // 通知运行时权限（Android 13+，targetSdk 35 下必须请求）：未授予时所有通知
    //（含 FGS 常驻与夜间保活警示条）均不显示——警示通道的前提
    val notifPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }
    var notifPermissionRequested by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (notifPermissionRequested) return@LaunchedEffect
        notifPermissionRequested = true
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // 1) 系统 MediaProjection consent 授权
    // Android 14+ 硬性要求：调用 getMediaProjection 时，必须已经有一个 mediaProjection 类型的前台服务在运行，
    // 因此必须在发起授权之前就 startForegroundService。
    val projectionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val projection = mpm.getMediaProjection(result.resultCode, result.data!!)
                ?: run {
                    context.stopService(Intent(context, ForegroundDspService::class.java))
                    return@rememberLauncherForActivityResult
                }
            viewModel.startCapture(projection)
        } else {
            // 用户取消授权，停掉已启动的前台服务
            context.stopService(Intent(context, ForegroundDspService::class.java))
        }
    }

    // 打开 app 自动启用内录接管：先试 Stellar 免弹窗（Android 15 上基本恒失败），
    // 失败则自动发起系统 consent（本机体验无感），全流程仅尝试一次
    var autoStartAttempted by remember { mutableStateOf(false) }
    LaunchedEffect(engineState) {
        // 不再要求 engineState 必须是 Idle —— 服务被杀后引擎状态可能
        // 残留为 Running，那样自动启动永远不会触发（App 启动后一直没音效）。
        // 是否需要真正建链交给 autoStartCaptureIfNeeded 内部判断。
        if (!autoStartAttempted) {
            autoStartAttempted = true
            // 原为 1500ms「避开冷启动首帧」；实测 400ms 已足够（Compose 首帧已完成，
            // 再等只是白白推迟出声）。启动耗时优化：1.5s → 0.4s。
            delay(400)
            if (!viewModel.autoStartCaptureIfNeeded()) {
                // Android 14+ 硬性要求：getMediaProjection 时必须已有 mediaProjection 类型
                // FGS 在跑（与 launchProjection 同款前置）。此前漏了这步，主包被 Stellar
                // 免弹窗路径掩盖；验证包 Stellar 未授权走弹窗路径时崩（SecurityException）。
                context.startForegroundService(Intent(context, ForegroundDspService::class.java))
                projectionLauncher.launch(mpm.createScreenCaptureIntent())
            }
        }
    }

    // 发起 MediaProjection 授权前，先启动 mediaProjection 前台服务
    fun launchProjection() {
        context.startForegroundService(Intent(context, ForegroundDspService::class.java))
        // 先尝试 Stellar 免弹窗投影，成功则不发起系统弹窗
        if (!viewModel.tryStartCaptureSilently()) {
            projectionLauncher.launch(mpm.createScreenCaptureIntent())
        }
    }

    /**
     * 统一启动入口：按 audio_mode 分派。
     * 电源键 / 设备卡 / 重新授权 / 自动启动 都必须走这里，否则会出现
     * 「默认 loopback 但点电源键却拉 MP」的分裂行为。
     */
    fun startAudioByMode() {
        if (viewModel.isLoopbackMode()) viewModel.startLoopbackCapture() else launchProjection()
    }

    // D4：把「发起授权」注册给 ViewModel。Loopback 回退时由它触发
    // （本机免弹窗投影被框架剥离，只能走系统 consent，且必须由 Activity 发起）
    DisposableEffect(Unit) {
        viewModel.projectionRequester = { launchProjection() }
        onDispose { viewModel.projectionRequester = null }
    }

    // 2) RECORD_AUDIO 运行时权限 → 通过后再发起 MediaProjection 弹窗
    val recordLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            startAudioByMode()
        }
    }

    // ---- U8k 路由（U5 基础上搜索 Tab 退役）：0=音效库(P1) / 1=收藏(P4) / 2=我的(P5)；效果详情页(P2 同层)覆盖 Tab 层；脉冲库迁入 P2 卷积详情页 ----
    var page by remember { mutableStateOf(0) }
    // U7 效果卡详情页化：点卡进详情设参数（同卷积 P2 形态），主页只留卡+开关
    var eqOpen by remember { mutableStateOf(false) }
    var bandOpen by remember { mutableStateOf(false) }
    var widthOpen by remember { mutableStateOf(false) }
    var vsOpen by remember { mutableStateOf(false) }
    // 混响组详情：卷积混响与算法混响合并到同一页，共用一个开合状态
    var reverbOpen by remember { mutableStateOf(false) }
    var limiterOpen by remember { mutableStateOf(false) }
    // 动态低音：替代原来的「低频增强（规划中）」占位卡
    var dynBassOpen by remember { mutableStateOf(false) }
    // 机架：脚本机架从设置页迁入音效库，独立详情页
    var rackOpen by remember { mutableStateOf(false) }
    // 脚本编辑器整页
    var scriptEditorOpen by remember { mutableStateOf(false) }
    // 打开编辑器时是否从空白开始（用户手写新脚本）
    var scriptEditorBlank by remember { mutableStateOf(false) }
    // 音效卡排序与隐藏设置整页（长按音效卡 2 秒进入）
    var cardEditorOpen by remember { mutableStateOf(false) }
    // 人声与清晰度组详情（齿音控制 + 清晰度激励）
    var vocalOpen by remember { mutableStateOf(false) }

    // ---- 玻璃全局状态与弹窗浮层控制器 ----
    val mainGlassAppearance = CurrentAppearance.snapshot
    val mainGlassOn = mainGlassAppearance.glassEnabled && !mainGlassAppearance.reduceDynamicBlur
    val glassDialogController = remember { ScGlassDialogController() }
    val pageContentBackdrop = rememberLayerBackdrop()
    val detailLayerVisible = scriptEditorOpen || cardEditorOpen || eqOpen || bandOpen ||
        widthOpen || reverbOpen || limiterOpen || dynBassOpen || rackOpen || vsOpen || vocalOpen

    // U8k：详情层与 Tab 层统一接系统返回键/边缘滑动返回（此前 BACK 直接 finish Activity 把整个 App 退出）。
    // 详情层统一由 detailLayerVisible 判定（新增页面只需补进该变量，不再散落枚举 enabled），
    // Tab 层（page != 0）返回先回音效库主页 page=0；只有主页才把返回交给系统退出 Activity。
    BackHandler(enabled = detailLayerVisible || page != 0) {
        if (detailLayerVisible) {
            eqOpen = false
            bandOpen = false
            widthOpen = false
            reverbOpen = false
            limiterOpen = false
            dynBassOpen = false
            rackOpen = false
            vsOpen = false
            scriptEditorOpen = false
            cardEditorOpen = false
            vocalOpen = false
        } else {
            page = 0
        }
    }

    CompositionLocalProvider(LocalScGlassDialog provides glassDialogController) {
    Box(modifier = Modifier.fillMaxSize()) {
    if (scriptEditorOpen) {
        ScScriptEditorPage(viewModel, startBlank = scriptEditorBlank) {
            scriptEditorOpen = false
        }
    } else if (cardEditorOpen) {
        ScEffectCardEditorPage(onBack = { cardEditorOpen = false })
    } else if (eqOpen || bandOpen || widthOpen || reverbOpen || limiterOpen || dynBassOpen ||
        rackOpen || vsOpen || vocalOpen
    ) {
        // ---- U7 效果详情页（参量均衡/多频段压限/立体声宽度/算法混响）：同 P2 形态，覆盖 Tab 层 ----
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val eqEnabled by viewModel.eqEnabled.collectAsStateWithLifecycle()
            // multibandEnabled 的 collect 已移除：压限器页头不再有开关，
            // 总开关下沉到「多段压限」卡片内、由 ScBandDetailContent 自己 collect。
            // 主页卡片那份仍保留（L666 附近），那边要靠它显示开关状态。
            val stereoWidthEnabled by viewModel.stereoWidthEnabled.collectAsStateWithLifecycle()
    val diffSurroundEnabled by viewModel.diffSurroundEnabled.collectAsStateWithLifecycle()
    // 低频管家的两张槽卡各自 collect 自己的开关（见 ScLowfreqGroupDetail），
    // 路由层不再需要 dynamicBassEnabled。
    // 混响组总闸：音效库「混响」卡片的开关
    val reverbSectionEnabled by viewModel.reverbSectionEnabled.collectAsStateWithLifecycle()
            val limiterEnabled by viewModel.limiterEnabled.collectAsStateWithLifecycle()
            // 机架总闸：按草图放到详情页页头
            val scriptEnabled by viewModel.scriptEffectEnabled.collectAsStateWithLifecycle()
    // 空间环绕总闸：音效库「空间环绕」卡片的开关
    val vsEnabled by viewModel.vsEnabled.collectAsStateWithLifecycle()
            when {
                eqOpen -> ScEffectDetailPage(
                    // 总开关**下沉到均衡器卡片内**（同压限器处理：卡片标题行右侧），
                    // 所以这里不传 enabled / onEnabledChange —— 页头不再渲染开关。
                    // 副标题传空：页头只留「均衡器」，避免小字顶在两行之间显乱。
                    title = stringResource(R.string.effect_eq),
                    subtitle = "",
                    onBack = { eqOpen = false },
                ) { ScEqDetailContent(viewModel) }
                vocalOpen -> ScEffectDetailPage(
                    title = stringResource(R.string.effect_vocal),
                    subtitle = "",
                    onBack = { vocalOpen = false },
                ) { ScVocalClarityDetailContent(viewModel) }
                bandOpen -> ScEffectDetailPage(
                    // 用户要求：页头标题「多频段压限」→「压限器」；
                    // 页头开关**下沉到「多段压限」卡片内**（与单段压缩器的开关同一层级，
                    // 两个开关并列在各自的卡片上，语义更直白）。
                    // 因此这里不再传 enabled / onEnabledChange —— 页头不渲染开关。
                    title = stringResource(R.string.effect_compressor),
                    subtitle = stringResource(R.string.home_sub_compressor),
                    onBack = { bandOpen = false },
                ) { ScBandDetailContent(viewModel) }
                widthOpen -> ScEffectDetailPage(
                    title = stringResource(R.string.effect_width),
                    subtitle = stringResource(R.string.home_sub_width),
                    enabled = stereoWidthEnabled,
                    onEnabledChange = viewModel::setStereoWidthEnabled,
                    onBack = { widthOpen = false },
                ) { ScWidthDetailContent(viewModel) }
                // 空间环绕：总开关下沉到卡片内（与均衡器一致），页头只留标题
                vsOpen -> ScEffectDetailPage(
                    title = stringResource(R.string.effect_surround),
                    subtitle = "",
                    onBack = { vsOpen = false },
                ) { ScVsDetailContent(viewModel) }
                limiterOpen -> ScEffectDetailPage(
                    title = stringResource(R.string.effect_limiter),
                    subtitle = stringResource(R.string.home_sub_limiter),
                    enabled = limiterEnabled,
                    onEnabledChange = viewModel::setLimiterEnabled,
                    onBack = { limiterOpen = false },
                ) { ScLimiterDetailContent(viewModel) }
                // 低频管家：原「动态低音」页升级为**效果组**，
                // 内含 动态低音（耳机）+ 虚拟低音（外放）两张槽卡，互斥。
                // 页头**不再有总开关** —— 总闸在音效库卡片上，与压限器/混响一致。
                dynBassOpen -> ScEffectDetailPage(
                    title = stringResource(R.string.effect_lowfreq),
                    subtitle = stringResource(R.string.home_sub_lowfreq),
                    onBack = { dynBassOpen = false },
                ) { ScLowfreqGroupDetail(viewModel) }
                // 机架：脚本机架从设置页迁来这里，页头不放开关
                // （总闸在音效库「机架」卡片上，与压限器/混响一致）
                rackOpen -> ScEffectDetailPage(
                    title = stringResource(R.string.effect_rack),
                    subtitle = stringResource(R.string.home_sub_rack),
                    enabled = scriptEnabled,
                    onEnabledChange = viewModel::setScriptEffectEnabled,
                    onBack = { rackOpen = false },
                ) {
                    ScRackBody(
                        viewModel = viewModel,
                        onOpenEditor = {
                            scriptEditorBlank = false
                            scriptEditorOpen = true
                        },
                        onOpenBlankEditor = {
                            scriptEditorBlank = true
                            scriptEditorOpen = true
                        },
                    )
                }
                // 混响组：卷积 + 算法两张槽卡在同一页，
                // 页头不放开关（与压限器一致）—— 总闸在音效库的「混响」卡片上
                else -> ScEffectDetailPage(
                    title = stringResource(R.string.effect_reverb),
                    subtitle = stringResource(R.string.home_sub_reverb),
                    onBack = { reverbOpen = false },
                ) { ScReverbGroupDetail(viewModel) }
            }
        }
    } else {
    // U6 修正：U5 曾把 ScTabBar 塞进 weight Box 内部——Box 子项层叠导致 Tab 条叠在左上角。
    // 现按设计稿改为 Box 单层：内容滚动列 + Tab 浮层 align 底部（避开手势条）。
    Box(
        modifier = Modifier
            .fillMaxSize()
            // `statusBarsPadding` **必须留在这一层**：
            // 移到缩放层内部的 `BoxWithConstraints` 上会完全失效（页头直接压到状态栏上）。
            // 留在这里的副作用是「缩放 <100% 时页头离状态栏更近」——因为留白按未缩放 px
            // 计算、内容被缩小后整体上移。这是缩小的正常结果，不是重叠。
            .statusBarsPadding()  // 星云贴合：页头不顶状态栏（原版遗留缺陷，U1 验收发现）
    ) {
        // 宽屏（>560dp，平板/折叠屏）内容居中限宽，避免整行被拉得过长；
        // 手机宽度 <=560dp 时 contentWidth == maxWidth，与改版前完全一致。
    // 界面缩放：autoScale(按 440dp 基准自动算)
    // × 粗调 × 微调，最终夹在 0.68~1.69，与 早期定制版 的 UIScaleManager 同口径。
    val uiScale by viewModel.uiScale.collectAsStateWithLifecycle()
    val uiFineScale by viewModel.uiFineScale.collectAsStateWithLifecycle()
    // **用短边而不是屏宽**：早期定制版 原公式按屏宽算，
    // 那是竖屏假设。横屏时屏宽 973dp ÷ 440 = 2.2 → 被 clamp 到上限 1.3 →
    // 整个 UI 放大 130%，字号与控件全部撑爆（真机横屏实测）。
    // 改用「短边」：竖屏短边=宽（440 → 100%），横屏短边=高（440 → 同样 100%），
    // 旋转屏幕时缩放不再跳变。
    val cfg = LocalConfiguration.current
    val minSideDp = minOf(cfg.screenWidthDp, cfg.screenHeightDp).toFloat()
    val autoScale = (minSideDp / 440f).coerceIn(0.85f, 1.3f)
    val totalScale = (autoScale * uiScale * uiFineScale).coerceIn(0.68f, 1.69f)
    // 底部栏自适应（观感 + 功耗）：
    // - 有滚动内容可能压到栏下（maxValue - value > 1px）：真 backdrop 毛玻璃
    //   （把内容树录进 GraphicsLayer 做 24dp 模糊，防止文字/卡片透上来）；
    // - 到最底 / 短页面无内容重合（或毛玻璃关）：不录制整树，改用全局静态玻璃采样。
    val appearanceSnapshot = mainGlassAppearance
    val glassOn = mainGlassOn
    val cardConfig by EffectCardPrefs.state.collectAsStateWithLifecycle()
    val pageListState = rememberLazyListState()
    val contentBackdrop = pageContentBackdrop
    // 底部玻璃导航：上滑浏览时收成当前 Tab 的圆形胶囊，下滑/点击圆形重新展开。
    var tabBarFolded by remember { mutableStateOf(false) }
    LaunchedEffect(pageListState) {
        var lastPos = 0
        snapshotFlow {
            pageListState.firstVisibleItemIndex * 100_000 + pageListState.firstVisibleItemScrollOffset
        }.collect { pos ->
            if (pos > lastPos + 24) tabBarFolded = true
            else if (pos < lastPos - 24) tabBarFolded = false
            lastPos = pos
        }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(
                // layerBackdrop 按 glassOn 挂载（用户开关毛玻璃时才切换，不随滚动抖动），
                // 避免滚动时「到底/离底」导致 useTrueBackdrop 频繁切换 → GraphicsLayer 反复重建录制。
                if (glassOn) {
                    Modifier.layerBackdrop(contentBackdrop)
                } else {
                    Modifier
                },
            ),
    ) {
    ScUiScaleLayer(totalScale = totalScale) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            // 横屏修复：原固定 560dp 上限只考虑了平板/折叠屏，没考虑**手机横屏**——
            // 本机横屏 973dp 宽被压到 57%，两侧各留 200dp+ 空白（真机截图实证）。
            // 横屏放宽到 840dp：既不让内容被压窄，也不至于在大屏上无限拉伸。
            val contentWidth = minOf(maxWidth, if (maxWidth > maxHeight) 840.dp else 560.dp)
            // 警示横幅 collect 在 LazyColumn 前（BoxWithConstraints 是 Composable 作用域）；
            // LazyColumn 内按「非 null」条件加 item，避免 null 时「空 item」占 spacedBy 空隙（标题下留白异常）。
            val captureBroken by viewModel.captureBrokenWarning.collectAsStateWithLifecycle()
            val selfAudioWarn by viewModel.selfAudioWarning.collectAsStateWithLifecycle()
            val outputStalledMsg by viewModel.outputStalled.collectAsStateWithLifecycle()
            LazyColumn(
                modifier = Modifier
                    .width(contentWidth)
                    .align(Alignment.TopCenter)
                    .fillMaxHeight(),
                state = pageListState,
                // 原 Column 为 padding(16) + padding(bottom=92)：内容四周边距 16，底部再预留 Tab 浮层 92
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 108.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {

            item(key = "header") {
            // ---- U1 样板换肤：页头（设计稿 phead：标题 + 引擎状态星云徽标 + 头像）----
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AdaptiveTextScope {
                    Column {
                        Text(
                            text = when (page) {
                                0 -> stringResource(R.string.home_page_effects)
                                1 -> stringResource(R.string.home_page_presets)
                                else -> stringResource(R.string.home_page_mine)
                            },
                            fontSize = ScType.S22,
                            fontWeight = FontWeight.Bold,
                            color = adaptiveText(ScAdaptiveRole.Main),
                        )
                        Text(
                            // 副标题与实际内容对齐：
                            // "我的"页原写「设备 · 引擎健康 · 设置」——但那两张卡早已迁到音效库顶部，
                            // 页面里实际是设置/隐私/Capture/诊断；首页那个用了半角句点，与其它两页
                            // 的「·」分隔符不一致，一并统一。
                            text = when (page) {
                                0 -> stringResource(R.string.home_page_effects_sub)
                                1 -> stringResource(R.string.home_page_presets_sub)
                                else -> stringResource(R.string.home_page_mine_sub)
                            },
                            fontSize = ScType.S12,
                            color = adaptiveText(ScAdaptiveRole.Sub),
                        )
                    }
                }
                // 2026-12-16：右上「ROM 深度适配」胶囊已移除（用户裁定无实际意义）
            }
            }

            // ---- 投影失效警示：capture read 恒负 → 引擎自动
            //      止损停机 → TakeoverController 回滚接管挂警示 → 此处呈现 + 一键重新授权。
            //      此前 captureBrokenWarning 无 UI 消费，静音/直出全靠用户耳朵发现。----
            if (captureBroken != null) {
                item(key = "captureBroken") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ScColors.Danger.copy(alpha = 0.10f), RoundedCornerShape(12.dp)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = captureBroken ?: "",
                            modifier = Modifier.weight(1f),
                            fontSize = ScType.S13,
                            lineHeight = 18.sp,
                            color = ScColors.Danger,
                        )
                        TextButton(onClick = {
                            viewModel.clearCaptureBrokenWarning()
                            startAudioByMode()
                        }) {
                            Text(stringResource(R.string.home_reauth), fontSize = ScType.S13, color = ScColors.Primary)
                        }
                    }
                }
                }
            }

            // ---- 自身播放权限自愈警示：ZTE 后台音频治理把
            //      本 app 置 PLAY_AUDIO=deny → 输出轨 -inf → 全链死寂。自愈探针已自动
            //      恢复，此处告知 + 引导电池白名单。----
            if (selfAudioWarn != null) {
                item(key = "selfAudioWarn") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ScColors.Warn.copy(alpha = 0.10f), RoundedCornerShape(12.dp)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = selfAudioWarn ?: "",
                            modifier = Modifier.weight(1f),
                            fontSize = ScType.S13,
                            lineHeight = 18.sp,
                            color = ScColors.Warn,
                        )
                        TextButton(onClick = { viewModel.clearSelfAudioWarning() }) {
                            Text(stringResource(R.string.common_got_it), fontSize = ScType.S13, color = ScColors.Primary)
                        }
                    }
                }
                }
            }

            // ---- 输出流停摆警示：看门狗重建失败此前
            //      完全静默（22 分钟零日志零感知）。非 null = 重建未成功，自动重试中。----
            if (outputStalledMsg != null) {
                item(key = "outputStalled") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ScColors.Danger.copy(alpha = 0.10f), RoundedCornerShape(12.dp)),
                ) {
                    Text(
                        text = outputStalledMsg ?: "",
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        fontSize = ScType.S13,
                        lineHeight = 18.sp,
                        color = ScColors.Danger,
                    )
                }
                }
            }

            // ---- 夜间保活：被系统终止警示横幅已撤除（U9p7：NX733J 专属病灶文案对其他机型
            //      用户有歧义，指示去掉）。系统终止后即普通 Idle 态，用户点电源键
            //      重新开启即可；systemKilledUnacked 标记与服务端检测逻辑保留不动。----

            // （Loopback 不可用对话框、电池豁免对话框、DisposableEffect 已移到 LazyColumn 外）

            // ---- U4 页面分发：主页(P1)保留启停/引擎/音效区；特权/诊断/设置/说明迁 P5 我的（ScProfileScreen） ----
            when (page) {
                0 -> {
                    item(key = "deviceHealth") {
                    // U9a：设备卡（Running pill+电源启停+引擎副文本迁入）+引擎健康卡；引擎运行中卡退役
                    ScDeviceHealthCards(viewModel = viewModel, onToggleCapture = {
                        if (viewModel.isRunning) {
                            viewModel.stopCapture()
                        } else if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
                            PackageManager.PERMISSION_GRANTED
                        ) {
                            startAudioByMode()
                        } else {
                            recordLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    })
                    }

                    // U9p7：采集断链警示横幅撤除（用户指示「不显示」——蓝牙归因
                    // 已被实测证伪，真因未明前不出猜测性文案）。保险丝回滚逻辑保留在 ViewModel，
                    // 静默回退直出，恢复后静默回归接管。
                    if (engineState is EngineState.Failed) {
                        item(key = "engineFailed") {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = stringResource(R.string.home_start_fail),
                                modifier = Modifier.padding(14.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        }
                    }

                    p1LibraryItems(
                        viewModel = viewModel,
                        config = cardConfig,
                        onLongPressCard = { cardEditorOpen = true },
                        onOpenVocal = { vocalOpen = true },
                        onOpenReverb = { reverbOpen = true },
                        onOpenEq = { eqOpen = true },
                        onOpenBand = { bandOpen = true },
                        onOpenWidth = { widthOpen = true },
                        onOpenLimiter = { limiterOpen = true },
                        onOpenDynBass = { dynBassOpen = true },
                        onOpenRack = { rackOpen = true },
                        onOpenVs = { vsOpen = true },
                    )
                }
                1 -> item(key = "favorites") { ScFavoritesScreen(viewModel = viewModel, onOpenEq = { eqOpen = true }) }
                2 -> profileItems(viewModel)
            }

            // U4：特权框架卡/实时仪表卡/诊断卡/内录机制说明卡已迁 P5 我的屏（ScProfileScreen/ScDiagSection/ScSettingsSection）
            }   // LazyColumn（内容）

            // ---- Loopback 不可用 → 告知原因并可切换平替模式（Dialog，移出 LazyColumn）----
            val lbUnsupported by viewModel.loopbackUnsupported.collectAsStateWithLifecycle()
            lbUnsupported?.let { msg ->
                ScAlertDialog(
                    onDismissRequest = { viewModel.dismissLoopbackUnsupported() },
                    title = { Text(stringResource(R.string.home_loopback_unavailable)) },
                    text = { Text(msg, style = MaterialTheme.typography.bodySmall) },
                    confirmButton = {
                        TextButton(onClick = { viewModel.confirmUseMpMode() }) {
                            Text(stringResource(R.string.home_switch_to_mp))
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { viewModel.dismissLoopbackUnsupported() }) {
                            Text(stringResource(R.string.home_not_now))
                        }
                    },
                )
            }

            // ---- 电池优化豁免引导（Dialog，移出 LazyColumn）----
            val batteryIgnored by viewModel.batteryIgnored.collectAsStateWithLifecycle()
            var batteryDlgDismissed by rememberSaveable { mutableStateOf(false) }
            if (!batteryIgnored && !batteryDlgDismissed) {
                ScAlertDialog(
                    onDismissRequest = { batteryDlgDismissed = true },
                    title = { Text(stringResource(R.string.home_battery_title)) },
                    text = {
                        Text(
                            text = stringResource(R.string.home_battery_msg),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            batteryDlgDismissed = true
                            viewModel.requestIgnoreBatteryOptimization()
                        }) { Text(stringResource(R.string.home_battery_exempt)) }
                    },
                    dismissButton = {
                        TextButton(onClick = { batteryDlgDismissed = true }) { Text(stringResource(R.string.home_battery_later)) }
                    },
                )
            }
            // 从系统设置回来时重检（副作用，移出 LazyColumn）
            DisposableEffect(Unit) {
                val obs = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        viewModel.refreshBatteryState()
                        viewModel.refreshPrivilege()
                    }
                }
                lifecycleOwner.lifecycle.addObserver(obs)
                onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
            }
        }       // BoxWithConstraints（宽屏限宽）
    }   // 结束 ScUiScaleLayer（界面缩放）
    }
        ScTabBar(
            selected = page,
            onSelect = {
                tabBarFolded = false
                page = it
            },
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding(),
            contentBackdrop = if (glassOn) contentBackdrop else null,
            folded = tabBarFolded,
            onExpand = { tabBarFolded = false },
        )
        // 双后端提示：底部浮层（不占内容流，避免污染设备卡布局）
        // 切换提示 6s 自动收起；「均不可用」必须常驻，由用户手动关闭。
        val backendNotice by viewModel.backendNotice.collectAsStateWithLifecycle()
        LaunchedEffect(backendNotice) {
            val n = backendNotice ?: return@LaunchedEffect
            if (!n.contains("均不可用")) {
                delay(6_000)
                viewModel.dismissBackendNotice()
            }
        }
        AnimatedVisibility(
            visible = backendNotice != null,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 16.dp)
                .padding(bottom = 96.dp), // 避开 Tab 浮层
        ) {
            ScCard {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = backendNotice ?: "",
                        fontSize = ScType.S12,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = stringResource(R.string.common_got_it),
                        fontSize = ScType.S12,
                        color = ScColors.Primary,
                        modifier = Modifier
                            .clickable { viewModel.dismissBackendNotice() }
                            .padding(6.dp),
                    )
                }
            }
        }
    }
    }
    ScGlassDialogHost(
        controller = glassDialogController,
        backdrop = if (detailLayerVisible) LocalLiquidGlassBackdrop.current else pageContentBackdrop,
        modifier = Modifier.fillMaxSize(),
    )
    } // wrapper Box
    } // CompositionLocalProvider
}

@OptIn(ExperimentalFoundationApi::class)
private fun LazyListScope.p1LibraryItems(
    viewModel: MainViewModel,
    config: EffectCardConfig,
    onLongPressCard: () -> Unit,
    onOpenVocal: () -> Unit,
    onOpenReverb: () -> Unit,
    onOpenEq: () -> Unit,
    onOpenBand: () -> Unit,
    onOpenWidth: () -> Unit,
    onOpenLimiter: () -> Unit,
    onOpenDynBass: () -> Unit,
    onOpenRack: () -> Unit,
    onOpenVs: () -> Unit,
) {
    // LazyListScope 扩展非 Composable，各卡片状态在各自 item 内部收集（惰性：不可见项不订阅/不重组）。
    // 原顶部收集的 engineState/eqEnabled/bassGain/trebleGain/compressorEnabled/multibandEnabled/stats/
    // diffSurroundEnabled 为孤儿 collect（本函数内未使用），一并移除。
    item(key = "gainKnobs") {
        val context = LocalContext.current
        val inputGain by viewModel.inputGain.collectAsStateWithLifecycle()
        val balance by viewModel.balance.collectAsStateWithLifecycle()
        val outputGain by viewModel.outputGain.collectAsStateWithLifecycle()

        // ---- U8 增益与平衡（用户手绘稿：三拟物旋钮横排，置于引擎运行卡正下方） ----
        ScCard(modifier = Modifier.fillMaxWidth()) {
            // 响应式：三旋钮原为固定 104dp + 24dp 间距，共需 380dp；
            // 窄屏（360dp 级）会把最后一个旋钮挤成 1 字宽 → 「声道平衡」竖排。
            // 按可用宽度反算旋钮尺寸与间距，本机宽度足够时仍为 104dp（外观零变化）。
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val spacing = if (maxWidth < 360.dp) 6.dp else 24.dp
                val knobSize = ((maxWidth - 20.dp - spacing * 2 - 4.dp) / 3f)
                    .coerceIn(72.dp, 104.dp).value.toInt()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(spacing, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                ScKnob(
                    label = stringResource(R.string.home_knob_input_gain),
                    value = inputGain,
                    min = 0f,
                    max = 2f,
                    sizeDp = knobSize,
                    textScale = 0.6f,
                    format = { "%.2f×".format(it) },
                    // >1.0 即为正增益，叠加链路易逼近满刻度 → 过载视觉预警
                    overloadFrom = 1.0f,
                    // 双击归位到 0dB
                    resetValue = 1.0f,
                    onValueChange = viewModel::setInputGain,
                )
                ScKnob(
                    label = stringResource(R.string.home_knob_output_gain),
                    value = outputGain,
                    min = 0f,
                    // 0~2×：输出级基准现为 0 dB（AudioEngine.OUTPUT_MAKEUP_DB）
                    max = AudioEngine.OUTPUT_GAIN_MAX,
                    sizeDp = knobSize,
                    textScale = 0.6f,
                    // 显示倍数：内建基准不进这个数（0.00×=静音，1.00×=基准+0 dB）
                    format = { "%.2f×".format(it) },
                    // 阈值取 +2dB（10^(2/20) ≈ 1.259）。
                    // 输出级小幅正增益属正常操作（补偿录音偏小的曲目），到 +2dB 才提示，
                    // 避免 1.0x 刚往上一点就亮红框、把正常调整也标成问题。
                    overloadFrom = 1.259f,
                    // 双击归位到 0dB
                    resetValue = 1.0f,
                    onValueChange = viewModel::setOutputGain,
                )
                // 声道平衡：左右标签贴弧条末端（U8f，弧 -225°/45° 端点在左下/右下）
                Box(modifier = Modifier.padding(horizontal = 2.dp)) {
                    ScKnob(
                        label = stringResource(R.string.home_knob_balance),
                        value = balance,
                        min = -1f,
                        max = 1f,
                        bipolar = true,
                        sizeDp = knobSize,
                        textScale = 0.6f,
                        format = { bal ->
                            when {
                                bal < -0.05f -> context.getString(R.string.home_balance_left, -bal * 100)
                                bal > 0.05f -> context.getString(R.string.home_balance_right, bal * 100)
                                else -> context.getString(R.string.home_balance_center)
                            }
                        },
                        onDoubleTap = { viewModel.setBalance(0f) },
                        onValueChange = viewModel::setBalance,
                    )
                    Text(
                        text = stringResource(R.string.home_side_left),
                        fontSize = ScType.S10,
                        color = ScColors.TextSub,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 10.dp, bottom = 19.dp),
                    )
                    Text(
                        text = stringResource(R.string.home_side_right),
                        fontSize = ScType.S10,
                        color = ScColors.TextSub,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 10.dp, bottom = 19.dp),
                    )
                }
                }
            }
        }

        // U4：效果预设按钮行退役——场景组合卡（P4 收藏屏）承载「内置+自定义快照+保存当前」
    }   // item("gainKnobs") 结束

    item(key = "effectsTitle") {
        // ---- 音效：参量均衡器 ----
        AdaptiveTextScope {
            Text(
                text = stringResource(R.string.home_section_effects),
                style = MaterialTheme.typography.titleSmall,
                color = adaptiveText(ScAdaptiveRole.Main),
            )
        }
    }

    // 音效卡网格：按用户偏好（EffectCardPrefs）动态排序 + 隐藏，每 2 张一行；
    // 长按卡片 2 秒进入「排序与隐藏」设置页。
    val visibleCards = config.order.filter { it !in config.hidden }
    visibleCards.chunked(2).forEachIndexed { rowIdx, rowCards ->
        item(key = "effectRow_$rowIdx") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                rowCards.forEach { id ->
                    EffectCardForId(
                        id = id,
                        viewModel = viewModel,
                        onOpenVocal = onOpenVocal,
                        onOpenReverb = onOpenReverb,
                        onOpenEq = onOpenEq,
                        onOpenBand = onOpenBand,
                        onOpenWidth = onOpenWidth,
                        onOpenLimiter = onOpenLimiter,
                        onOpenDynBass = onOpenDynBass,
                        onOpenRack = onOpenRack,
                        onOpenVs = onOpenVs,
                        onLongPress = onLongPressCard,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (rowCards.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }

    // （输入增益/声道平衡/输出增益已迁引擎卡下旋钮卡，U8；限幅器已迁详情页，U7b）
    // （U9k：A/B 标尺说明迁各效果详情页头部、峰值保护说明迁限幅器详情——音效库列表底部小字清空）
    // （算法混响 FDN / 立体声宽度参数已迁各自详情页，U7）
    // （U9m：静音门限滑块迁限幅器详情页下方——门限与输出链收口同属一处）

    item(key = "takeoverError") {
        val takeoverError by viewModel.takeoverError.collectAsStateWithLifecycle()
        takeoverError?.let { error ->
            Text(
                text = error,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.clickable { viewModel.clearTakeoverError() },
            )
        }
    }
}

/** 音效卡按 id 分发（动态排序/隐藏后各卡仍各自订阅自己的启停状态） */
@Composable
private fun EffectCardForId(
    id: EffectCardId,
    viewModel: MainViewModel,
    onOpenVocal: () -> Unit,
    onOpenReverb: () -> Unit,
    onOpenEq: () -> Unit,
    onOpenBand: () -> Unit,
    onOpenWidth: () -> Unit,
    onOpenLimiter: () -> Unit,
    onOpenDynBass: () -> Unit,
    onOpenRack: () -> Unit,
    onOpenVs: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val title = stringResource(id.titleRes)
    val subtitle = stringResource(id.subtitleRes)
    when (id) {
        EffectCardId.COMPRESSOR -> {
            val enabled by viewModel.compressorSectionEnabled.collectAsStateWithLifecycle()
            ScEffectCard(
                title = title, subtitle = subtitle, icon = id.icon, enabled = enabled,
                onClick = onOpenBand,
                onToggle = { viewModel.setCompressorSectionEnabled(!enabled) },
                onLongPress = onLongPress, modifier = modifier,
            )
        }
        EffectCardId.LIMITER -> {
            val enabled by viewModel.limiterEnabled.collectAsStateWithLifecycle()
            ScEffectCard(
                title = title, subtitle = subtitle, icon = id.icon, enabled = enabled,
                onClick = onOpenLimiter,
                onToggle = { viewModel.setLimiterEnabled(!enabled) },
                onLongPress = onLongPress, modifier = modifier,
            )
        }
        EffectCardId.REVERB -> {
            val enabled by viewModel.reverbSectionEnabled.collectAsStateWithLifecycle()
            ScEffectCard(
                title = title, subtitle = subtitle, icon = id.icon, enabled = enabled,
                onClick = onOpenReverb,
                onToggle = { viewModel.setReverbSectionEnabled(!enabled) },
                onLongPress = onLongPress, modifier = modifier,
            )
        }
        EffectCardId.WIDTH -> {
            val enabled by viewModel.stereoWidthEnabled.collectAsStateWithLifecycle()
            ScEffectCard(
                title = title, subtitle = subtitle, icon = id.icon, enabled = enabled,
                onClick = onOpenWidth,
                onToggle = { viewModel.setStereoWidthEnabled(!enabled) },
                onLongPress = onLongPress, modifier = modifier,
            )
        }
        EffectCardId.LOWFREQ -> {
            val enabled by viewModel.lowfreqSectionEnabled.collectAsStateWithLifecycle()
            ScEffectCard(
                title = title, subtitle = subtitle, icon = id.icon, enabled = enabled,
                onClick = onOpenDynBass,
                onToggle = { viewModel.setLowfreqSectionEnabled(!enabled) },
                onLongPress = onLongPress, modifier = modifier,
            )
        }
        EffectCardId.EQ -> {
            val enabled by viewModel.eqSectionEnabled.collectAsStateWithLifecycle()
            ScEffectCard(
                title = title, subtitle = subtitle, icon = id.icon, enabled = enabled,
                onClick = onOpenEq,
                onToggle = { viewModel.setEqSectionEnabled(!enabled) },
                onLongPress = onLongPress, modifier = modifier,
            )
        }
        EffectCardId.SURROUND -> {
            val enabled by viewModel.surroundMaster.collectAsStateWithLifecycle()
            ScEffectCard(
                title = title, subtitle = subtitle, icon = id.icon, enabled = enabled,
                onClick = onOpenVs,
                onToggle = { viewModel.setSurroundMaster(!enabled) },
                onLongPress = onLongPress, modifier = modifier,
            )
        }
        EffectCardId.RACK -> {
            val enabled by viewModel.scriptEffectEnabled.collectAsStateWithLifecycle()
            ScEffectCard(
                title = title, subtitle = subtitle, icon = id.icon, enabled = enabled,
                onClick = onOpenRack,
                onToggle = { viewModel.setScriptEffectEnabled(!enabled) },
                onLongPress = onLongPress, modifier = modifier,
            )
        }
        EffectCardId.VOCAL -> {
            val enabled by viewModel.vocalSectionEnabled.collectAsStateWithLifecycle()
            ScEffectCard(
                title = title, subtitle = subtitle, icon = id.icon, enabled = enabled,
                onClick = onOpenVocal,
                onToggle = { viewModel.setVocalSectionEnabled(!enabled) },
                onLongPress = onLongPress, modifier = modifier,
            )
        }
    }
}

// U4：ScScreens.kt 的 ScSettingsSection（P5 设置段）也要用，同包跨文件可见
enum class AppPickMode { EXCLUDE, TAKEOVER }

@Composable
internal fun AppPickDialog(
    viewModel: MainViewModel,
    mode: AppPickMode,
    excluded: Set<String>,
    takeover: Set<String>,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    // 按「有启动入口」过滤（预装媒体 app 如抖音极速版带 FLAG_SYSTEM，不能按系统标记排除）
    val apps = remember {
        runCatching {
            context.packageManager.getInstalledPackages(0)
                .mapNotNull { info ->
                    val appInfo = info.applicationInfo ?: return@mapNotNull null
                    // 跳过自身（防回环已在引擎侧强制排除；接管自身 = 自静音事故）
                    if (appInfo.packageName == context.packageName) return@mapNotNull null
                    (appInfo.loadLabel(context.packageManager) as? String)?.let { it to appInfo.packageName }
                }
                .filter { (_, pkg) -> context.packageManager.getLaunchIntentForPackage(pkg) != null }
                .sortedBy { it.first }
        }.getOrDefault(emptyList())
    }

    ScAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (mode == AppPickMode.TAKEOVER) stringResource(R.string.home_pick_takeover_title)
                else stringResource(R.string.home_pick_exclude_title),
            )
        },
        text = {
            if (apps.isEmpty()) {
                Text(stringResource(R.string.home_pick_empty))
            } else {
                LazyColumn(modifier = Modifier.height(360.dp)) {
                    items(apps, key = { it.second }) { (label, pkg) ->
                        val checked = if (mode == AppPickMode.TAKEOVER) pkg in takeover else pkg in excluded
                        val conflict = if (mode == AppPickMode.TAKEOVER) pkg in excluded else pkg in takeover
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (mode == AppPickMode.TAKEOVER) viewModel.toggleTakeover(pkg)
                                    else viewModel.toggleExcluded(pkg)
                                },
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = checked, onCheckedChange = null)
                            Column {
                                Text(label, fontSize = ScType.S14)
                                if (conflict) {
                                    Text(
                                        text = stringResource(
                                            R.string.home_pick_conflict,
                                            stringResource(
                                                if (mode == AppPickMode.TAKEOVER) R.string.home_pick_conflict_exclude
                                                else R.string.home_pick_conflict_takeover,
                                            ),
                                        ),
                                        fontSize = ScType.S11,
                                        color = MaterialTheme.colorScheme.tertiary,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(if (mode == AppPickMode.TAKEOVER) R.string.home_pick_done_takeover else R.string.home_pick_done_exclude))
            }
        },
    )
}
