/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.jiangjie.Sonicraft.ui.components

import com.jiangjie.Sonicraft.ui.theme.ScDecorative
import com.jiangjie.Sonicraft.R
import com.jiangjie.Sonicraft.ui.theme.ScColors
import com.jiangjie.Sonicraft.ui.theme.ScType
import com.jiangjie.Sonicraft.ui.theme.ScPalette
import com.jiangjie.Sonicraft.ui.theme.ScHighlightBorder

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/**
 * U5：拟物旋钮公共组件（自 EqPanel.kt MiniKnob 抽出，定稿视觉原样保留）。
 * 凹面槽弧 + 白凸盘 + 青绿值弧 + LED 灯珠（BlurMaskFilter 高斯光晕，禁 radialGradient 马赫带）
 * + 盘面大数值。
 * 交互（对齐实体旋钮手感）：垂直拖动 / 绕圆心角度拖动双模（起手方向判定）、
 * 本地拖动覆盖值（拖动期间不依赖父级回写、跟手）、dp 灵敏度 + 单次增量钳制、
 * bipolar 过零吸附、档位切换触觉、外部值变化 180ms 过渡；label 点按可外接输入对话框。
 * `bipolar`：中点基准弧（U8d，平衡类旋钮）——值弧以 norm=0.5 为锚：右调从 12 点向右延伸，
 * 左调从 12 点向左延伸，居中无弧；false = 常规单向弧（从 min 端起画）。
 * `onDoubleTap`：双击盘面回调（可外接重置，如声道平衡回中，U8c；null = 不响应双击）。
 * `textScale`：盘面大数值字号缩放（U8e，默认 1 = 原视觉 discR×0.62；主页大旋钮中文长文本
 * 显得过大时传 ~0.7，不影响 EQ/P2 等其他调用点）。
 * `format`：盘面数值显示格式（null = 内置 log/signed 默认格式，如低切档位传自定义）。
 * `steps`：离散档位模式（U8s，>0 生效）——value=档位索引 0..steps-1；手势累计归一化
 * 位置后四舍五入到最近档位（整程 = sizeDp×2 dp，档位等距），切档带 CLOCK_TICK 触觉；
 * 绘制：槽弧/值弧/中心单 LED 退役，改 steps 个档位 LED 点环（当前档点亮青绿光晕，其余暗点）。
 */
