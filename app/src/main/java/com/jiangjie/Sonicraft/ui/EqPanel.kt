/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * 部分交互与布局参照作者本人维护的定制分支。
 */
package com.jiangjie.Sonicraft.ui

import com.jiangjie.Sonicraft.ui.theme.ScDecorative
import com.jiangjie.Sonicraft.R
import com.jiangjie.Sonicraft.ui.components.ScKnob
import com.jiangjie.Sonicraft.ui.components.scNoRippleClick
import com.jiangjie.Sonicraft.ui.theme.ScColors
import com.jiangjie.Sonicraft.ui.theme.ScType
import com.jiangjie.Sonicraft.ui.theme.ScPalette
import com.jiangjie.Sonicraft.ui.theme.ScStatus
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.background
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalMinimumInteractiveComponentEnforcement
import androidx.compose.material3.MaterialTheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jiangjie.Sonicraft.EqMath
import com.jiangjie.Sonicraft.MainViewModel
import kotlinx.coroutines.isActive
import kotlin.math.roundToInt
import com.jiangjie.Sonicraft.ui.components.ScAlertDialog

/**
 * 多段 EQ 一体化面板（U9n GEQ 退役，仅 PEQ）：
 * 上区 = 手绘曲线编辑区（横轴频点、纵轴 ±12dB、1dB 步进网格；手指划过连续设置
 *        各频点增益，跳过的 band 按线性插值填充；曲线实时更新）；
 * 下区 = 选中段迷你旋钮（Q/G/F，Pro-Q 式就近调节）。
 * 曲线与旋钮同源（eqBandGains）实时联动。
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun MultiBandEqPanel(viewModel: MainViewModel, modifier: Modifier = Modifier) {
    val eqEnabled by viewModel.eqEnabled.collectAsStateWithLifecycle()
    val eqMode by viewModel.eqMode.collectAsStateWithLifecycle()
    val eqBandGains by viewModel.eqBandGains.collectAsStateWithLifecycle()
    val eqBandQs by viewModel.eqBandQs.collectAsStateWithLifecycle()
    val eqPreGainDb by viewModel.eqPreGainDb.collectAsStateWithLifecycle()
    val eqBandFreqs by viewModel.eqBandFreqs.collectAsStateWithLifecycle()
    val eqUserPresets by viewModel.eqUserPresets.collectAsStateWithLifecycle()
    val eqBandTypes by viewModel.eqBandTypes.collectAsStateWithLifecycle()
    var showSaveDialog by remember { mutableStateOf(false) }
    var presetName by remember { mutableStateOf("") }
    // AutoEq 耳机修正（粘贴 ParametricEQ.txt 一键应用）
    // 成功提示用品牌色、失败用红：此前所有提示都是红色，成功也像报错
    // 文件导入来源名：非空时应用成功后自动存为该名字的预设（粘贴导入为 null，不污染预设库）
    var draggingBand by remember { mutableStateOf(-1) }
    var selectedBand by remember { mutableStateOf(0) }
    // 手绘防误触锁（参照 早期定制版 GraphicEqPanel 的锁定思路）：锁定后曲线区禁用
    // 手势，滚动页面经过时不会误改增益；只锁手绘，Q/频率/pre-gain 滑条仍可用
    var eqLocked by rememberSaveable { mutableStateOf(false) }
    // 数字精确输入（对齐 早期定制版 标签点击弹对话框）：q / bandgain / freq / bands
    var numEditField by remember { mutableStateOf<String?>(null) }
    var numEditValue by remember { mutableStateOf("") }
    // EQ 实时频谱衬底（Pro-Q 式双层）：帧循环拉取 2048 floats（前 1024=入口谱、
    // 后 1024=出口谱，逐 bin dB）。引擎 Running 有实测数据，否则 -60 全静默不可见。
    // tick 驱动手绘 Canvas 逐帧重绘（与电平表同模式）
    val specIn = remember { FloatArray(1024) { -60f } }
    val specOut = remember { FloatArray(1024) { -60f } }
    var specTick by remember { mutableStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        while (isActive) {
            androidx.compose.runtime.withFrameNanos { }
            viewModel.eqSpectrum()?.let {
                if (it.size >= 2048) {
                    System.arraycopy(it, 0, specIn, 0, 1024)
                    System.arraycopy(it, 1024, specOut, 0, 1024)
                    specTick++
                }
            }
        }
    }
    // 段数变化时夹紧选中段（防越界残留；夹紧而非归 0——＋段后保持指向新末段，
    // 否则「＋段→－段」会误删第 1 段）
    androidx.compose.runtime.LaunchedEffect(eqMode) {
        if (selectedBand >= eqMode) selectedBand = eqMode - 1
    }
    // 频点一旦无序（AutoEq 导入/老数据），F 旋钮的邻频限幅会算出空区间：进入时稳定排序一次
    androidx.compose.runtime.LaunchedEffect(Unit) {
        runCatching { viewModel.sortEqBandsIfNeeded() }
    }
    // 曲线/刻度直接用真实段频率（含 AutoEq 导入与自定义段数的任意频率）——
    // 原 freqTable(eqMode) 在导入非档位频率时会画错轴（潜在错位，段数泛化后必现）
    val freqs = eqBandFreqs
    val bands = freqs.size
    // 调试轴控件开关：默认隐藏，连点「选中段 N」8 次切换显隐。
    // 声明在 Column 之外——轴控件行本身在段数 Row 之后，需要同一作用域。
    // 仅 BuildConfig.DEBUG 可开：release 包连点也无效，用户永远看不到开发期旋钮。
    var showAxisDebug by remember { mutableStateOf(false) }
    var axisTapCount by remember { mutableStateOf(0) }
    // 用 debuggable 标志而不是 BuildConfig：本工程未启用 buildConfig 代码生成。
    // release 包 flags 不含 FLAG_DEBUGGABLE → 连点无效，轴控件永不出现。
    val debugCtx = androidx.compose.ui.platform.LocalContext.current
    val debuggable = remember(debugCtx) {
        val flags = debugCtx.applicationInfo.flags
        (flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
    }
    val eqLegendIn = stringResource(R.string.eq_before)
    val eqLegendOut = stringResource(R.string.eq_after)
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // （U9p：锁定手绘+档位行下沉并入段数行——锁改小锁字符，省一整行）
        // 段数行（对齐 早期定制版 Bands 数字框 + 段增删）：段数任意 1~31（改段数
        // 重置为默认平直），+段在尾部按几何中点加段，−段删除选中段。
        // U9p：锁+档位下沉并入本行，全行标签 SpaceBetween 均匀分配。
        // U9p3：全 clickable Text（TextButton 默认 defaultMinSize 58dp×40dp——
        // 按钮边界≠文字边界，SpaceBetween 均匀分配到按钮、视觉间隙忽大忽小；
        // 40dp 高也是行间大留白元凶）+ 关 48dp 触摸目标强制 + fillMaxWidth。
        CompositionLocalProvider(LocalMinimumInteractiveComponentEnforcement provides false) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.eq_bands_count, eqMode),
                fontSize = ScType.S12,
                modifier = Modifier
                    .clickable { numEditValue = eqMode.toString(); numEditField = "bands" }
                    .padding(vertical = 4.dp),
            )
            Text(
                text = stringResource(R.string.eq_add_band),
                fontSize = ScType.S12,
                color = if (eqMode < 31) Color.Unspecified else ScPalette.Gray,
                modifier = Modifier
                    .clickable(enabled = eqMode < 31) {
                        selectedBand = eqMode  // 新段在尾部（旧段数=新末段 index）
                        viewModel.addEqBand()
                    }
                    .padding(vertical = 4.dp),
            )
            Text(
                text = stringResource(R.string.eq_remove_band),
                fontSize = ScType.S12,
                color = if (eqMode > 1) Color.Unspecified else ScPalette.Gray,
                modifier = Modifier
                    .clickable(enabled = eqMode > 1) { viewModel.removeEqBand(selectedBand) }
                    .padding(vertical = 4.dp),
            )
            // 手绘锁定开关：矢量锁图标（单色跟随 tint——emoji 锁是彩色黄，与面板单色系不合）；
            // 锁定=Lock 深红+红底胶囊高亮、未锁=LockOpen 灰；锁定时曲线不挂手势防误触。
            // 水平 padding 12dp 加宽点击区与胶囊底
            Icon(
                imageVector = if (eqLocked) Icons.Filled.Lock else Icons.Filled.LockOpen,
                contentDescription = if (eqLocked) stringResource(R.string.eq_lock_locked) else stringResource(R.string.eq_lock_unlock),
                tint = if (eqLocked) ScStatus.Error else ScColors.TextMuted,
                modifier = Modifier
                    .clickable { eqLocked = !eqLocked }
                    .then(
                        if (eqLocked) Modifier
                            .background(ScDecorative.EqLockRedBg, RoundedCornerShape(8.dp))
                        else Modifier,
                    )
                    .padding(horizontal = 12.dp, vertical = 4.dp)
                    .size(16.dp),
            )
            listOf(10, 15, 31).forEach { m ->
                Text(
                    text = if (eqMode == m) "● $m" else "$m",
                    fontSize = ScType.S12,
                    fontWeight = if (eqMode == m) androidx.compose.ui.text.font.FontWeight.Bold
                    else androidx.compose.ui.text.font.FontWeight.Normal,
                    modifier = Modifier
                        .clickable { viewModel.setEqMode(m) }
                        .padding(vertical = 4.dp),
                )
            }
            Text(
                text = stringResource(R.string.eq_selected_band, selectedBand + 1),
                fontSize = ScType.S12,
                modifier = Modifier.clickable(enabled = debuggable) {
                    axisTapCount++
                    if (axisTapCount >= 8) {
                        axisTapCount = 0
                        showAxisDebug = !showAxisDebug
                    }
                },
            )
        }
        }
        // 上区：手绘曲线编辑区（1dB 步进网格；划过连续设置，跳过段线性插值）。
        // 锁定时整个不挂 pointerInput（触摸穿透，滚动不误改）。
        if (showAxisDebug) {
        // 开发期频率轴范围微调（调 X 轴上下限）。**已收进调试模式**：默认不渲染，
        // 连点「选中段 N」8 次打开，release 包永不显示。
        CompositionLocalProvider(LocalMinimumInteractiveComponentEnforcement provides false) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Text(text = "<", fontSize = ScType.S11, modifier = Modifier.clickable { applyAxisTransform((axisLo + axisHi) / 2f, -80f, 1f, 300f) }.padding(horizontal = 10.dp, vertical = 2.dp))
            Text(text = "+", fontSize = ScType.S11, modifier = Modifier.clickable { applyAxisTransform((axisLo + axisHi) / 2f, 0f, 0.5f, 300f) }.padding(horizontal = 10.dp, vertical = 2.dp))
            Text(text = "view %.0fHz ~ %.1fkHz (tap=reset)".format(axisLo.toDouble(), (axisHi / 1000f).toDouble()), fontSize = ScType.S11, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.clickable { axisLo = 20f; axisHi = 20000f })
            Text(text = "-", fontSize = ScType.S11, modifier = Modifier.clickable { applyAxisTransform((axisLo + axisHi) / 2f, 0f, 2f, 300f) }.padding(horizontal = 10.dp, vertical = 2.dp))
            Text(text = ">", fontSize = ScType.S11, modifier = Modifier.clickable { applyAxisTransform((axisLo + axisHi) / 2f, 80f, 1f, 300f) }.padding(horizontal = 10.dp, vertical = 2.dp))
        }
        }
        }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(190.dp)
                .then(
                    if (eqLocked) {
                        Modifier
                    } else {
                        Modifier.pointerInput(bands) {
                    awaitEachGesture {
                        try {
                            val down = awaitFirstDown()
                            val w = size.width.toFloat()
                            val h = size.height.toFloat()
                            // Pro-Q 式双模交互：按在锚点列附近=抓节点（x→频率、y→增益，
                            // 松手即持久化）；其他区域=手绘划线（命中最近段，1dB 量化+
                            // 跳段插值）。频率/增益经 StateFlow .value 读最新值（手势块
                            // 内 Compose state 是启动快照，不可靠）
                            val fDown = xToFreq(down.position.x, w)
                            val nodeIdx = nearestBand(fDown, viewModel.eqBandFreqs.value)
                            val nodeX = freqToX(viewModel.eqBandFreqs.value.getOrElse(nodeIdx) { 1000f }, w)
                            val grabR = 28.dp.toPx()
                            if (kotlin.math.abs(down.position.x - nodeX) < grabR) {
                                // 节点拖拽模式
                                draggingBand = nodeIdx
                                selectedBand = nodeIdx
                                var dragIdx = nodeIdx
                                drag(down.id) { change ->
                                    change.consume()
                                    // U9n GEQ 退役：恒 PEQ，节点拖拽同时调频率+增益
                                    val fDrag = xToFreq(change.position.x, w).coerceIn(20f, 20000f)
                                    viewModel.setEqBandFreq(dragIdx, fDrag)
                                    viewModel.setEqBandGain(
                                        dragIdx,
                                        yToGainContinuous(change.position.y, h),
                                    )
                                    // 越界即交换（拖拽专用：允许大范围搬家，旋钮走限幅）
                                    val fsNow = viewModel.eqBandFreqs.value
                                    if (dragIdx > 0 && fDrag < fsNow.getOrElse(dragIdx - 1) { 0f }) {
                                        viewModel.swapEqBands(dragIdx, dragIdx - 1)
                                        dragIdx--
                                        selectedBand = dragIdx
                                        draggingBand = dragIdx
                                    } else if (dragIdx < fsNow.size - 1 &&
                                        fDrag > fsNow.getOrElse(dragIdx + 1) { 20000f }
                                    ) {
                                        viewModel.swapEqBands(dragIdx, dragIdx + 1)
                                        dragIdx++
                                        selectedBand = dragIdx
                                        draggingBand = dragIdx
                                    }
                                }
                            } else {
                                // 手绘划线模式
                                val b1 = nearestBand(fDown, viewModel.eqBandFreqs.value)
                                val g1 = quantGain(curveYToGain(down.position.y, h))
                                draggingBand = b1
                                selectedBand = b1
                                viewModel.setEqBandGain(b1, g1)
                                var lastB = b1
                                var lastY = down.position.y
                                drag(down.id) { change ->
                                    change.consume()
                                    val b2 = nearestBand(xToFreq(change.position.x, w), viewModel.eqBandFreqs.value)
                                    if (b2 == lastB) {
                                        viewModel.setEqBandGain(b2, quantGain(curveYToGain(change.position.y, h)))
                                    } else {
                                        val lo = minOf(lastB, b2)
                                        val hi = maxOf(lastB, b2)
                                        for (bb in lo..hi) {
                                            val t = (bb - lastB).toFloat() / (b2 - lastB).toFloat()
                                            val gy = lastY + (change.position.y - lastY) * t
                                            viewModel.setEqBandGain(bb, quantGain(curveYToGain(gy, h)))
                                        }
                                    }
                                    lastB = b2
                                    lastY = change.position.y
                                }
                            }
                        } finally {
                            draggingBand = -1
                        }
                    }
                }
                }
            ),
        ) {
            val tick = specTick  // 建立逐帧重绘依赖（频谱衬底 30~60fps 刷新）
            drawEqEditor(
                size.width, size.height, freqs, eqBandGains, draggingBand,
                eqBandQs, eqPreGainDb, eqBandTypes,
                selectedBand, specIn, specOut, eqLegendIn, eqLegendOut,
            )
        }
        // 对数频率刻度（20~20k 十档；曲线/滑条墙/频谱衬底共用同一真实轴）
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 2.dp)
                .height(18.dp),
        ) {
            drawIntoCanvas { c ->
                val paint = android.graphics.Paint().apply {
                    color = 0xFF888888.toInt(); textSize = 20f; isAntiAlias = true
                    textAlign = android.graphics.Paint.Align.CENTER
                }
                logTicks(axisLo, axisHi).forEach { f ->
                    c.nativeCanvas.drawText(
                        EqMath.label(f), freqToX(f, size.width.toFloat()), size.height - 4f, paint,
                    )
                }
            }
        }
        // 频点选择条（旋钮上方）：横向滑动浏览全部频点，点选即选中。
        // 分工：F 旋钮限幅在邻频之间（稳定微调）；曲线拖拽越界才交换（大范围搬家）。
        val bandListState = rememberLazyListState()
        androidx.compose.runtime.LaunchedEffect(selectedBand) {
            if (selectedBand >= 0 && bands > 0) {
                runCatching {
                    bandListState.animateScrollToItem(selectedBand.coerceIn(0, bands - 1))
                }
            }
        }
        LazyRow(
            state = bandListState,
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items(bands) { i ->
                val f = freqs.getOrElse(i) { 1000f }
                val sel = i == selectedBand
                Box(
                    modifier = Modifier
                        .height(30.dp)
                        .clip(RoundedCornerShape(15.dp))
                        .background(if (sel) kBandColors[i % kBandColors.size] else ScColors.Inset)
                        .clickable { selectedBand = i }
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = EqMath.label(f),
                        fontSize = ScType.S11,
                        color = if (sel) Color.White else ScColors.TextMain,
                    )
                }
            }
        }

        // 阶段 3：选中段迷你旋钮（未锁定时显示——Pro-Q 式就近调节；U9n GEQ 退役后恒显）
        if (selectedBand >= 0 && !eqLocked) {
            Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.Bottom,
        ) {
                val bandColor = kBandColors[selectedBand % kBandColors.size]
                ScKnob(
                    stringResource(R.string.eq_knob_q), eqBandQs.getOrElse(selectedBand) { 1f }, 0.1f, 8f, signed = false,
                    modifier = Modifier.weight(1f), sizeDp = 88,
                    onLabelTap = { numEditValue = "%.2f".format(eqBandQs.getOrElse(selectedBand) { 1f }); numEditField = "q" },
                ) { viewModel.setEqBandQ(selectedBand, it) }
                ScKnob(
                    stringResource(R.string.eq_knob_g), eqBandGains.getOrElse(selectedBand) { 0f }, -12f, 12f,
                    modifier = Modifier.weight(1.2f), sizeDp = 118,
                    onLabelTap = { numEditValue = "%.1f".format(eqBandGains.getOrElse(selectedBand) { 0f }); numEditField = "bandgain" },
                ) { viewModel.setEqBandGain(selectedBand, it) }
                // F 旋钮限幅：范围 = (左邻频, 右邻频)，保证段与段不交叉
                val fLo = if (selectedBand > 0) {
                    (freqs.getOrElse(selectedBand - 1) { 20f } * 1.001f).coerceAtLeast(20f)
                } else {
                    20f
                }
                val fHi = if (selectedBand < bands - 1) {
                    (freqs.getOrElse(selectedBand + 1) { 20000f } / 1.001f).coerceAtMost(20000f)
                } else {
                    20000f
                }
                ScKnob(
                    stringResource(R.string.eq_knob_f), freqs.getOrElse(selectedBand) { 1000f },
                    fLo.coerceAtMost(fHi), fHi.coerceAtLeast(fLo),
                    modifier = Modifier.weight(1f), log = true, sizeDp = 88,
                    onLabelTap = { numEditValue = "%.0f".format(freqs.getOrElse(selectedBand) { 1000f }); numEditField = "freq" },
                ) { viewModel.setEqBandFreqClamped(selectedBand, it) }
            }
        }
        // （U9n：GEQ/PEQ 模式切换按钮退役——仅保留参量 PEQ）
        val selFreq = freqs.getOrElse(selectedBand) { 1000f }
        val selType = eqBandTypes.getOrElse(selectedBand) { 0 }
        // 段类型（对齐 早期定制版 PK/LSC/HSC 下拉）：PK=钟形峰、LSC=低架、HSC=高架
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text(text = stringResource(R.string.eq_type), fontSize = ScType.S13)
            listOf(0 to "PK", 1 to "LSC", 2 to "HSC").forEach { (t, name) ->
                TextButton(onClick = { viewModel.setEqBandType(selectedBand, t) }) {
                    Text(
                        text = if (selType == t) "● $name" else name,
                        fontSize = ScType.S12,
                        fontWeight = if (selType == t) androidx.compose.ui.text.font.FontWeight.Bold
                        else androidx.compose.ui.text.font.FontWeight.Normal,
                    )
                }
            }
        }
        if (selType != 0) {
            Text(
                text = stringResource(R.string.eq_shelf_note),
                fontSize = ScType.S11,
                color = ScColors.TextSub,
            )
        }
        Row {
            Text(text = stringResource(R.string.eq_presets), fontSize = ScType.S13)
            Spacer(modifier = Modifier.weight(1f))
        }
        // 内置预设：10 个一行铺不下（人声之后被截断）→ U9p5 改横向可滑动。
        // TextButton 保留：滑动行不要求均匀分布，58dp 最小宽反而是充足触摸区
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        ) {
            EqMath.BUILTIN.forEach { (name, points) ->
                TextButton(onClick = { viewModel.applyEqPresetCurve(points) }) {
                    Text(text = name, fontSize = ScType.S12)
                }
            }
        }
        // 自定义预设（关键帧：完整快照=模式+增益+Q+频率）
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(text = stringResource(R.string.eq_custom_presets), fontSize = ScType.S13)
            Spacer(modifier = Modifier.weight(1f))
            TextButton(onClick = { presetName = ""; showSaveDialog = true }) {
                Text(text = stringResource(R.string.eq_save_current_btn), fontSize = ScType.S12)
            }
        }
        // 自定义预设列表：同样横向可滑动（U9p5，与内置预设行一致）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        ) {
            eqUserPresets.forEach { p ->
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    TextButton(onClick = { viewModel.applyEqUserPreset(p) }) {
                        Text(text = p.name, fontSize = ScType.S12)
                    }
                    TextButton(onClick = { viewModel.deleteEqUserPreset(p.name) }) {
                        Text(text = "\u00d7", fontSize = ScType.S12)
                    }
                }
            }
        }
        if (showSaveDialog) {
            ScAlertDialog(
                onDismissRequest = { showSaveDialog = false },
                confirmButton = {
                    TextButton(onClick = {
                        viewModel.saveEqUserPreset(presetName)
                        showSaveDialog = false
                    }) { Text(text = stringResource(R.string.common_save)) }
                },
                dismissButton = {
                    TextButton(onClick = { showSaveDialog = false }) { Text(text = stringResource(R.string.common_cancel)) }
                },
                title = { Text(text = stringResource(R.string.eq_save_preset_title)) },
                text = {
                    androidx.compose.material3.OutlinedTextField(
                        value = presetName,
                        onValueChange = { presetName = it },
                        singleLine = true,
                        placeholder = { Text(text = stringResource(R.string.eq_save_preset_placeholder)) },
                    )
                },
            )
        }
        // 数字精确输入（Q/总增益/频率/段数标签点击弹出；对齐 早期定制版 _showValueDialog
        // 的 clamp 精确输入。解析失败静默关闭=不改值）
        numEditField?.let { field ->
            val (title, hint) = when (field) {
                "q" -> stringResource(R.string.eq_input_q, selectedBand + 1) to "0.3 ~ 8.0"
                "bandgain" -> stringResource(R.string.eq_input_gain_db, selectedBand + 1) to "-12.0 ~ 12.0"
                "freq" -> stringResource(R.string.eq_input_freq_hz, selectedBand + 1) to "20 ~ 20000"
                else -> stringResource(R.string.eq_input_band_count) to "1 ~ 31"
            }
            ScAlertDialog(
                onDismissRequest = { numEditField = null },
                confirmButton = {
                    TextButton(onClick = {
                        val v = numEditValue.toFloatOrNull()
                        when (field) {
                            "q" -> v?.let { viewModel.setEqBandQ(selectedBand, it) }
                            "bandgain" -> v?.let { viewModel.setEqBandGain(selectedBand, it) }
                            "freq" -> v?.let { viewModel.setEqBandFreq(selectedBand, it) }
                            else -> v?.toInt()?.let { viewModel.setEqBandCountCustom(it) }
                        }
                        numEditField = null
                    }) { Text(text = stringResource(R.string.common_confirm)) }
                },
                dismissButton = {
                    TextButton(onClick = { numEditField = null }) { Text(text = stringResource(R.string.common_cancel)) }
                },
                title = { Text(text = title) },
                text = {
                    Column {
                        Text(text = stringResource(R.string.eq_range, hint), fontSize = ScType.S12, color = ScColors.TextSub)
                        androidx.compose.material3.OutlinedTextField(
                            value = numEditValue,
                            onValueChange = { numEditValue = it },
                            singleLine = true,
                        )
                    }
                },
            )
        }
    }
}

// ---- 对数频率轴（20~20k，Pro-Q 同款口径）：绘制/命中/刻度全部共用 ----
private var axisLo by androidx.compose.runtime.mutableStateOf(20f)
private var axisHi by androidx.compose.runtime.mutableStateOf(20000f)

private fun xToFreq(x: Float, w: Float): Float {
    val lo = kotlin.math.ln(axisLo.toDouble())
    val span = kotlin.math.ln(axisHi.toDouble()) - lo
    return kotlin.math.exp(lo + span * (x / w).coerceIn(0f, 1f).toDouble()).toFloat()
}

private fun freqToX(f: Float, w: Float): Float {
    val lo = kotlin.math.ln(axisLo.toDouble())
    val span = kotlin.math.ln(axisHi.toDouble()) - lo
    val lf = kotlin.math.ln(f.toDouble().coerceIn(axisLo.toDouble(), axisHi.toDouble()))
    return (w * ((lf - lo) / span)).toFloat()
}

private fun logTicks(lo: Float, hi: Float): List<Float> {
    val oct = listOf(31.5f, 63f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)
    val third = listOf(25f, 31.5f, 40f, 50f, 63f, 80f, 100f, 125f, 160f, 200f, 250f, 315f, 400f, 500f, 630f, 800f, 1000f, 1250f, 1600f, 2000f, 2500f, 3150f, 4000f, 5000f, 6300f, 8000f, 10000f, 12500f, 16000f)
    val out = oct.filter { it >= lo && it <= hi }
    return if (out.size < 4) third.filter { it >= lo && it <= hi } else out
}

private fun applyAxisTransform(anchorX: Float, panX: Float, zoom: Float, w: Float) {
    var lo = kotlin.math.ln(axisLo.toDouble())
    var hi = kotlin.math.ln(axisHi.toDouble())
    val span0 = hi - lo
    lo -= (panX / w) * span0
    hi -= (panX / w) * span0
    val fC = xToFreq(anchorX.coerceIn(0f, w), w)
    val newSpan = ((hi - lo) / zoom.coerceIn(0.2f, 5.0f).toDouble()).coerceIn(0.35, 3.0)
    val lfC = kotlin.math.ln(fC.toDouble())
    var nLo = lfC - (lfC - lo) * (newSpan / span0)
    var nHi = nLo + newSpan
    if (nLo < kotlin.math.ln(20.0)) { nLo = kotlin.math.ln(20.0); nHi = nLo + newSpan }
    if (nHi > kotlin.math.ln(20000.0)) { nHi = kotlin.math.ln(20000.0); nLo = nHi - newSpan }
    axisLo = kotlin.math.exp(nLo).toFloat()
    axisHi = kotlin.math.exp(nHi).toFloat()
}

/** 频率 → 最近段（对数距离；非均分段位下命中按频率邻近而非画位均分） */
private fun nearestBand(f: Float, freqs: List<Float>): Int {
    var best = 0
    var bestD = Float.MAX_VALUE
    val lf = Math.log10(f.toDouble())
    for (i in freqs.indices) {
        val d = kotlin.math.abs(Math.log10(freqs[i].toDouble()) - lf).toFloat()
        if (d < bestD) { bestD = d; best = i }
    }
    return best
}