@Composable
fun ScKnob(
    label: String,
    value: Float,
    min: Float,
    max: Float,
    modifier: Modifier = Modifier,
    log: Boolean = false,
    signed: Boolean = true,
    bipolar: Boolean = false,
    sizeDp: Int = 52,
    steps: Int = 0,
    onLabelTap: (() -> Unit)? = null,
    format: ((Float) -> String)? = null,
    onDoubleTap: (() -> Unit)? = null,
    textScale: Float = 1f,
    /**
     * 过载阈值：value 超过它即进入「过载视觉」——外框转红并高斯模糊、
     * 值弧在过载区逐级加浓红、LED 转红。默认 [Float.MAX_VALUE] = 不启用。
     * 用于湿声电平与输入/输出增益这类「>1.0 就可能削波」的旋钮。
     */
    overloadFrom: Float = Float.MAX_VALUE,
    /**
     * 双击归位值。非 null 时双击盘面回到该值；null = 不响应双击。
     * 若同时传了 [onDoubleTap]，以 onDoubleTap 优先（供声道平衡这类「回中 + 额外动作」场景）。
     */
    resetValue: Float? = null,
    /**
     * 紧凑环模式。false = 原观感（22dp 粗弧 + 小盘面）；
     * true = **3.5dp 细弧 + 大得多的盘面**，用于三段动态这类并排多个小旋钮的场景：
     * 粗弧在 40dp 级别会占掉一半直径、盘面被挤得很小，细线后同样的外径下盘面明显变大，
     * 观感更轻、更容易看清数值。
     */
    compact: Boolean = false,
    /**
     * 标签字号（sp）。默认 10sp。大旋钮（56dp 以上）时 10sp 会显得很小，
     * 调用方按需放大即可——不改成随 sizeDp 联动，因为主页大旋钮（100dp+）的标签
     * 如果跟着放大到 20sp 会完全失衡。
     */
    labelSize: Float = 10f,
    /**
     * 标签颜色：默认跟随主题（浅底上的深灰）。
     * 深色底（如单段压缩器的「旋钮窗」）需要传浅色，否则标签在深底上几乎不可见。
     */
    labelColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    /**
     * 深色盘面。false = 默认的白瓷球面（浅色底卡上用）；
     * true = 深灰蓝盘面 + 浅色数值，用于**深色底板**（单段压缩器的旋钮窗）。
     *
     * 为什么需要它：白瓷盘面是为浅色底设计的（中心 FBFCFF 只比底亮一点点）。
     * 放进深灰窗里，白瓷会变成整块区域最亮的元素、抢过旁边的电平表，
     * 同时与窗底形成极端明度落差，看着像「贴上去的白色贴纸」而不是嵌在面板里。
     */
    faceDark: Boolean? = null,
    onValueChange: (Float) -> Unit,
) {
    // null = 跟随当前主题明暗（多配色改造）；显式传 true/false 的「旋钮窗」特例保持原样。
    // 读取 CurrentPalette.state.value 会自动订阅，切主题时旋钮盘面原地重组。
    val darkFace = faceDark ?: run {
        val p = com.jiangjie.Sonicraft.ui.theme.CurrentPalette.snapshot
        p.page.red < 0.3f
    }
    // Canvas 里的尺寸都是像素，compact 模式的弧宽/间隙要按 dp 写、经 density 换算
    val knobDensity = androidx.compose.ui.platform.LocalDensity.current
    val hapticView = LocalView.current
    val currentValue by rememberUpdatedState(value)
    val doubleTapCallback by rememberUpdatedState(onDoubleTap)
    // pointerInput 闭包不随重组重建：所有外部回调/数据都要经 rememberUpdatedState
    val changeValue by rememberUpdatedState(onValueChange)
    val resetTarget by rememberUpdatedState(resetValue)

    // 本地拖动覆盖值（双值模型）：
    // 拖动期间显示和下一次增量都基于本地 dragValue，不等外部 StateFlow 重组回写，
    // 避免高频 pointer 事件读到上一帧旧值导致发粘/丢增量；结束后等外部 value 追平再撤掉。
    var dragValue by remember { mutableStateOf<Float?>(null) }
    var dragging by remember { mutableStateOf(false) }
    var tapPressed by remember { mutableStateOf(false) }
    val pressed = dragging || tapPressed
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.95f else 1f,
        animationSpec = tween(90),
        label = "knobPressScale",
    )
    LaunchedEffect(value) {
        val dv = dragValue
        if (!dragging && dv != null &&
            kotlin.math.abs(dv - value) <= kotlin.math.max(1e-4f, (max - min) * 0.0005f)
        ) {
            dragValue = null
        }
    }
    LaunchedEffect(dragging) {
        if (!dragging) {
            // 兜底：若父级没有采纳回调值，120ms 后放弃本地覆盖回到 value
            kotlinx.coroutines.delay(120)
            if (!dragging) dragValue = null
        }
    }
    val displayRaw = dragValue ?: value
    // 外部值变化（切预设/设备快照/无障碍 setProgress）平滑过渡；拖动与档位模式即时跟手
    val shownValue by animateFloatAsState(
        targetValue = displayRaw,
        animationSpec = if (dragging || steps > 0) snap() else tween(180, easing = FastOutSlowInEasing),
        label = "knobValueAnim",
    )
    val norm = if (log) {
        ((kotlin.math.ln(shownValue.coerceIn(min, max).toDouble()) -
            kotlin.math.ln(min.toDouble())) /
            (kotlin.math.ln(max.toDouble()) - kotlin.math.ln(min.toDouble()))).coerceIn(0.0, 1.0)
    } else {
        ((shownValue - min) / (max - min)).coerceIn(0f, 1f).toDouble()
    }
    // 过载标尺：overloadAmt = 超出阈值的程度（0 刚触线 → 1 顶到 max），
    // 只驱动「盘面光晕强度 + LED 红度」；值弧不参与（恒为品牌青绿）。
    val overloadAmt = if (overloadFrom < max) {
        ((shownValue - overloadFrom) / (max - overloadFrom)).coerceIn(0f, 1f).toFloat()
    } else {
        0f
    }
    // 过载红：越靠右越浓（0.55 → 1.0 alpha），并在 0→1 之间从青绿过渡到红
    val hotColor = ScDecorative.KnobHot
    // 视觉映射加速：线性映射时 1.1（刚过线）只有 0.1，肉眼几乎看不出；
    // 取平方根后 0.1→0.32、0.3→0.55，刚过载就能得到明确提示。
    val overloadVis = kotlin.math.sqrt(overloadAmt)
    // 过载光晕呼吸：只在真正过载时创建动画（不过载的旋钮不占帧循环）。
    // 在 draw 阶段读 .value，因此只触发重绘、不触发重组。
    val glowBreath = if (overloadAmt > 0.01f) {
        rememberInfiniteTransition(label = "knobGlow").animateFloat(
            initialValue = 1f,
            targetValue = 0.42f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2400, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "knobGlowBreath",
        )
    } else {
        null
    }
    // 在组合阶段读取：赋值给普通 Float，重绘由重组驱动（过载旋钮数量极少，代价可忽略）
    val glowPulse = glowBreath?.value ?: 1f
    val ledColor = if (overloadAmt > 0.01f) {
        androidx.compose.ui.graphics.lerp(ScColors.KnobTeal, hotColor, overloadVis)
    } else {
        ScColors.KnobTeal
    }
    // 长按输入：与拖动、双击均不冲突——长按有独立的 500ms 阈值，
    // 不参与双击判定；拖动超出 touch slop 会先消费事件，长按自然失效。
    var showInput by remember { mutableStateOf(false) }
    var inputText by remember { mutableStateOf("") }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        // 无障碍：旋钮是自绘控件，必须显式声明「可调节」语义，否则 TalkBack 只读到一个无名元素。
        modifier = modifier.semantics {
            contentDescription = label
            progressBarRangeInfo = androidx.compose.ui.semantics.ProgressBarRangeInfo(
                current = value,
                range = min..max,
                steps = if (steps > 0) steps - 1 else 0,
            )
            setProgress { target ->
                onValueChange(target.coerceIn(min, max))
                true
            }
        },
    ) {
        Canvas(
            modifier = Modifier
                .size(sizeDp.dp)
                .graphicsLayer {
                    scaleX = pressScale
                    scaleY = pressScale
                }
                // 手势：兼容「垂直拖动」与「绕圆心角度拖动」（起手方向判定）——
                // 垂直：dp 灵敏度（sizeDp×2 拖完全量程，跨密度一致）+ 单步钳制；
                // 角度：atan2(cross,dot) 差分 + ±30°/event 钳制，270° 满量程（对应弧长）；
                // 全程 consume 事件，抢占详情页 verticalScroll 父容器。
                .pointerInput(min, max, log, steps, sizeDp) {
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val minDim = kotlin.math.min(size.width, size.height).toFloat()
                    // 灵敏度按 dp 计：整只旋钮高度（sizeDp）拖 2 倍距离走完全范围
                    val fullRangePx = (sizeDp * 2f).dp.toPx()
                    val lnMin = if (log && min > 0f) kotlin.math.ln(min.toDouble()) else 0.0
                    val lnSpan = if (log && min > 0f && max > min) {
                        kotlin.math.ln(max.toDouble()) - lnMin
                    } else {
                        1.0
                    }
                    fun toNorm(v: Float): Float = if (log) {
                        ((kotlin.math.ln(v.coerceIn(min, max).toDouble()) - lnMin) / lnSpan)
                            .toFloat().coerceIn(0f, 1f)
                    } else {
                        ((v - min) / (max - min)).coerceIn(0f, 1f)
                    }
                    fun fromNorm(n: Float): Float = if (log) {
                        kotlin.math.exp(lnMin + n.coerceIn(0f, 1f) * lnSpan).toFloat()
                    } else {
                        min + n.coerceIn(0f, 1f) * (max - min)
                    }
                    var mode = 0                   // 0 未定 / 1 垂直 / 2 绕圆心角度
                    var accDx = 0f
                    var accDy = 0f
                    val decidePx = 4.dp.toPx()
                    var prevPos = Offset.Zero
                    var normAcc = 0f
                    var lastEmitted = Float.NaN
                    var lastStep = -1
                    var snapLatched = false
                    fun tick() {
                        hapticView.performHapticFeedback(
                            android.view.HapticFeedbackConstants.CLOCK_TICK,
                        )
                    }
                    fun emitNorm(newNorm: Float) {
                        if (steps > 0) {
                            val spanSteps = (steps - 1).coerceAtLeast(1)
                            val idx = (newNorm.coerceIn(0f, 1f) * spanSteps)
                                .roundToInt().coerceIn(0, steps - 1)
                            if (idx != lastStep) {
                                lastStep = idx
                                dragValue = idx.toFloat()
                                changeValue(idx.toFloat())
                                tick()
                            }
                        } else {
                            var v = fromNorm(newNorm)
                            if (bipolar && min < 0f && max > 0f) {
                                val snapTol = (max - min) * 0.012f
                                if (kotlin.math.abs(v) <= snapTol) {
                                    v = 0f
                                    if (!snapLatched) {
                                        snapLatched = true
                                        tick()
                                    }
                                } else if (kotlin.math.abs(v) > snapTol * 2f) {
                                    snapLatched = false
                                }
                            }
                            if (lastEmitted.isNaN() ||
                                kotlin.math.abs(v - lastEmitted) >
                                kotlin.math.max(1e-6f, (max - min) * 0.0002f)
                            ) {
                                lastEmitted = v
                                dragValue = v
                                changeValue(v)
                            }
                        }
                    }
                    detectDragGestures(
                        onDragStart = { start ->
                            dragging = true
                            prevPos = start
                            accDx = 0f
                            accDy = 0f
                            val spanSteps = (steps - 1).coerceAtLeast(1)
                            normAcc = if (steps > 0) {
                                (currentValue / spanSteps).coerceIn(0f, 1f)
                            } else {
                                toNorm(currentValue)
                            }
                            lastEmitted = Float.NaN
                            lastStep = if (steps > 0) {
                                currentValue.roundToInt().coerceIn(0, steps - 1)
                            } else {
                                -1
                            }
                            snapLatched = false
                            val r = kotlin.math.hypot(
                                (start.x - cx).toDouble(), (start.y - cy).toDouble(),
                            )
                            // 起点贴近圆心时角度不稳定 → 直接走垂直模式
                            mode = if (r < minDim * 0.15) 1 else 0
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            val pos = change.position
                            if (mode == 0) {
                                // 用累计位移判方向：onDragStart 给的是越过 touch slop 后的位置，
                                // 不能用 pos-start 判（首帧恒为 0 会永远判成垂直）。
                                accDx += dragAmount.x
                                accDy += dragAmount.y
                                if (kotlin.math.abs(accDx) + kotlin.math.abs(accDy) >= decidePx) {
                                    mode = if (kotlin.math.abs(accDy) >= kotlin.math.abs(accDx)) 1 else 2
                                }
                            }
                            val deltaNorm = if (mode == 1) {
                                // 对齐角度模式 ±30°/270° ≈ ±11%：单次事件增量钳制，防跳变
                                (-dragAmount.y / fullRangePx).coerceIn(-0.12f, 0.12f)
                            } else {
                                val ax = (prevPos.x - cx).toDouble()
                                val ay = (prevPos.y - cy).toDouble()
                                val bx = (pos.x - cx).toDouble()
                                val by = (pos.y - cy).toDouble()
                                val rNow = kotlin.math.hypot(bx, by)
                                if (rNow < minDim * 0.12) {
                                    0f
                                } else {
                                    val cross = ax * by - ay * bx
                                    val dot = ax * bx + ay * by
                                    val deg = Math.toDegrees(kotlin.math.atan2(cross, dot))
                                        .coerceIn(-30.0, 30.0)
                                    (deg / 270.0).toFloat()
                                }
                            }
                            normAcc = (normAcc + deltaNorm).coerceIn(0f, 1f)
                            prevPos = pos
                            emitNorm(normAcc)
                        },
                        onDragEnd = { dragging = false },
                        onDragCancel = { dragging = false },
                    )
                }
                .pointerInput(Unit) {
                    // 独立 pointerInput 与拖动共存：tap 无位移不触发 drag。
                    //   单击/按压 → 提供按压缩放反馈
                    //   双击 → 归位（优先外部 onDoubleTap，其次 resetValue）
                    //   长按 → 弹数字输入框（精调，避免为「输入一个精确值」去反复微拖）
                    // 两者与单击都不冲突，故没有「单击要等双击超时」的 300ms 延迟问题。
                    detectTapGestures(
                        onPress = {
                            tapPressed = true
                            try {
                                tryAwaitRelease()
                            } finally {
                                tapPressed = false
                            }
                        },
                        onDoubleTap = {
                            if (doubleTapCallback != null) {
                                doubleTapCallback?.invoke()
                            } else {
                                resetTarget?.let { changeValue(it) }
                            }
                        },
                        onLongPress = {
                            // 离散档位（steps>0）不弹输入框：值域是档位索引 0..n-1，
                            // 让用户输「3」既不知道对应什么档位，也容易越界。
                            if (steps == 0) {
                                // 必须用 currentValue（rememberUpdatedState），**不能直接读 value**：
                                // pointerInput(Unit) 只在首次组合时创建，闭包捕获的是那一刻的
                                // value——实测弹框会显示应用启动时的旧值（干声 0.9 却读到 1.043）。
                                inputText = fmtKnobNum(currentValue)
                                showInput = true
                            }
                        },
                    )
                },
        ) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val trackR = size.minDimension / 2f - 6f
            // compact：细弧 + 小间隙 → 同样外径下盘面显著变大（用户要求「按钮大一点，
            // 外围圆弧用细线代替」）。默认仍是原来的 22px 粗弧 + 24px 间隙。
            // **注意这里是像素不是 dp**：size.minDimension 本身就是 px，直接写 dp 数值
            // 在 2.5x 屏上只有 1.4dp、几乎看不见，必须经 density 换算。
            val ringW = if (compact) with(knobDensity) { 2.dp.toPx() } else 22f
            val gap = if (compact) with(knobDensity) { 5.dp.toPx() } else 24f
            val discR = trackR - gap
            // 档位模式：槽弧/值弧退役（U8s），改档位 LED 点环；连续模式照旧
            if (steps == 0) {
                // 外围轨道：随主题（浅色=Divider 约等于原 E0E4EA，深色=深灰），告别固定浅色
                drawArc(
                    ScColors.Divider, -225f, 270f, false,
                    topLeft = Offset(cx - trackR, cy - trackR),
                    size = Size(trackR * 2, trackR * 2),
                    style = Stroke(ringW, cap = StrokeCap.Round),
                )
                // 凹面下缘高光：随明暗（ScHighlightBorder 浅色近白、深色极低透明度）
                drawArc(
                    ScHighlightBorder, -217f, 254f, false,
                    topLeft = Offset(cx - trackR + 3.5f, cy - trackR + 3.5f),
                    size = Size((trackR - 3.5f) * 2, (trackR - 3.5f) * 2),
                    style = Stroke(2.5f, cap = StrokeCap.Round),
                )
            }
            // cyan value arc over the groove
            if (steps == 0 && bipolar) {
                // 中点基准弧（U8d）：以 12 点钟（norm=0.5）为锚，向调谐方向延伸
                if (norm > 0.501) {
                    drawArc(
                        ScColors.KnobTeal, -90f, (270.0 * (norm - 0.5)).toFloat(), false,
                        topLeft = Offset(cx - trackR, cy - trackR),
                        size = Size(trackR * 2, trackR * 2),
                        style = Stroke(ringW, cap = StrokeCap.Round),
                    )
                } else if (norm < 0.499) {
                    drawArc(
                        ScColors.KnobTeal,
                        (-225.0 + 270.0 * norm).toFloat(),
                        (270.0 * (0.5 - norm)).toFloat(), false,
                        topLeft = Offset(cx - trackR, cy - trackR),
                        size = Size(trackR * 2, trackR * 2),
                        style = Stroke(ringW, cap = StrokeCap.Round),
                    )
                }
            } else if (steps == 0 && norm > 0.001) {
                // 值弧恒为品牌青绿：过载只由「盘面光晕 + LED」表达，
                // 弧条本身不变色——用户反馈整条弧变红过于喧宾夺主，且与弧的「数值指示」
                // 语义冲突（弧长已经表达了数值大小，颜色不必重复强调）。
                drawArc(
                    ScColors.KnobTeal, -225f, (270f * norm).toFloat(), false,
                    topLeft = Offset(cx - trackR, cy - trackR),
                    size = Size(trackR * 2, trackR * 2),
                    style = Stroke(ringW, cap = StrokeCap.Round),
                )
            }
            // 过载光晕。
            // 前两版都不自然：STROKE + BlurMaskFilter 画出来是一圈**环状光带**——模糊只
            // 柔化了两端，环的内径与外径仍有明显的硬边衰减，看着像给盘面套了个发光橡皮圈。
            // 真实发光是「物体向外渐隐」，没有内圈边界。
            // 现在改成 FILL 实心圆 + 大半径模糊：中心被随后绘制的盘面整块遮住，露出来的
            // 只有盘面边缘向外自然扩散的一圈柔光，内外都没有硬边。
            if (overloadAmt > 0.01f) {
                // 呼吸系数：0.42 ~ 1.0 往返，驱动红光强度与弥散范围
                val breath = glowPulse
                drawIntoCanvas { cv ->
                    // 外层：半径大、模糊大、透明度低 —— 负责远处的弥散
                    val outer = android.graphics.Paint().apply {
                        color = android.graphics.Color.argb(
                            ((55 + 95 * overloadVis) * breath).toInt(), 229, 69, 58,
                        )
                        style = android.graphics.Paint.Style.FILL
                        maskFilter = android.graphics.BlurMaskFilter(
                            22f + 16f * overloadVis,
                            android.graphics.BlurMaskFilter.Blur.NORMAL,
                        )
                        isAntiAlias = true
                    }
                    // 褪光时半径略收，亮时向外推 —— 呼吸不只是明暗，还有扩散感
                    cv.nativeCanvas.drawCircle(cx, cy, discR + 2f + 4f * (1f - breath), outer)
                    // 内层：贴住盘面边缘，透明度高一点 —— 让轮廓处有实感而不发灰
                    val inner = android.graphics.Paint().apply {
                        color = android.graphics.Color.argb(
                            ((45 + 75 * overloadVis) * breath).toInt(), 229, 69, 58,
                        )
                        style = android.graphics.Paint.Style.FILL
                        maskFilter = android.graphics.BlurMaskFilter(
                            9f + 6f * overloadVis,
                            android.graphics.BlurMaskFilter.Blur.NORMAL,
                        )
                        isAntiAlias = true
                    }
                    cv.nativeCanvas.drawCircle(cx, cy, discR - 1f, inner)
                }
            }
            // 盘面投影：原是 alpha 15% 的**硬边圆**，看起来像贴在
            // 旋钮下方的一块灰斑，不像阴影。改为**双层高斯模糊投影**：
            //   近层：偏移 2px、模糊 3px、alpha 20%  → 接触阴影，让旋钮从卡面上「托起」
            //   远层：偏移 5px、模糊 9px、alpha 12%  → 环境阴影，扩大浮起范围
            // 两层叠加后边界自然消散，没有硬边；也补足了三段浅色底卡上「盘面偏灰、
            // 需要一点体积感」的缺口。
            drawIntoCanvas { cv ->
                val near = android.graphics.Paint().apply {
                    color = android.graphics.Color.argb(52, 90, 107, 127)
                    maskFilter = android.graphics.BlurMaskFilter(
                        3f, android.graphics.BlurMaskFilter.Blur.NORMAL,
                    )
                    isAntiAlias = true
                }
                cv.nativeCanvas.drawCircle(cx, cy + 2f, discR, near)
                val far = android.graphics.Paint().apply {
                    color = android.graphics.Color.argb(30, 90, 107, 127)
                    maskFilter = android.graphics.BlurMaskFilter(
                        9f, android.graphics.BlurMaskFilter.Blur.NORMAL,
                    )
                    isAntiAlias = true
                }
                cv.nativeCanvas.drawCircle(cx, cy + 5f, discR * 1.02f, far)
            }
            // 盘面：**一整块微微凸起的球面**。
            // 用径向渐变模拟球体受光——光源在左上偏外，高光落在左上，亮度沿半径连续
            // 衰减到底缘，这才是球体曲率的表达。
            // 之前是三层叠加（斜向金属条纹 + 底部内阴影弧 + 顶部高光弧），每层都在盘面
            // 边缘额外加一道环，观感更像「平面上贴了金属片」而不是球面，故一并撤掉。
            // 盘面配色：**中性偏冷的浅灰**，不是纯白。
            // 纯白在浅色底卡（段色 7%，亮度约 94%）上「发飘」——盘面中心与背景几乎同亮，
            // 缺实体感；只有靠描边硬撑边界，看起来像贴纸而不是凸起的实体。
            // 现在中心 FBFCFF 只比背景亮一点点（球面高光，够亮但不刺）、边缘 CDD4DE
            // 明显沉下去（球体背光侧），明度差拉开了才有厚度。
            // 选冷灰而非暖灰：值弧是青绿 2AA0A0（冷），盘面同冷调才协调；
            // 而三段底卡是米/蓝/紫混色，只有中性偏冷能同时兼容。
            // 深色盘面：明度整体压在 0x3A~0x7A 区间，比窗底 #46545F 略亮一档，
            // 靠高光与背光的明度差维持球面感（深盘面若与底同亮就变成一块平斑）。
            // 深色盘面：
            // 整体提亮一档，但仍保持两端与窗底 (#46545F = 70,84,95) 的关系——
            // 高光明显亮于窗底（形成球面），边缘略暗于窗底（形成下沉边界）。
            // 边缘不能提太多：一旦接近窗底，盘面与窗就糊成一块、失去轮廓。
            val sphereStops = if (darkFace) arrayOf(
                0f to ScDecorative.KnobSphereDarkStart,    // 高光（原 7A8B99，+16）
                0.38f to ScDecorative.KnobSphereDarkMid, // 中间调（原 5F707E，+15）
                0.74f to ScDecorative.KnobSphereDarkLow, // 暗部（原 4A5A67，+11）
                1f to ScDecorative.KnobSphereDarkEnd,    // 边缘（原 3A4854，+4，仍暗于窗底）
            ) else arrayOf(
                0f to ScDecorative.KnobSphereLightStart,   // 高光：略亮于背景，不刺眼
                0.38f to ScDecorative.KnobSphereLightMid, // 中间调
                0.74f to ScDecorative.KnobSphereLightLow, // 暗部
                1f to ScDecorative.KnobSphereLightEnd,    // 边缘：明显下沉，形成实体边界
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colorStops = sphereStops,
                    // 圆心偏移 0.34→0.22：高光更靠近中心，曲面更平
                    center = Offset(cx - discR * 0.22f, cy - discR * 0.24f),
                    // 半径 1.45→1.85：盘面只取渐变最平缓的中段，边缘不会突然压暗
                    radius = discR * 1.85f,
                ),
                radius = discR,
                center = Offset(cx, cy),
            )

            // 淡描边：不论坐在什么底色上，旋钮边界都能立住
            drawCircle(
                color = ScDecorative.KnobRim,
                radius = discR,
                center = Offset(cx, cy),
                style = Stroke(width = 1.2f),
            )
            // LED 尺寸：compact 模式放大到 5%（原 3.5% 在 72dp 旋钮上只有 2.5dp，
            // 拖动时几乎看不见它在转）
            val ledR = size.width * if (compact) 0.05f else 0.035f
            if (steps > 0) {
                // U8s 档位 LED 点环：steps 个点均布 270° 弧（槽轨道半径上），当前档点亮
                val dotR = size.width * 0.05f
                val litIdx = shownValue.roundToInt().coerceIn(0, steps - 1)
                for (i in 0 until steps) {
                    val a = Math.toRadians(-225.0 + 270.0 * i / (steps - 1))
                    val px = cx + (trackR * kotlin.math.cos(a)).toFloat()
                    val py = cy + (trackR * kotlin.math.sin(a)).toFloat()
                    if (i == litIdx) {
                        drawIntoCanvas { cv ->
                            val gp = android.graphics.Paint().apply {
                                setColor(ScDecorative.KnobLedGlowTeal.toArgb())
                                maskFilter = android.graphics.BlurMaskFilter(dotR * 2f, android.graphics.BlurMaskFilter.Blur.NORMAL)
                                isAntiAlias = true
                            }
                            cv.nativeCanvas.drawCircle(px, py, dotR * 1.3f, gp)
                        }
                        drawCircle(
                            Brush.radialGradient(
                                0f to ScDecorative.KnobLedCoreHigh, 0.7f to ScColors.KnobTeal, 1f to ScDecorative.KnobLedCoreEdge,
                            ),
                            radius = dotR,
                            center = Offset(px, py),
                        )
                        drawCircle(
                            ScPalette.White85, radius = dotR * 0.3f,
                            center = Offset(px - dotR * 0.3f, py - dotR * 0.3f),
                        )
                    } else {
                        drawCircle(ScDecorative.KnobLedDotOff, radius = dotR * 0.72f, center = Offset(px, py))
                    }
                }
            } else {
                val angleRad = Math.toRadians(-225.0 + 270.0 * norm)
                val ledDist = discR * 0.66f
                val ledCx = cx + (ledDist * kotlin.math.cos(angleRad)).toFloat()
                val ledCy = cy + (ledDist * kotlin.math.sin(angleRad)).toFloat()
                // gaussian glow via BlurMaskFilter: a small solid circle blurred by
                // Skia = true gaussian falloff (pixel-exact, no stop sampling artifacts).
                drawIntoCanvas { cv ->
                    val gp = android.graphics.Paint().apply {
                        // 过载时灯珠光晕同色转红（ledColor 已按过载量插值）
                        setColor(ledColor.copy(alpha = 0.7f).toArgb())
                        maskFilter = android.graphics.BlurMaskFilter(ledR * 2f, android.graphics.BlurMaskFilter.Blur.NORMAL)   // blur = LED 直径（早期定制版 blurRadius:8 同比例）
                        isAntiAlias = true
                    }
                    cv.nativeCanvas.drawCircle(ledCx, ledCy, ledR * 1.2f, gp)
                }
                // LED body: 正常青绿珠，过载时随 overloadAmt 过渡为红珠
                drawCircle(
                    Brush.radialGradient(
                        0f to androidx.compose.ui.graphics.lerp(Color.White, ledColor, 0.72f),
                        0.7f to ledColor,
                        1f to androidx.compose.ui.graphics.lerp(ledColor, ScDecorative.KnobLedDarkEdge, 0.15f),
                    ),
                    radius = ledR,
                    center = Offset(ledCx, ledCy),
                )
                // specular highlight
                drawCircle(
                    ScPalette.White85, radius = ledR * 0.32f,
                    center = Offset(ledCx - ledR * 0.3f, ledCy - ledR * 0.3f),
                )
            }
            // large dark center value
            drawIntoCanvas { cv ->
                val pt = android.graphics.Paint().apply {
                    // 深盘面用浅字（0xFF2A3038 在深灰上几乎不可见）
                    setColor((if (darkFace) 0xFFE8EFF5 else 0xFF2A3038).toInt())
                    textSize = (discR) * 0.62f * textScale
                    isAntiAlias = true; textAlign = android.graphics.Paint.Align.CENTER
                }
                val shown = format?.invoke(shownValue) ?: if (log) {
                    if (shownValue >= 1000f) "%.1fk".format(shownValue / 1000f) else "%.0f".format(shownValue)
                } else {
                    if (signed) "%+.1f".format(shownValue) else "%.1f".format(shownValue)
                }
                cv.nativeCanvas.drawText(shown, cx, cy + (discR) * 0.24f, pt)
            }
        }
        // label doubles as tap-to-type input
        Text(
            text = label,
            fontSize = labelSize.sp,
            color = labelColor,
            modifier = if (onLabelTap != null) {
                Modifier.clickable { onLabelTap!!() }
            } else {
                Modifier
            },
        )
        // 长按输入框：Dialog 独立浮层，不参与 Column 布局。
        // 输入越界自动钳到 [min, max]，非法文本直接忽略（不改变原值）。
        if (showInput) {
            ScAlertDialog(
                onDismissRequest = { showInput = false },
                title = { Text(label, fontSize = ScType.S15) },
                text = {
                    Column {
                        OutlinedTextField(
                            value = inputText,
                            onValueChange = { inputText = it },
                            singleLine = true,
                            // Decimal 而非 Number：负号与小数点都能输入（EQ 增益、平衡是负值域）
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            label = { Text("${fmtKnobNum(min)} ~ ${fmtKnobNum(max)}", fontSize = ScType.S11) },
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        inputText.trim().toFloatOrNull()?.let { changeValue(it.coerceIn(min, max)) }
                        showInput = false
                    }) { Text(stringResource(R.string.common_confirm)) }
                },
                dismissButton = {
                    TextButton(onClick = { showInput = false }) { Text(stringResource(R.string.common_cancel)) }
                },
            )
        }
    }
}

/** 旋钮数值的紧凑文本形式（整数不带小数点，其余最多 3 位小数、去尾零）。 */
private fun fmtKnobNum(v: Float): String {
    if (v == v.toInt().toFloat()) return "%.0f".format(v)
    return "%.3f".format(v).trimEnd('0').trimEnd('.')
}