/** 手绘区 y→增益（±12dB 全高，量化 1dB 步进）——划线模式用 */
private fun curveYToGain(y: Float, h: Float): Float {
    val t = (y / h).coerceIn(0f, 1f)
    return ((1f - 2f * t) * 12f).roundToInt().toFloat()
}

private fun quantGain(g: Float): Float = g.roundToInt().toFloat().coerceIn(-12f, 12f)

/** 节点拖拽 y→增益（连续值，不量化——Pro-Q 式顺滑拖点） */
private fun yToGainContinuous(y: Float, h: Float): Float =
    ((1f - 2f * (y / h).coerceIn(0f, 1f)) * 12f).coerceIn(-12f, 12f)

private fun gainToY(g: Float, h: Float): Float = h / 2 - (g / 12f) * (h / 2)

/** 段色板（Pro-Q 式每段一色，8 色循环） */
private val kBandColors = listOf(
    ScDecorative.EqBandGreen, ScPalette.Purple, ScDecorative.EqBandYellow, ScPalette.Blue,
    ScDecorative.EqBandOrange, ScDecorative.EqBandPink, ScDecorative.EqBandCyan, ScDecorative.EqBandLime,
)

/** 频谱 area（平滑填充，Pro-Q 式灰雾）：spec 逐 bin dB（2048 点 FFT 直出），
 *  衬于底部 55% 高度。对数轴 160 点采样直读 bin（与轴天然对齐，无分带错位）；
 *  采样值取「本点 bin 到下点 bin」区间的 max（低频 1 bin 保细节、高频宽窗防
 *  漏峰——固定宽 max 窗会把低频谷全填平）；3-tap + Catmull-Rom 双层平滑 */
private fun DrawScope.drawSpectrumArea(spec: FloatArray, w: Float, h: Float, color: Color) {
    val binHz = 48000f / 2048f
    // 对数轴 160 点采样：先算各点 bin，采样值=区间 [bin_p, bin_{p+1}) 的 max
    val bins = IntArray(161)
    for (p in 0..160) {
        val f = (20.0 * Math.pow(10.0, 3.0 * p / 160.0)).toFloat()
        bins[p] = (f / binHz).toInt().coerceIn(1, 1023)
    }
    val sampled = FloatArray(161)
    for (p in 0..160) {
        val hi = maxOf(bins[p], if (p < 160) bins[p + 1] - 1 else bins[p])
        var db = spec[bins[p]]
        for (k in bins[p] + 1..hi) db = maxOf(db, spec[k])
        sampled[p] = db
    }
    // 3-tap 预平滑（消采样点域毛刺）
    val smooth = FloatArray(161)
    for (i in 0..160) {
        val p = sampled.getOrElse(i - 1) { sampled[i] }
        val c = sampled[i]
        val nx = sampled.getOrElse(i + 1) { sampled[i] }
        smooth[i] = 0.25f * p + 0.5f * c + 0.25f * nx
    }
    val pts = ArrayList<Offset>(161)
    for (p in 0..160) {
        val f = (20.0 * Math.pow(10.0, 3.0 * p / 160.0)).toFloat()
        // 显示范围 -60~+6dB（66dB 跨度）：0dB 恰映射到 h/2（0dB 网格线），
        // +6dB 顶到 0.45h——大能量低频/EQ 提升段可越过 0dB 线，不再贴线削顶
        val t = ((smooth[p] + 60f) / 66f).coerceIn(0f, 1f)
        pts.add(Offset(freqToX(f, w), h - t * h * 0.55f))
    }
    val path = androidx.compose.ui.graphics.Path()
    path.moveTo(pts[0].x, pts[0].y)
    for (i in 0 until pts.size - 1) {
        val p0 = pts.getOrElse(i - 1) { pts[i] }
        val p1 = pts[i]
        val p2 = pts[i + 1]
        val p3 = pts.getOrElse(i + 2) { pts[i + 1] }
        val c1 = Offset(p1.x + (p2.x - p0.x) / 6f, p1.y + (p2.y - p0.y) / 6f)
        val c2 = Offset(p2.x - (p3.x - p1.x) / 6f, p2.y - (p3.y - p1.y) / 6f)
        path.cubicTo(c1.x, c1.y, c2.x, c2.y, p2.x, p2.y)
    }
    path.lineTo(w, h)
    path.lineTo(0f, h)
    path.close()
    drawPath(path, color)
}

private fun DrawScope.drawEqEditor(
    w: Float,
    h: Float,
    freqs: List<Float>,
    gains: List<Float>,
    draggingBand: Int,
    bandQs: List<Float>,
    preGainDb: Float,
    bandTypes: List<Int>,
    selectedBand: Int,
    spectrumIn: FloatArray,
    spectrumOut: FloatArray,
    legendIn: String,
    legendOut: String,
) {
    val n = freqs.size
    fun fx(f: Float): Float = freqToX(f, w)
    // 显示量程动态自适应：±12 基准，响应超界时按 3dB 步进扩展（防大增益贴顶裁剪）
    val respMax = (gains.maxOrNull() ?: 0f).coerceAtLeast(0f) + preGainDb.coerceAtLeast(0f) + 3f
    val rangeDb = maxOf(12, kotlin.math.ceil((respMax + 1.5f) / 3f).toInt() * 3)
    val rangeF = rangeDb.toFloat()
    fun responseY(f: Float, gs: List<Float>, ts: List<Int>): Float {
        val db = EqMath.responseAt(freqs, gs, f, qs = bandQs, types = ts) + preGainDb
        return (h / 2 - (db / rangeF) * (h / 2)).coerceIn(1f, h - 1f)
    }
    // ---- 频谱双层衬底（Pro-Q 式）：入口灰雾（EQ 前）/ 出口灰雾（EQ 后），
    //      两层之差直观呈现 EQ 修正量；衬于网格与曲线之下 ----
    val dark = ScColors.Page.red < 0.3f
    // 深色：EQ 前 80% 白度 / EQ 后 60% 白度（沿用原不透明度）；浅色沿用原灰
    drawSpectrumArea(
        spectrumIn, w, h,
        if (dark) ScDecorative.EqSpecInFillDark else ScDecorative.EqSpecInFill,
    )
    drawSpectrumArea(
        spectrumOut, w, h,
        if (dark) ScDecorative.EqSpecOutFillDark else ScDecorative.EqSpecOutFill,
    )
    // ---- 双层图例（顶部居中）：指明看哪层——EQ 调整只影响青层（EQ 后）----
    val lgx = w * 0.34f
    drawRect(if (dark) ScDecorative.EqLegendInDark else ScDecorative.EqLegendIn, Offset(lgx, 4f), Size(14f, 10f))
    drawRect(if (dark) ScDecorative.EqLegendOutDark else ScDecorative.EqLegendOut, Offset(lgx + 84f, 4f), Size(14f, 10f))
    drawIntoCanvas { c ->
        val p = android.graphics.Paint().apply {
            color = 0xFF8A8A8A.toInt(); textSize = 18f; isAntiAlias = true
        }
        c.nativeCanvas.drawText(legendIn, lgx + 18f, 13f, p)
        c.nativeCanvas.drawText(legendOut, lgx + 102f, 13f, p)
    }
    // ---- 横向网格：1dB 细格（淡）+ 3dB 主格（较深）+ 左缘 dB 标签 ----
    // 深色主题下原固定浅灰（E4E4E4/BDBDBD）会把频谱与响应曲线淹没，
    // 改用主题语义色低透明度：浅色保持原观感，深色压到近乎不可察觉的细线。
    val gridFine = if (dark) ScColors.TextMuted.copy(alpha = 0.08f) else ScDecorative.EqGridFineLight
    val gridMajor = if (dark) ScColors.TextMuted.copy(alpha = 0.16f) else ScDecorative.EqGridMajorLight
    val gridZero = if (dark) ScColors.TextMuted.copy(alpha = 0.28f) else ScDecorative.EqGridZeroLight
    val freqTick = if (dark) ScDecorative.EqFreqTickDark else ScDecorative.EqFreqTickLight
    for (dbv in -rangeDb..rangeDb) {
        val y = h / 2 - (dbv / rangeF) * (h / 2)
        val major = dbv % 3 == 0
        drawLine(
            if (dbv == 0) gridZero else if (major) gridMajor else gridFine,
            Offset(0f, y), Offset(w, y),
            if (dbv == 0) 2f else 1f,
        )

    }
    // ---- 对数纵刻度细线（20/50/.../20k）----
    for (f in logTicks(axisLo, axisHi)) drawLine(freqTick, Offset(fx(f), 0f), Offset(fx(f), h), 1f)
    // ---- 段竖线（真实频率位+段色；选中段加深——Q/增益/频率滑条操纵对象常显）----
    for (i in 0 until n) {
        val cx = fx(freqs[i])
        val col = kBandColors[i % kBandColors.size]
        if (i == selectedBand) {
            drawLine(col.copy(alpha = 0.45f), Offset(cx, 0f), Offset(cx, h), 2f)
        } else {
            drawLine(ScPalette.Scrim, Offset(cx, 0f), Offset(cx, h), 1f)
        }
    }
    // ---- 主曲线：精确级联响应（含逐段 Q/类型/级联互作 + pre-gain），对数轴 160 点 ----
    var prev: Offset? = null
    for (p in 0..159) {
        val f = (20.0 * Math.pow(10.0, 3.0 * p / 159.0)).toFloat()
        val cur = Offset(fx(f), responseY(f, gains, bandTypes))
        prev?.let { drawLine(ScDecorative.EqCurve, it, cur, 4f) }
        prev = cur
    }
    // ---- 选中段单段响应填充（Pro-Q 式彩色峰形：填充+描边同色）----
    if (selectedBand in 0 until n) {
        val col = kBandColors[selectedBand % kBandColors.size]
        val sg = List(n) { i -> if (i == selectedBand) gains.getOrElse(i) { 0f } else 0f }
        val st = List(n) { i -> if (i == selectedBand) bandTypes.getOrElse(i) { 0 } else 0 }
        val path = androidx.compose.ui.graphics.Path()
        var prevS: Offset? = null
        for (p in 0..159) {
            val f = (20.0 * Math.pow(10.0, 3.0 * p / 159.0)).toFloat()
            val pt = Offset(fx(f), responseY(f, sg, st))
            if (p == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
            prevS?.let { drawLine(col, it, pt, 2f) }
            prevS = pt
        }
        // 闭合到 0dB 基准线（h/2）而非图底——填充永远夹在「曲线与 0dB 线之间」
        // （Pro-Q 口径：峰在上方填峰、谷在下方填谷、穿越 0dB 时跟随曲线）
        path.lineTo(fx(20000f), h / 2f)
        path.lineTo(fx(20f), h / 2f)
        path.close()
        drawPath(path, col.copy(alpha = 0.28f))
    }
    // ---- 拖动光晕 ----
    if (draggingBand >= 0) {
        val cx = fx(freqs.getOrElse(draggingBand) { 1000f })
        val cy = (h / 2 - (gains.getOrElse(draggingBand) { 0f } / rangeF) * (h / 2)).coerceIn(1f, h - 1f)
        drawCircle(
            Brush.radialGradient(
                colors = listOf(ScDecorative.EqDragGlowStart, ScDecorative.EqDragGlowEnd),
                center = Offset(cx, cy), radius = 56f,
            ),
            radius = 56f, center = Offset(cx, cy),
        )
    }
    // ---- 段锚点（Pro-Q 式彩色节点：段色圆点，选中段大点白芯）----
    for (i in 0 until n) {
        val cx = fx(freqs[i])
        val cy = (h / 2 - (gains.getOrElse(i) { 0f } / rangeF) * (h / 2)).coerceIn(1f, h - 1f)
        val col = kBandColors[i % kBandColors.size]
        if (i == selectedBand) {
            drawCircle(col, 9f, Offset(cx, cy))
            drawCircle(Color.White, 3.5f, Offset(cx, cy))
        } else if (i != draggingBand) {
            drawCircle(col.copy(alpha = 0.55f), 5f, Offset(cx, cy))
        }
    }
}

/**
 * AutoEq 参数导入预览曲线。
 *
 * 用 [EqMath.responseAt] 按真实双二阶算 PK/LSC/HSC 各段叠加后的幅频响应，
 * 横轴 20 Hz–20 kHz 对数、纵轴按峰值对称取 6 dB 网格 —— 形状可直接与 AutoEq 网页上的图对照。
 */
@Composable
private fun EqResponseChart(
    freqs: List<Float>,
    gains: List<Float>,
    qs: List<Float>,
    types: List<Int>,
    modifier: Modifier = Modifier,
    /** 第二条级联曲线（AutoEq）：与主曲线相加 —— 两级串联的幅频响应就是 dB 相加 */
    extra: List<com.jiangjie.Sonicraft.AutoEqParser.Band> = emptyList(),
) {
    val samples = remember(freqs, gains, qs, types, extra) {
        val n = 120
        val lo = kotlin.math.ln(20.0)
        val hi = kotlin.math.ln(20000.0)
        List(n) { i ->
            val f = kotlin.math.exp(lo + (hi - lo) * i / (n - 1)).toFloat()
            EqMath.responseAt(freqs, gains, f, qs = qs, types = types) +
                if (extra.isEmpty()) 0f else EqMath.responseAt(
                    extra.map { it.freq }, extra.map { it.gain }, f,
                    qs = extra.map { it.q }, types = extra.map { it.type },
                )
        }
    }
    val peak = samples.maxOrNull() ?: 0f
    val dip = samples.minOrNull() ?: 0f
    // 纵向范围：至少 ±6 dB，向上取 6 的倍数，保证上下对称好看
    val span = maxOf(6f, kotlin.math.ceil(maxOf(kotlin.math.abs(peak), kotlin.math.abs(dip)) / 6f) * 6f)

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val padV = 8.dp.toPx()

        // 背景
        drawRoundRect(
            color = ScColors.Inset,
            cornerRadius = CornerRadius(8.dp.toPx()),
        )
        // 水平网格（-span, -span/2, 0, +span/2, +span）
        val gridColor = ScPalette.Scrim
        for (i in 0..4) {
            val y = padV + (h - padV * 2) * i / 4f
            drawLine(
                color = if (i == 2) ScDecorative.EqAutoGridDark else gridColor,
                start = Offset(0f, y),
                end = Offset(w, y),
                strokeWidth = if (i == 2) 1.2f else 0.8f,
            )
        }
        // 垂直网格（100 / 1k / 10k）
        for (f in listOf(100f, 1000f, 10000f)) {
            val t = (kotlin.math.ln(f.toDouble()) - kotlin.math.ln(20.0)) /
                (kotlin.math.ln(20000.0) - kotlin.math.ln(20.0))
            val x = (w * t).toFloat()
            drawLine(color = gridColor, start = Offset(x, 0f), end = Offset(x, h), strokeWidth = 0.8f)
        }
        // 曲线
        val path = androidx.compose.ui.graphics.Path()
        samples.forEachIndexed { i, db ->
            val x = w * i / (samples.size - 1).toFloat()
            val y = padV + (h - padV * 2) * (1f - ((db + span) / (2 * span))).coerceIn(0f, 1f)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path = path, color = ScColors.Primary, style = Stroke(width = 2f, cap = StrokeCap.Round))
    }
}


/**
 * 参量均衡的「实际频响曲线」卡片。
 *
 * 单独成卡、放在 EQ 面板卡**外面**（由 `ScEqDetailContent` 同级渲染）——
 * 放进面板里会形成"卡中卡"，阴影叠加、层级含混。
 * 曲线按段类型/频率/Q 用 [EqMath.responseAt] 精算，随参数实时更新。
 */

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun ScAutoEqCard(viewModel: MainViewModel, sectionEnabled: Boolean = true) {
    val enabled by viewModel.autoEqEnabled.collectAsStateWithLifecycle()
    val mode by viewModel.autoEqMode.collectAsStateWithLifecycle()
    val preGain by viewModel.autoEqPreGain.collectAsStateWithLifecycle()
    val source by viewModel.autoEqSource.collectAsStateWithLifecycle()
    val autoEqFreqs by viewModel.autoEqFreqs.collectAsStateWithLifecycle()
    val autoEqGains by viewModel.autoEqGains.collectAsStateWithLifecycle()
    val autoEqQs by viewModel.autoEqQs.collectAsStateWithLifecycle()
    val autoEqTypes by viewModel.autoEqTypes.collectAsStateWithLifecycle()
    val library by viewModel.autoEqLibrary.collectAsStateWithLifecycle()
    // 卡片内曲线 = PEQ + AutoEq 合成响应（实际听到的总响应）
    val peqFreqs by viewModel.eqBandFreqs.collectAsStateWithLifecycle()
    val peqGains by viewModel.eqBandGains.collectAsStateWithLifecycle()
    val peqQs by viewModel.eqBandQs.collectAsStateWithLifecycle()
    val peqTypes by viewModel.eqBandTypes.collectAsStateWithLifecycle()
    val autoEqBands = remember(enabled, autoEqGains, autoEqQs, autoEqFreqs, autoEqTypes) {
        if (!enabled) emptyList() else autoEqFreqs.indices.map { i ->
            com.jiangjie.Sonicraft.AutoEqParser.Band(
                freq = autoEqFreqs[i],
                gain = autoEqGains.getOrElse(i) { 0f },
                q = autoEqQs.getOrElse(i) { 0.707f },
                type = autoEqTypes.getOrElse(i) { 0 },
            )
        }
    }

    var showAutoEqDialog by remember { mutableStateOf(false) }
    var autoEqText by remember { mutableStateOf("") }
    var autoEqMsg by remember { mutableStateOf<String?>(null) }
    var autoEqOk by remember { mutableStateOf<Boolean?>(null) }
    var autoEqFileName by remember { mutableStateOf<String?>(null) }
    // 库折叠：默认展开；条目多时限高滚动，不拉长页面
    var libExpanded by remember { mutableStateOf(true) }
    // 搜索框：条目不设上限，用关键字快速定位
    var libQuery by rememberSaveable { mutableStateOf("") }
    val libFiltered = remember(library, libQuery) {
        val q = libQuery.trim()
        if (q.isEmpty()) library
        else library.filter { it.name.contains(q, ignoreCase = true) }
    }
    // 库多选（对齐机架脚本库：长按进选择，顶部出现删除/完成）
    // 折叠默认跟随开关：开=展开、关=收起；点标题行可手动展开/收起
    // 子卡开关 = 记忆值 && 组总闸（与压限器/低频管家一致）
    val autoEqGate = enabled && sectionEnabled
    val autoEqExpanded = rememberExpandedFollowing(autoEqGate, "autoeq_card_expanded")
    var libSelectMode by remember { mutableStateOf(false) }
    var libSelected by remember { mutableStateOf(setOf<String>()) }

    // 导入失败弹窗 / 批量导入汇总
    var importError by remember { mutableStateOf<String?>(null) }
    var zipSummary by remember { mutableStateOf<String?>(null) }
    // 重命名
    var renameTarget by remember { mutableStateOf<String?>(null) }
    var renameText by remember { mutableStateOf("") }
    var renameErr by remember { mutableStateOf<String?>(null) }

    val autoEqCtx = androidx.compose.ui.platform.LocalContext.current

    /** 读 SAF 的显示名：lastPathSegment 是 document id，不能当文件名用 */
    fun displayNameOf(uri: android.net.Uri): String = runCatching {
        autoEqCtx.contentResolver.query(
            uri,
            arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
            null, null, null,
        )?.use { c -> if (c.moveToFirst() && !c.isNull(0)) c.getString(0) else null }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/') ?: "AutoEq"

    // 单文件：选中后**直接自检并应用**（不再弹对话框让用户点「应用」）
    val pickAutoEqFile = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            val txt = runCatching {
                autoEqCtx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()
            val name = displayNameOf(uri).substringBeforeLast('.').ifBlank { "AutoEq" }
            if (txt.isNullOrBlank()) {
                importError = autoEqCtx.getString(R.string.eq_read_failed)
            } else {
                autoEqFileName = name
                val res = viewModel.applyAutoEq(txt, saveAsPreset = name)
                autoEqMsg = res.message
                autoEqOk = res.ok
                if (!res.ok) importError = res.message
            }
        }
    }

    // 批量：zip 里的每个 .txt / .csv 逐个自检入库
    val pickAutoEqZip = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            val okNames = mutableListOf<String>()
            val fails = mutableListOf<String>()
            runCatching {
                autoEqCtx.contentResolver.openInputStream(uri)?.use { ins ->
                    java.util.zip.ZipInputStream(ins.buffered()).use { zip ->
                        var entry = zip.nextEntry
                        while (entry != null) {
                            val entryName = entry.name
                            if (!entry.isDirectory &&
                                (entryName.endsWith(".txt", true) || entryName.endsWith(".csv", true))
                            ) {
                                val text = runCatching {
                                    zip.readBytes().toString(Charsets.UTF_8)
                                }.getOrNull()
                                val base = entryName.substringAfterLast('/').substringBeforeLast('.')
                                if (text.isNullOrBlank()) {
                                    fails.add(autoEqCtx.getString(R.string.eq_entry_read_failed, entryName))
                                } else {
                                    val res = viewModel.applyAutoEq(text, saveAsPreset = base)
                                    if (res.ok) okNames.add(base) else fails.add("$entryName：${res.message}")
                                }
                            }
                            zip.closeEntry()
                            entry = zip.nextEntry
                        }
                    }
                }
            }.onFailure { fails.add(autoEqCtx.getString(R.string.eq_zip_read_failed, it.message ?: autoEqCtx.getString(R.string.eq_unknown_error))) }

            if (okNames.isEmpty() && fails.isEmpty()) {
                importError = autoEqCtx.getString(R.string.eq_zip_no_files)
            } else {
                // 批量导入后把**第一条**设为当前（一次只能有一条生效）
                if (okNames.isNotEmpty()) viewModel.applyAutoEqCurve(okNames.first())
                val sb = StringBuilder()
                sb.append(autoEqCtx.getString(R.string.eq_batch_done, okNames.size))
                if (fails.isNotEmpty()) sb.append(autoEqCtx.getString(R.string.eq_batch_failed, fails.size))
                if (okNames.isNotEmpty()) sb.append(autoEqCtx.getString(R.string.eq_batch_active, okNames.first()))
                if (fails.isNotEmpty()) {
                    sb.append(autoEqCtx.getString(R.string.eq_batch_fail_detail))
                    fails.take(8).forEach { sb.append("\n· $it") }
                    if (fails.size > 8) sb.append(autoEqCtx.getString(R.string.eq_batch_more_fails, fails.size - 8))
                }
                zipSummary = sb.toString()
            }
        }
    }

    com.jiangjie.Sonicraft.ui.components.ScCard(
        modifier = Modifier.fillMaxWidth(),
        padded = false,
    ) {
        Column(modifier = Modifier.padding(horizontal = 20.dp)) {
            // 与其他详情页共用同一个卡头组件
            ScSlotHeader(
                title = stringResource(R.string.eq_autoeq_title),
                checked = autoEqGate,
                onCheckedChange = { viewModel.setAutoEqEnabled(!enabled) },
                switchEnabled = sectionEnabled,
                expanded = autoEqExpanded.value,
                onToggleExpand = { autoEqExpanded.value = !autoEqExpanded.value },
            )
            if (autoEqExpanded.value) {
            Column(
                modifier = Modifier.padding(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {

            // ---- 实际频响曲线（从独立卡并入本卡）：PEQ + AutoEq 合成响应 ----
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.eq_actual_response),
                    fontSize = ScType.S12,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    color = ScColors.TextMain,
                )
                Text(
                    text = if (enabled) "PEQ + AutoEq" else stringResource(R.string.eq_peq_only),
                    fontSize = ScType.S10,
                    color = ScColors.TextSub,
                )
            }
            EqResponseChart(
                freqs = peqFreqs,
                gains = peqGains,
                qs = peqQs,
                types = peqTypes,
                extra = autoEqBands,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(150.dp),
            )
            Text(
                text = stringResource(R.string.eq_curve_note),
                fontSize = ScType.S10,
                color = ScColors.TextSub,
            )
            // ---- 导入（下移到曲线下方；按钮样式，标签在上）----
            Text(
                text = stringResource(R.string.eq_import_autoeq),
                fontSize = ScType.S12,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                color = ScColors.TextMain,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                androidx.compose.material3.OutlinedButton(
                    onClick = {
                        pickAutoEqFile.launch(
                            arrayOf(
                                "text/plain",
                                "text/csv",
                                "text/comma-separated-values",
                                "application/octet-stream",
                            ),
                        )
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        horizontal = 6.dp, vertical = 6.dp,
                    ),
                ) {
                    Text(stringResource(R.string.eq_import_file), fontSize = ScType.S12, maxLines = 1)
                }
                androidx.compose.material3.OutlinedButton(
                    onClick = {
                        pickAutoEqZip.launch(
                            arrayOf(
                                "application/zip",
                                "application/x-zip-compressed",
                                "application/octet-stream",
                            ),
                        )
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        horizontal = 6.dp, vertical = 6.dp,
                    ),
                ) {
                    Text(stringResource(R.string.eq_import_zip), fontSize = ScType.S12, maxLines = 1)
                }
                androidx.compose.material3.OutlinedButton(
                    onClick = {
                        autoEqText = ""
                        autoEqMsg = null
                        autoEqFileName = null
                        showAutoEqDialog = true
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        horizontal = 6.dp, vertical = 6.dp,
                    ),
                ) {
                    Text(stringResource(R.string.eq_import_paste), fontSize = ScType.S12, maxLines = 1)
                }
            }
            autoEqMsg?.let {
                Text(
                    text = it,
                    fontSize = ScType.S12,
                    color = if (autoEqOk == false) ScStatus.Error else ScColors.Primary,
                )
            }

            // ---- 库（与「机架脚本库」同构：计数 + 列表 + 点按装载 + 删除）----
            if (library.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .scNoRippleClick { libExpanded = !libExpanded }
                            .padding(vertical = 2.dp),
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (libSelectMode) stringResource(R.string.eq_selected_count, libSelected.size) else
                                stringResource(R.string.eq_lib_count, library.size) +
                                    (if (libQuery.isNotBlank()) stringResource(R.string.eq_lib_match, libFiltered.size) else "") +
                                    stringResource(R.string.eq_lib_tap_load) +
                                    (if (libFiltered.size > 5) stringResource(R.string.eq_lib_scroll) else ""),
                            fontSize = ScType.S11,
                            color = ScColors.TextSub,
                        )
                        Text(
                            text = if (libExpanded) " ▾" else " ▸",
                            fontSize = ScType.S11,
                            color = ScColors.TextSub,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    if (libSelectMode) {
                        Text(
                            text = stringResource(R.string.eq_delete_selected),
                            fontSize = ScType.S11,
                            color = ScColors.DangerStrong,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable {
                                    libSelected.forEach { viewModel.deleteAutoEqCurve(it) }
                                    libSelected = emptySet()
                                    libSelectMode = false
                                }
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                        Text(
                            text = stringResource(R.string.eq_done),
                            fontSize = ScType.S11,
                            color = ScColors.Primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable {
                                    libSelected = emptySet()
                                    libSelectMode = false
                                }
                                .padding(start = 8.dp, end = 4.dp, top = 3.dp, bottom = 3.dp),
                        )
                    } else {
                        Text(
                            text = stringResource(R.string.eq_multi_select),
                            fontSize = ScType.S11,
                            color = ScColors.TextSub,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable {
                                    libSelectMode = true
                                    libSelected = emptySet()
                                }
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                        Text(
                            text = stringResource(R.string.eq_save_current),
                            fontSize = ScType.S11,
                            color = ScColors.Primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { viewModel.saveCurrentAutoEqToLibrary() }
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
                if (libExpanded) {
                    // 搜索：条目不设上限，靠关键字快速定位（不区分大小写）
                    androidx.compose.material3.OutlinedTextField(
                        value = libQuery,
                        onValueChange = { libQuery = it },
                        singleLine = true,
                        textStyle = androidx.compose.ui.text.TextStyle(fontSize = ScType.S12),
                        placeholder = {
                            Text(stringResource(R.string.eq_search_placeholder), fontSize = ScType.S12, color = ScColors.TextSub)
                        },
                        trailingIcon = {
                            if (libQuery.isNotEmpty()) {
                                Text(
                                    text = "✕",
                                    fontSize = ScType.S13,
                                    color = ScColors.TextSub,
                                    modifier = Modifier
                                        .clickable { libQuery = "" }
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                )
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    // 库列表限高 + 内部滚动：**约 5 行**（行高 ≈ 65dp），
                    // 条目再多也不拉长页面；超出部分手动滑动查看。
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 336.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                if (libFiltered.isEmpty() && libQuery.isNotBlank()) {
                    Text(
                        text = stringResource(R.string.eq_no_match, libQuery),
                        fontSize = ScType.S11,
                        color = ScColors.TextSub,
                        modifier = Modifier.padding(vertical = 6.dp),
                    )
                }
                libFiltered.forEach { item ->
                    val checked = item.name in libSelected
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (checked) ScColors.Primary.copy(alpha = 0.16f) else ScColors.Inset)
                            // 只用 clickable：**不要** combinedClickable 的长按——
                            // 长按判定会把"慢速拖动"吃掉，用户表现为"列表滑不动"。
                            // 多选改由标题行的「多选」按钮进入。
                            .clickable {
                                if (libSelectMode) {
                                    libSelected = if (checked) libSelected - item.name
                                    else libSelected + item.name
                                } else {
                                    viewModel.applyAutoEqCurve(item.name)
                                }
                            }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    ) {
                        // 缩略曲线：一眼认出是哪副耳机（点按装载前先看形状）
                        EqResponseChart(
                            freqs = item.freqs,
                            gains = item.gains,
                            qs = item.qs,
                            types = item.types,
                            modifier = Modifier
                                .width(64.dp)
                                .height(34.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.name,
                                fontSize = ScType.S12,
                                color = ScColors.OnInset,
                            )
                            Text(
                                text = stringResource(R.string.eq_item_meta, item.mode, "%+.1f".format(item.preampDb)) +
                                    if (item.name == source) stringResource(R.string.eq_item_active) else "",
                                fontSize = ScType.S10,
                                color = ScColors.OnInset,
                            )
                        }
                        if (!libSelectMode) {
                            Text(
                                text = stringResource(R.string.eq_rename),
                                fontSize = ScType.S11,
                                color = ScColors.Primary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable {
                                        renameTarget = item.name
                                        renameText = item.name
                                        renameErr = null
                                    }
                                    .padding(horizontal = 6.dp, vertical = 3.dp),
                            )
                            Text(
                                text = stringResource(R.string.common_delete),
                                fontSize = ScType.S11,
                                color = ScColors.DangerStrong,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { viewModel.deleteAutoEqCurve(item.name) }
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                    }
                }
                }
            }
            if (importError != null) {
                ScAlertDialog(
                    onDismissRequest = { importError = null },
                    title = { Text(stringResource(R.string.eq_import_failed), fontSize = ScType.S14) },
                    text = {
                        Text(
                            text = importError ?: "",
                            fontSize = ScType.S12,
                            color = ScColors.TextSub,
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = { importError = null }) { Text(stringResource(R.string.common_got_it)) }
                    },
                )
            }
            if (zipSummary != null) {
                ScAlertDialog(
                    onDismissRequest = { zipSummary = null },
                    title = { Text(stringResource(R.string.eq_batch_result_title), fontSize = ScType.S14) },
                    text = {
                        Text(
                            text = zipSummary ?: "",
                            fontSize = ScType.S12,
                            color = ScColors.TextSub,
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = { zipSummary = null }) { Text(stringResource(R.string.common_ok)) }
                    },
                )
            }
            renameTarget?.let { oldName ->
                ScAlertDialog(
                    onDismissRequest = {
                        renameTarget = null
                        renameErr = null
                    },
                    title = { Text(stringResource(R.string.eq_rename_title), fontSize = ScType.S14) },
                    text = {
                        Column {
                            androidx.compose.material3.OutlinedTextField(
                                value = renameText,
                                onValueChange = {
                                    renameText = it
                                    renameErr = null
                                },
                                singleLine = true,
                                textStyle = androidx.compose.ui.text.TextStyle(fontSize = ScType.S13),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            renameErr?.let {
                                Text(
                                    text = it,
                                    fontSize = ScType.S11,
                                    color = ScStatus.Error,
                                    modifier = Modifier.padding(top = 6.dp),
                                )
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            val err = viewModel.renameAutoEqCurve(oldName, renameText)
                            if (err == null) {
                                renameTarget = null
                                renameErr = null
                            } else {
                                renameErr = err
                            }
                        }) { Text(stringResource(R.string.common_confirm)) }
                    },
                    dismissButton = {
                        TextButton(onClick = {
                            renameTarget = null
                            renameErr = null
                        }) { Text(stringResource(R.string.common_cancel)) }
                    },
                )
            }
            if (showAutoEqDialog) {
                ScAlertDialog(
                    onDismissRequest = { showAutoEqDialog = false },
                    confirmButton = {
                        TextButton(onClick = {
                            val res = viewModel.applyAutoEq(autoEqText, saveAsPreset = autoEqFileName)
                            autoEqOk = res.ok
                            autoEqMsg = res.message
                            if (res.ok) {
                                showAutoEqDialog = false
                                autoEqFileName = null
                            }
                        }) { Text(text = stringResource(R.string.common_apply)) }
                    },
                    dismissButton = {
                        TextButton(onClick = { showAutoEqDialog = false }) { Text(text = stringResource(R.string.common_cancel)) }
                    },
                    title = {
                        Text(
                            text = autoEqFileName?.let { stringResource(R.string.eq_autoeq_import_with_name, it) }
                                ?: stringResource(R.string.eq_paste_autoeq_placeholder),
                            fontSize = ScType.S15,
                        )
                    },
                    text = {
                        Column(
                            modifier = Modifier
                                .heightIn(max = 320.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            androidx.compose.material3.OutlinedTextField(
                                value = autoEqText,
                                onValueChange = { autoEqText = it },
                                placeholder = {
                                    Text(
                                        text = stringResource(R.string.eq_autoeq_supported),
                                        fontSize = ScType.S11,
                                    )
                                },
                                minLines = 3,
                                maxLines = 5,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            val previewInfo = remember(autoEqText, autoEqFreqs) {
                                val p = com.jiangjie.Sonicraft.AutoEqParser.parse(autoEqText)
                                if (p != null) {
                                    autoEqCtx.getString(R.string.eq_preview_parametric, p.bands.size) +
                                        " · preamp ${"%+.1f".format(p.preampDb)} dB" +
                                        if (p.skipped > 0) autoEqCtx.getString(R.string.eq_preview_skipped, p.skipped) else ""
                                } else {
                                    val curve = com.jiangjie.Sonicraft.AutoEqParser.parseGraphic(autoEqText)
                                        ?: com.jiangjie.Sonicraft.AutoEqParser.parseCsvCurve(autoEqText)
                                    if (curve == null) {
                                        null
                                    } else {
                                        val bands = com.jiangjie.Sonicraft.AutoEqParser
                                            .fitBandsToCurve(
                                                curve = curve,
                                                freqs = autoEqFreqs,
                                                qs = autoEqQs,
                                                types = autoEqTypes,
                                            ).ifEmpty {
                                                com.jiangjie.Sonicraft.AutoEqParser
                                                    .curveToBands(curve, autoEqFreqs)
                                            }
                                        val peak = curve.maxOfOrNull { it.second } ?: 0f
                                        val pre = if (peak > 0f) -peak else 0f
                                        autoEqCtx.getString(R.string.eq_preview_fit, bands.size) +
                                            " · preamp ${"%+.1f".format(pre)} dB"
                                    }
                                }
                            }
                            if (previewInfo != null) {
                                Text(text = previewInfo, fontSize = ScType.S11, color = ScColors.TextSub)
                            } else if (autoEqText.isNotBlank()) {
                                Text(
                                    text = stringResource(R.string.eq_autoeq_unrecognized),
                                    fontSize = ScType.S11,
                                    color = ScStatus.Error,
                                )
                            }
                        }
                    },
                )
            }
            }
            }
        }
    }
}
