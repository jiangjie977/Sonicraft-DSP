/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * 部分交互与布局参照作者本人维护的定制分支。
 */

package com.jiangjie.Sonicraft.ui

// U4：设计稿 P4 收藏屏 + P5 我的屏（当前以屏组件形态落地，主页顶部临时切换器切换；
// U5 底部 Tab 框架落地后由导航直接挂载）。数据全部接既有 stateFlow：
// 场景组合=userPresets/builtinPresets，我的 EQ 预设=eqUserPresets，收藏脉冲=favoriteIrs∩irLibrary。

import com.jiangjie.Sonicraft.ui.theme.ScDecorative
import com.jiangjie.Sonicraft.ui.theme.ScHighlightBorder
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.delay
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.Popup
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.material3.Slider
import androidx.compose.runtime.rememberCoroutineScope
import android.media.AudioAttributes
import androidx.compose.ui.platform.LocalContext
import com.jiangjie.Sonicraft.R
import com.jiangjie.Sonicraft.privilege.BackendKind
import roro.stellar.StellarHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.jiangjie.Sonicraft.MainViewModel
import com.jiangjie.Sonicraft.ScriptDefaults
import com.jiangjie.Sonicraft.ScriptSamples
import com.jiangjie.Sonicraft.core.SysInfo
import com.jiangjie.Sonicraft.core.audio.AudioFormat
import com.jiangjie.Sonicraft.core.engine.AudioEngine
import com.jiangjie.Sonicraft.core.engine.EngineState
import com.jiangjie.Sonicraft.ui.components.ScAvatar
import com.jiangjie.Sonicraft.ui.components.ScCard
import com.jiangjie.Sonicraft.ui.components.ScCardHeader
import com.jiangjie.Sonicraft.ui.components.ScInset
import com.jiangjie.Sonicraft.ui.components.ScKnob
import com.jiangjie.Sonicraft.ui.components.ScMeter
import com.jiangjie.Sonicraft.ui.components.ScPill
import com.jiangjie.Sonicraft.ui.components.ScPillVariant
import com.jiangjie.Sonicraft.ui.components.ScPowerIcon
import com.jiangjie.Sonicraft.ui.components.ScSoftButton
import com.jiangjie.Sonicraft.ui.components.ScSwitch
import com.jiangjie.Sonicraft.ui.components.scNoRippleClick
import com.jiangjie.Sonicraft.ui.components.ScTextOneLine
import com.jiangjie.Sonicraft.ui.components.ScCompactBreakpoint
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.graphics.SolidColor
import com.jiangjie.Sonicraft.ui.theme.ScCardBrush
import com.jiangjie.Sonicraft.ui.theme.ScColors
import com.jiangjie.Sonicraft.ui.theme.ScType
import com.jiangjie.Sonicraft.ui.theme.ScPalette
import com.jiangjie.Sonicraft.ui.theme.ScElevation
import com.jiangjie.Sonicraft.ui.theme.ScPrimaryBrush
import com.jiangjie.Sonicraft.ui.theme.ScRadius
import com.jiangjie.Sonicraft.ui.theme.ScStarBrush
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import com.jiangjie.Sonicraft.ui.components.ScAlertDialog

// 空间环绕 / 立体声宽度 详情页（从 ScScreens.kt 拆出，纯移动，无逻辑变更）。

/**
 * 空间环绕详情内容。
 *
 * 三块：总控（模式/距离）、声场（环绕/中置/前场增益）、说明。
 * 参数全部实时下发（节点内 20ms 平滑），开关走交叉淡化，无爆音。
 */
@Composable
internal fun ScVsDetailContent(viewModel: MainViewModel) {
    val vsCtx = LocalContext.current
    val vsEnabled by viewModel.vsEnabled.collectAsStateWithLifecycle()
    val vsMode by viewModel.vsMode.collectAsStateWithLifecycle()
    val s71Enabled by viewModel.s71Enabled.collectAsStateWithLifecycle()
    val s71Upmix by viewModel.s71Upmix.collectAsStateWithLifecycle()
    val s71Externalize by viewModel.s71Externalize.collectAsStateWithLifecycle()
    val s71Trims by viewModel.s71Trims.collectAsStateWithLifecycle()
    val s71Mutes by viewModel.s71Mutes.collectAsStateWithLifecycle()
    val s71BassBoost by viewModel.s71BassBoost.collectAsStateWithLifecycle()
    val s71BassMgmt by viewModel.s71BassMgmt.collectAsStateWithLifecycle()
    val s71RearDelay by viewModel.s71RearDelay.collectAsStateWithLifecycle()

    val vsRearSpace by viewModel.vsRearSpace.collectAsStateWithLifecycle()
    val vsHeight by viewModel.vsHeight.collectAsStateWithLifecycle()
    val vsTransProtect by viewModel.vsTransProtect.collectAsStateWithLifecycle()
    val vsDistance by viewModel.vsDistance.collectAsStateWithLifecycle()
    val vsBs775 by viewModel.vsBs775.collectAsStateWithLifecycle()
    val vsDebugRaw by viewModel.vsDebugRaw.collectAsStateWithLifecycle()
    val vsTrims by viewModel.vsTrims.collectAsStateWithLifecycle()
    val vsMutes by viewModel.vsMutes.collectAsStateWithLifecycle()
    val vsRoomSize by viewModel.vsRoomSize.collectAsStateWithLifecycle()
    val vsRoomWet by viewModel.vsRoomWet.collectAsStateWithLifecycle()
    val vsEncodeStrength by viewModel.vsEncodeStrength.collectAsStateWithLifecycle()
    val vsCenterMode by viewModel.vsCenterMode.collectAsStateWithLifecycle()
    val vsDialog by viewModel.vsDialog.collectAsStateWithLifecycle()
    val vsBassEnh by viewModel.vsBassEnh.collectAsStateWithLifecycle()
    val vsBassEnhMode by viewModel.vsBassEnhMode.collectAsStateWithLifecycle()
    val vsRearCenter by viewModel.vsRearCenter.collectAsStateWithLifecycle()
    val vsRearDelay by viewModel.vsRearDelay.collectAsStateWithLifecycle()
    val vsExpanded = rememberExpandedFollowing(vsEnabled, "vs_card")
    // ---- Ambisonic 解码器（第三个空间化器）----
    val vsAmbisonic by viewModel.vsAmbisonic.collectAsStateWithLifecycle()
    val vsAmbiFocus by viewModel.vsAmbiFocus.collectAsStateWithLifecycle()
    val vsAmbiDecoder by viewModel.vsAmbiDecoder.collectAsStateWithLifecycle()
    val vsVbapSpread by viewModel.vsVbapSpread.collectAsStateWithLifecycle()
    val vsHrtfModel by viewModel.vsHrtfModel.collectAsStateWithLifecycle()
    val vsHrtfDensity by viewModel.vsHrtfDensity.collectAsStateWithLifecycle()
    // 三个空间化器任一开启 → 下方三张「公共接口」卡才显示
    // 公共接口只服务三个解码器：3D 空间音频不算在内（它有自己的卡片）
    val surroundActive = vsEnabled || s71Enabled || vsAmbisonic
    // 自检在后台线程跑（会分配内存、算 7 个方位 × 2 轮），结果写回 State 再弹窗
    var vsReport by remember { mutableStateOf<String?>(null) }
    var vsTesting by remember { mutableStateOf(false) }
    var vsTrimOpen by remember { mutableStateOf(false) }

    // 自检报告弹窗：放函数顶层（不受任何折叠/条件影响；后台线程已完成 State 回写）
    vsReport?.let { report ->
        ScAlertDialog(
            onDismissRequest = { vsReport = null },
            title = { Text(stringResource(R.string.sur_selftest_title), fontSize = ScType.S14) },
            text = {
                Text(
                    text = report,
                    fontSize = ScType.S10,
                    lineHeight = 13.sp,
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                    softWrap = false,
                    color = ScColors.TextMain,
                )
            },
            confirmButton = {
                TextButton(onClick = { vsReport = null }) { Text(stringResource(R.string.common_ok)) }
            },
        )
    }

    ScCard(modifier = Modifier.fillMaxWidth(), padded = false) {
        Column(modifier = Modifier.padding(horizontal = 20.dp)) {
            ScSlotHeader(
                title = stringResource(R.string.sur_dec_classic),
                checked = vsEnabled,
                onCheckedChange = { viewModel.setVsEnabled(!vsEnabled) },
                switchEnabled = true,
                expanded = vsExpanded.value,
                onToggleExpand = { vsExpanded.value = !vsExpanded.value },
            )
            if (vsExpanded.value) {
                Column(
                    modifier = Modifier.padding(bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // 三个开关并排（按下=启用，弹起=禁用）
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        VsButtonToggle(
                            label = stringResource(R.string.sur_bs775),
                            checked = vsBs775,
                            enabled = vsEnabled,
                            modifier = Modifier.weight(1f),
                            onCheckedChange = { viewModel.setVsBs775(it) },
                        )
                        VsButtonToggle(
                            label = stringResource(R.string.sur_transient),
                            checked = vsTransProtect,
                            enabled = vsEnabled,
                            modifier = Modifier.weight(1f),
                            onCheckedChange = { viewModel.setVsTransProtect(it) },
                        )
                        VsButtonToggle(
                            label = stringResource(R.string.sur_second_decode),
                            checked = vsEncodeStrength > 0.01f,
                            enabled = vsEnabled,
                            modifier = Modifier.weight(1f),
                            onCheckedChange = { viewModel.setVsSecondDecodeEnabled(it) },
                        )
                    }

                    Text(
                        text = stringResource(R.string.sur_sound_mode),
                        fontSize = ScType.S12,
                        color = ScColors.TextMain,
                        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
                    )
                    VsChoiceRow(
                        options = listOf(stringResource(R.string.sur_mode_atmos), "LCRS", stringResource(R.string.sur_mode_stereo), stringResource(R.string.sur_mode_mono)),
                        selected = vsMode,
                        enabled = vsEnabled,
                        onSelect = viewModel::setVsMode,
                    )




                    // 三个连续量用旋钮：竖直拖动调值 / 双击复位 / 长按精调
                    // 与上方「声场模式」按钮留出间距，避免旋钮顶部贴住按钮底边
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 14.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        ScKnob(
                            label = stringResource(R.string.sur_distance),
                            value = vsDistance,
                            min = 0f,
                            max = 1f,
                            sizeDp = 94,
                            textScale = 0.60f,
                            format = { "%.2f".format(it) },
                            resetValue = 0.5f,
                            onValueChange = viewModel::setVsDistance,
                        )
                        ScKnob(
                            label = stringResource(R.string.sur_height),
                            value = vsHeight,
                            min = 0f,
                            max = 1f,
                            sizeDp = 94,
                            textScale = 0.60f,
                            format = { "%.2f".format(it) },
                            resetValue = 0.5f,
                            onValueChange = viewModel::setVsHeight,
                        )
                        ScKnob(
                            label = stringResource(R.string.sur_space),
                            value = vsRearSpace,
                            min = 0f,
                            max = 1f,
                            sizeDp = 94,
                            textScale = 0.60f,
                            format = { "%.2f".format(it) },
                            resetValue = 0.5f,
                            onValueChange = viewModel::setVsRearSpace,
                        )
                    }

                    // （二级解码开关已并入顶部按钮排）
                    if (vsEncodeStrength > 0.01f) {
                        VsGainRow(
                            label = stringResource(R.string.sur_downmix),
                            value = vsEncodeStrength,
                            range = 0f..1f,
                            suffix = "",
                            enabled = vsEnabled,
                            onChange = viewModel::setVsEncodeStrength,
                        )
                    }


                }
            }
        }
    }

    // 空间环绕 · 公共接口：以下参数对**所有**环绕模式生效（房间 / 中置 / 对话 /
    // 低音 / 后中置），新增环绕模式时直接复用，不必重复实现。
    // ==================== 解码器：Ambisonic（与经典环绕 / 7.1 环绕 互斥）====================
    // 二阶 HOA：10 声源 → 9 通道球谐 → 12 虚拟扬声器（8 水平 45° 等距 + 4 上方 35°）→ HRTF。
    // 与经典环绕共用同一个 native 节点，只切换解码方式，因此两者不能同时开。
    val ambiExpanded = rememberExpandedFollowing(vsAmbisonic, "ambi_card")
    ScCard(modifier = Modifier.fillMaxWidth(), padded = false) {
        Column(modifier = Modifier.padding(horizontal = 20.dp)) {
            ScSlotHeader(
                title = stringResource(R.string.sur_dec_ambisonic),
                checked = vsAmbisonic,
                onCheckedChange = { viewModel.setAmbisonicEnabled(it) },
                switchEnabled = true,
                expanded = ambiExpanded.value,
                onToggleExpand = { ambiExpanded.value = !ambiExpanded.value },
            )
            if (ambiExpanded.value) {
                Column(
                    modifier = Modifier.padding(bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // 解码方式：同一组 12 只虚拟扬声器，两种算法
                    Text(
                        text = stringResource(R.string.sur_decode_type),
                        fontSize = ScType.S12,
                        color = ScColors.TextSub,
                    )
                    VsChoiceRow(
                        options = listOf(stringResource(R.string.sur_hoa), stringResource(R.string.sur_vbap)),
                        selected = if (vsAmbiDecoder == 2) 1 else 0,
                        enabled = vsAmbisonic,
                        onSelect = { viewModel.setVsAmbiDecoder(if (it == 1) 2 else 1) },
                    )
                    // 旋钮自带外发光，紧贴上方按钮会显得"顶住"——额外留 10dp
                    Spacer(modifier = Modifier.height(10.dp))
                    // HOA 只有三个客观参数 → 一行放下；VBAP 多一个扩散 → 两两成行
                    if (vsAmbiDecoder == 2) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                        ) {
                            // VBAP 只点亮 2 只扬声器，加一点扩散能减轻"硬点"
                            AmbiKnob(
                                label = stringResource(R.string.sur_vbap_spread),
                                value = vsVbapSpread,
                                max = 1f,
                                modifier = Modifier.weight(1f),
                                sizeDp = 84,
                                onChange = { viewModel.setVsVbapSpread(it) },
                            )
                            AmbiKnob(
                                label = stringResource(R.string.sur_focus),
                                value = vsAmbiFocus,
                                max = 1f,
                                modifier = Modifier.weight(1f),
                                sizeDp = 84,
                                onChange = { viewModel.setAmbiFocus(it) },
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                        ) {
                            AmbiKnob(
                                label = stringResource(R.string.sur_height_strength),
                                value = vsHeight,
                                max = 1f,
                                modifier = Modifier.weight(1f),
                                sizeDp = 84,
                                onChange = { viewModel.setVsHeight(it) },
                            )
                            AmbiKnob(
                                label = stringResource(R.string.sur_spread),
                                value = vsRearSpace,
                                max = 2f,
                                modifier = Modifier.weight(1f),
                                sizeDp = 84,
                                onChange = { viewModel.setVsRearSpace(it) },
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                        ) {
                            AmbiKnob(
                                label = stringResource(R.string.sur_focus),
                                value = vsAmbiFocus,
                                max = 1f,
                                modifier = Modifier.weight(1f),
                                onChange = { viewModel.setAmbiFocus(it) },
                            )
                            AmbiKnob(
                                label = stringResource(R.string.sur_height_strength),
                                value = vsHeight,
                                max = 1f,
                                modifier = Modifier.weight(1f),
                                onChange = { viewModel.setVsHeight(it) },
                            )
                            AmbiKnob(
                                label = stringResource(R.string.sur_spread),
                                value = vsRearSpace,
                                max = 2f,
                                modifier = Modifier.weight(1f),
                                onChange = { viewModel.setVsRearSpace(it) },
                            )
                        }
                    }
                    ScInfoChip(body = stringResource(R.string.sur_ambi_info), title = stringResource(R.string.effect_surround))
                    // 同上：说明按钮与卡片下边框之间留出呼吸
                    Spacer(modifier = Modifier.height(6.dp))
                }
            }
        }
    }

    // ==================== 解码器：7.1 环绕（与经典环绕互斥）====================
    // 独立效果器：7.1 上混 + HRTF 双耳化（算法参考开源项目 Surround71）。
    // 与经典环绕互斥——两个空间化器同时开启会叠加成乱声，VM 层已做自动关闭。
    val s71Expanded = rememberExpandedFollowing(s71Enabled, "s71_card")
    ScCard(modifier = Modifier.fillMaxWidth(), padded = false) {
        Column(modifier = Modifier.padding(horizontal = 20.dp)) {
            ScSlotHeader(
                title = stringResource(R.string.sur_dec_71),
                checked = s71Enabled,
                onCheckedChange = { viewModel.setS71Enabled(it) },
                switchEnabled = true,
                expanded = s71Expanded.value,
                onToggleExpand = { s71Expanded.value = !s71Expanded.value },
            )
            if (s71Expanded.value) {
                Column(
                    modifier = Modifier.padding(bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // 旋钮自带外发光，紧贴卡头会显得顶住
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        ScKnob(
                            label = stringResource(R.string.sur_upmix),
                            value = s71Upmix,
                            min = 0f,
                            max = 1f,
                            sizeDp = 94,
                            textScale = 0.60f,
                            format = { "%.2f".format(it) },
                            resetValue = 0.85f,
                            onValueChange = viewModel::setS71Upmix,
                        )
                        ScKnob(
                            label = stringResource(R.string.sur_externalize),
                            value = s71Externalize,
                            min = 0f,
                            max = 1f,
                            sizeDp = 94,
                            textScale = 0.60f,
                            format = { "%.2f".format(it) },
                            resetValue = 0.35f,
                            onValueChange = viewModel::setS71Externalize,
                        )
                        ScKnob(
                            label = stringResource(R.string.sur_rear_delay),
                            value = s71RearDelay,
                            min = 0f,
                            max = 20f,
                            sizeDp = 94,
                            textScale = 0.55f,
                            format = { "%.1f".format(it) },
                            resetValue = 0f,
                            onValueChange = viewModel::setS71RearDelay,
                        )
                    }
                    Text(
                        text = if (s71Enabled) {
                            stringResource(R.string.sur_71_active)
                        } else {
                            stringResource(R.string.sur_not_enabled)
                        },
                        fontSize = ScType.S11,
                        color = if (s71Enabled) ScColors.Primary else ScColors.TextSub,
                    )
                    ScInfoChip(body = stringResource(R.string.sur_71_info), title = stringResource(R.string.effect_surround))
                }
            }
        }
    }

    // 三个空间化器全关时，公共接口整体隐藏（它们只对"正在跑的环绕"有意义）
    if (surroundActive) {
    val publicExpanded = rememberExpandedFollowing(false, "vs_public_card")
    ScCard(modifier = Modifier.fillMaxWidth(), padded = false) {
        Column(modifier = Modifier.padding(horizontal = 20.dp)) {
            ScSlotHeader(
                title = stringResource(R.string.sur_public_title),
                checked = false,
                onCheckedChange = {},
                switchEnabled = false,
                expanded = publicExpanded.value,
                onToggleExpand = { publicExpanded.value = !publicExpanded.value },
                showSwitch = false,
            )
            if (publicExpanded.value) {
                    // ---- HRTF 模型（影响两个环绕引擎的双耳渲染）----
                    // 0 = 参数化（低算力）；1..5 = 实测 HRIR，557 tap 卷积
                    Text(
                        text = stringResource(R.string.sur_hrtf_model),
                        fontSize = ScType.S12,
                        color = ScColors.TextMain,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    // 三行共用同一个模型下标：不在本行的候选项必须不选中（-1）。
                    // 直接 coerceIn(0,2) 会把 0..2 的模型映射成本行第 0 项，导致多行同时高亮。
                    //
                    // 行距单独给 14dp（放在内层 Column 里，不受外层 spacedBy 影响）：
                    // 按钮高 40dp，默认间距下两行几乎贴在一起，手指容易点到相邻行。
                    // HRTF 模型：下拉选择（8 个选项，按钮墙太占空间）
                    val hrtfModelNames = listOf(
                        stringResource(R.string.sur_hrtf_param),
                        "KEMAR",
                        "K-Hannover",
                        "CIPIC",
                        stringResource(R.string.sur_hrtf_param_plus),
                        "SADIE",
                        stringResource(R.string.sur_hrtf_wanxiang),
                    )
                    var hrtfMenu by remember { mutableStateOf(false) }
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(42.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (surroundActive) ScColors.Inset else ScColors.Divider.copy(alpha = 0.5f))
                                .clickable(enabled = surroundActive) { hrtfMenu = true }
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = hrtfModelNames.getOrElse(vsHrtfModel) { stringResource(R.string.sur_hrtf_param) },
                                fontSize = ScType.S13,
                                color = ScColors.TextMain,
                            )
                            Spacer(modifier = Modifier.weight(1f))
                            Text("▾", fontSize = ScType.S12, color = ScColors.TextSub)
                        }
                        DropdownMenu(expanded = hrtfMenu, onDismissRequest = { hrtfMenu = false }) {
                            hrtfModelNames.forEachIndexed { i, name ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            name, fontSize = ScType.S13,
                                            color = if (i == vsHrtfModel) ScColors.Primary else ScColors.TextMain,
                                        )
                                    },
                                    onClick = {
                                        viewModel.setVsHrtfModel(i)
                                        hrtfMenu = false
                                    },
                                )
                            }
                        }
                    }

                    // ---- HRTF 方位密度（仅实测模型生效；参数化模型忽略）----
                    Text(
                        text = stringResource(R.string.sur_hrtf_density),
                        fontSize = ScType.S12,
                        color = ScColors.TextMain,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    VsChoiceRow(
                        options = listOf(stringResource(R.string.sur_density_8), stringResource(R.string.sur_density_high)),
                        selected = vsHrtfDensity,
                        enabled = surroundActive && vsHrtfModel in 1..5,
                        onSelect = { viewModel.setVsHrtfDensity(it == 1) },
                    )

                    // ---- 房间（RIR 卷积，预设名与卷积器一致：小房间/客厅/音乐厅/大教堂）----
                    Text(
                        text = stringResource(R.string.sur_room),
                        fontSize = ScType.S12,
                        color = ScColors.TextMain,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    VsChoiceRow(
                        options = listOf(stringResource(R.string.common_off), stringResource(R.string.sur_room_small), stringResource(R.string.sur_room_living), stringResource(R.string.sur_room_hall), stringResource(R.string.sur_room_cathedral)),
                        selected = vsRoomSize,
                        enabled = surroundActive,
                        onSelect = viewModel::setVsRoomSize,
                    )

                    // ---- 中置模式（关 / 前中置 / 混入前置）----
                    Text(
                        text = stringResource(R.string.sur_center_mode),
                        fontSize = ScType.S12,
                        color = ScColors.TextMain,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    // 中置模式三选项 + 后中置开关，同一行四个按钮
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        // 三态轮切：关闭 → 前中置 → 混入前置 → 关闭（单击循环）
                        val centerModeName = listOf(
                            stringResource(R.string.sur_center_off),
                            stringResource(R.string.sur_center_front),
                            stringResource(R.string.sur_center_mix),
                        ).getOrElse(vsCenterMode) { stringResource(R.string.sur_center_off) }
                        // 关闭=灰；前中置=主色；混入前置=80% 橙（语义上更"重"，与前两者区分）
                        val centerActive = vsCenterMode != 0
                        val centerBg = when {
                            !surroundActive -> ScColors.Inset.copy(alpha = 0.4f)
                            vsCenterMode == 2 -> ScColors.Warn.copy(alpha = 0.8f)
                            vsCenterMode == 1 -> ScColors.Primary
                            else -> ScColors.Inset
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(centerBg)
                                .then(
                                    if (surroundActive) {
                                        Modifier.scNoRippleClick {
                                            viewModel.setVsCenterMode((vsCenterMode + 1) % 3)
                                        }
                                    } else {
                                        Modifier
                                    },
                                )
                                .padding(vertical = 10.dp, horizontal = 2.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = centerModeName,
                                fontSize = ScType.S12,
                                maxLines = 1,
                                fontWeight = FontWeight.Bold,
                                color = when {
                                    !surroundActive -> ScColors.TextSub.copy(alpha = 0.5f)
                                    centerActive -> Color.White
                                    else -> ScColors.TextSub
                                },
                            )
                        }
                        // 7.1 环绕没有「后中置」这一路 —— 该模式下隐藏此开关
                        if (!s71Enabled) {
                            VsButtonToggle(
                                label = stringResource(R.string.sur_rear_center),
                                checked = vsRearCenter,
                                enabled = surroundActive,
                                modifier = Modifier.weight(1f),
                                onCheckedChange = { viewModel.setVsRearCenter(it) },
                            )
                        }
                    }

                    // ---- 低音增强（对数域谐波）：滑条改为最下方旋钮 ----

                    Text(
                        text = stringResource(R.string.sur_lfe_source),
                        fontSize = ScType.S12,
                        color = ScColors.TextMain,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    VsChoiceRow(
                        options = listOf(stringResource(R.string.sur_lfe_from_lfe), stringResource(R.string.sur_lfe_from_front)),
                        selected = vsBassEnhMode,
                        enabled = surroundActive,
                        onSelect = viewModel::setVsBassEnhMode,
                    )

                    // ---- 其他控制：声道 Trim（折叠）/ 声像定位自检 ----
                    Text(
                        text = stringResource(R.string.sur_other_controls),
                        fontSize = ScType.S12,
                        color = ScColors.TextMain,
                        modifier = Modifier.padding(top = 14.dp),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (vsTrimOpen) ScColors.Primary else ScColors.Inset)
                                .then(
                                    if (surroundActive) {
                                        Modifier.clickable { vsTrimOpen = !vsTrimOpen }
                                    } else Modifier,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                stringResource(R.string.sur_channel_trim),
                                fontSize = ScType.S12,
                                color = if (vsTrimOpen) Color.White else ScColors.TextMain,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(ScColors.Inset)
                                .then(
                                    if (surroundActive && !vsTesting) {
                                        Modifier.clickable {
                                            viewModel.uiDiag("声像定位按钮点击")
                                            vsTesting = true
                                            Thread {
                                                viewModel.uiDiag("自检线程启动")
                                                val res = runCatching { viewModel.runVirtualSurroundSelfTest() }
                                                viewModel.uiDiag(
                                                    "自检返回: " + (res.getOrNull()?.take(60)
                                                        ?: ("异常 " + res.exceptionOrNull()?.javaClass?.simpleName)),
                                                )
                                                // 必须回 UI 线程写 State：后台线程写 mutableStateOf
                                                // 不保证触发重组，弹窗不会出现（实测踩坑）。
                                                android.os.Handler(android.os.Looper.getMainLooper()).post {
                                                    res.onSuccess {
                                                        vsReport = it.ifBlank { vsCtx.getString(R.string.sur_selftest_not_ready) }
                                                    }.onFailure {
                                                        vsReport = vsCtx.getString(R.string.sur_selftest_error, it.javaClass.simpleName, it.message ?: "")
                                                    }
                                                    vsTesting = false
                                                }
                                            }.start()
                                        }
                                    } else Modifier,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                if (vsTesting) stringResource(R.string.sur_selftest_running) else stringResource(R.string.sur_selftest_btn),
                                fontSize = ScType.S12,
                                color = ScColors.TextMain,
                            )
                        }
                    }


                // 房间为「关」时混响量不生效 —— 只用于下方提示文案
                val roomWetEnabled = surroundActive && vsRoomSize > 0
                // 三个连续量用旋钮（与经典环绕卡同一套 ScKnob 样式）
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 14.dp),
                    // 三个旋钮各占 1/3 等宽单元格：混响量外套了 8dp padding
                    // （给 alpha 图层留空），用 SpaceEvenly 的话它的宽度不一样、
                    // 相邻间距会不均匀；改成等宽单元格后间距恒定。
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // 房间为「关」时混响量不生效 → 用 alpha 压暗。
                    // 关键：padding 必须放在 alpha 的**内层**。
                    // alpha 会把子树渲染进离屏图层并按图层 bounds 裁剪；
                    // padding 在内层时，图层比旋钮大一圈，外发光落在图层内不会被切。
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        Box(
                            modifier = Modifier
                                .alpha(if (roomWetEnabled) 1f else 0.45f)
                                .padding(8.dp),
                        ) {
                            ScKnob(
                                label = stringResource(R.string.sur_reverb_amount),
                                value = vsRoomWet,
                                min = 0f,
                                max = 1f,
                                sizeDp = 94,
                                textScale = 0.60f,
                                format = { "%.2f".format(it) },
                                resetValue = 0.3f,
                                onValueChange = viewModel::setVsRoomWet,
                            )
                        }
                    }
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        ScKnob(
                            label = stringResource(R.string.sur_dialog_clarity),
                            value = vsDialog,
                            min = -6f,
                            max = 6f,
                            sizeDp = 94,
                            textScale = 0.60f,
                            bipolar = true,
                            format = { "%+.1f dB".format(it) },
                            resetValue = 0f,
                            onValueChange = viewModel::setVsDialog,
                        )
                    }
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        ScKnob(
                            label = stringResource(R.string.lows_section_boost),
                            value = vsBassEnh,
                            min = 0f,
                            max = 1f,
                            sizeDp = 94,
                            textScale = 0.60f,
                            format = { "%.2f".format(it) },
                            resetValue = 0f,
                            onValueChange = viewModel::setVsBassEnh,
                        )
                    }
                }

                // LFE 电平 / 低音管理：仅 Surround71 有这两级（矩阵环绕的 LFE 电平由
                // 「声道 Trim · LFE」与「低音增强」共同承担），因此只在 S71 开启时可调。
                if (s71Enabled) Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 14.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    ScKnob(
                        label = stringResource(R.string.sur_lfe_level),
                        value = s71BassBoost,
                        min = 0f,
                        max = 12f,
                        sizeDp = 94,
                        textScale = 0.60f,
                        format = { "%+.1f".format(it) },
                        resetValue = 2f,
                        onValueChange = viewModel::setS71BassBoost,
                    )
                    ScKnob(
                        label = stringResource(R.string.sur_bass_mgmt),
                        value = s71BassMgmt,
                        min = 0f,
                        max = 1f,
                        sizeDp = 94,
                        textScale = 0.60f,
                        format = { "%.2f".format(it) },
                        resetValue = 0.25f,
                        onValueChange = viewModel::setS71BassMgmt,
                    )
                }

                    if (vsRearCenter && !s71Enabled) {
                        VsGainRow(
                            label = stringResource(R.string.sur_rear_center_delay),
                            value = vsRearDelay,
                            range = 0f..15f,
                            suffix = " ms",
                            enabled = surroundActive,
                            onChange = viewModel::setVsRearDelay,
                        )
                    }

                if (vsTrimOpen) {
                    Column(modifier = Modifier.padding(top = 14.dp)) {
            if (vsTrimOpen) {
                                        Column(modifier = Modifier.padding(bottom = 20.dp)) {
                                            // 横向滚动：经典环绕 7 列 / 7.1 环绕 8 列，每列 52dp 固定宽，
                                            // 总宽超出屏幕时左右滑动查看（原来 SpaceEvenly 会被压扁到挤在一起）
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .horizontalScroll(rememberScrollState())
                                                    .padding(top = 8.dp, bottom = 4.dp),
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            ) {
                                                // 按「当前实际生效的解码器」切换声道列表：
                                                //   经典环绕 / Ambisonic → L / C / R / SL / SR / CS / LFE（7 路，即 HOA 的 6 声源 + LFE）
                                                //   7.1 环绕 → FL / FR / FC / LFE / BL / BR / SL / SR（8 路，顺序同 C++ 枚举）
                                                // Ambisonic 的 4 路「上方声源」由 FL/FR/SL/SR 的 >3 kHz 派生，
                                                // 电平由「高度强度（上方包围）」控制，不单列 Trim。
                                                val s71Mode = s71Enabled && !vsEnabled
                                                val names = if (s71Mode) {
                                                    listOf("FL", "FR", "FC", "LFE", "BL", "BR", "SL", "SR")
                                                } else {
                                                    listOf("L", "C", "R", "SL", "SR", "CS", "LFE")
                                                }
                                                names.forEachIndexed { index, name ->
                                                    VsTrimColumn(
                                                        name = name,
                                                        value = if (s71Mode) {
                                                            s71Trims.getOrElse(index) { 0f }
                                                        } else {
                                                            vsTrims.getOrElse(index) { 0f }
                                                        },
                                                        muted = if (s71Mode) {
                                                            s71Mutes.getOrElse(index) { 0f } > 0.5f
                                                        } else {
                                                            vsMutes.getOrElse(index) { 0f } > 0.5f
                                                        },
                                                        enabled = surroundActive,
                                                        onValue = {
                                                            if (s71Mode) viewModel.setS71Trim(index, it)
                                                            else viewModel.setVsTrim(index, it)
                                                        },
                                                        onMute = {
                                                            if (s71Mode) viewModel.setS71Mute(index, it)
                                                            else viewModel.setVsMute(index, it)
                                                        },
                                                    )
                                                }
                                            }
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.End,
                                            ) {
                                                TextButton(onClick = {
                                                    if (s71Enabled && !vsEnabled) viewModel.resetS71Trims() else viewModel.resetVsTrims()
                                                }) {
                                                    Text(stringResource(R.string.sur_reset_defaults), fontSize = ScType.S12)
                                                }
                                            }
                        
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.sur_decode_only),
                                                    fontSize = ScType.S12,
                                                    color = ScColors.TextMain,
                                                    modifier = Modifier.weight(1f),
                                                )
                                                ScTinySwitch(
                                                    checked = vsDebugRaw,
                                                    onCheckedChange = { viewModel.setVsDebugRaw(it) },
                                                )
                                            }
                                            Text(
                                                text = stringResource(R.string.sur_scroll_channels),
                                                fontSize = ScType.S10,
                                                color = ScColors.TextSub,
                                                modifier = Modifier.padding(bottom = 4.dp),
                                            )
                                            ScInfoChip(body = stringResource(R.string.sur_trim_info), title = stringResource(R.string.effect_surround))
                                        }
                                    }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                ScInfoChip(body = stringResource(R.string.sur_public_info), title = stringResource(R.string.effect_surround))
                // 公共接口块没有内层 Column 的底部内边距，这里补一段，避免说明按钮贴住卡片下边框
                Spacer(modifier = Modifier.height(18.dp))
            }
        }
    }

    // 公共接口 · 声道 Trim：7 路独立增益 + 静音（所有环绕模式共用同一套 7 声道布局）
    val trimExpanded = rememberExpandedFollowing(false, "vs_trim_card")

    // 公共接口 · 声像定位自检：验证 7 声道布局的 ITD/ILD，与模式无关，故同属公共能力
    val testExpanded = rememberExpandedFollowing(false, "vs_selftest_card")
    }   // ← 结束 if (surroundActive)：3D 卡片必须在它之外，独立于解码器开关

    // 3D 空间音频（独立效果器）：SADIE II 真人 HRTF，与三种解码器四选一互斥。
    // **显示独立**：不随上方解码器开关隐藏；仅自己的开关控制节点旁路。
    val spatial3DEnabled by viewModel.spatial3DEnabled.collectAsStateWithLifecycle()
    val spatial3DAzimuth by viewModel.spatial3DAzimuth.collectAsStateWithLifecycle()
    val spatial3DMode by viewModel.spatial3DMode.collectAsStateWithLifecycle()
    val spatial3DSpeed by viewModel.spatial3DSpeed.collectAsStateWithLifecycle()
    val spatial3DElevation by viewModel.spatial3DElevation.collectAsStateWithLifecycle()
    val spatial3DFrontBack by viewModel.spatial3DFrontBack.collectAsStateWithLifecycle()
    // 与空间环绕其余卡片统一：开关切换时自动展开/收起；
    // 标题行任何开关状态下都可手动折叠/展开（关闭态也能展开查看参数）。
    val spatial3DExpand = rememberExpandedFollowing(spatial3DEnabled, "spatial3d_card")
    ScCard(modifier = Modifier.fillMaxWidth(), padded = false) {
        Column(modifier = Modifier.padding(horizontal = 20.dp)) {
            ScSlotHeader(
                title = stringResource(R.string.effect_spatial3d),
                checked = spatial3DEnabled,
                onCheckedChange = { viewModel.setSpatial3DEnabled(it) },
                switchEnabled = true,
                expanded = spatial3DExpand.value,
                onToggleExpand = { spatial3DExpand.value = !spatial3DExpand.value },
            )
            if (spatial3DExpand.value) {
                Column(
                    modifier = Modifier.padding(bottom = 26.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // 方位盘（可拖锚点）：替代旧旋钮，视觉与交互按效果图
                    Spatial3DStage(
                        azimuth = spatial3DAzimuth,
                        elevation = spatial3DElevation,
                        enabled = spatial3DEnabled && spatial3DMode == 0,
                        onDrag = { az, el ->
                            viewModel.setSpatial3DAzimuth(az)
                            viewModel.setSpatial3DElevation(el)
                        },
                    )
                    // 读数：方位 / ITD 近似 / ILD 近似
                    val azRad = Math.toRadians(spatial3DAzimuth.toDouble())
                    val front = minOf(Math.abs(azRad), Math.PI - Math.abs(azRad))
                    val itdUs = ((0.0875 / 343.0) * (front + Math.sin(front)) * 1e6).toInt()
                    val ildDb = -16.0 * Math.sin(azRad)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Spatial3DReadout(stringResource(R.string.sur_azimuth), "%.0f°".format(spatial3DAzimuth), Modifier.weight(1f))
                        Spatial3DReadout(stringResource(R.string.sur_elevation), "%.0f°".format(spatial3DElevation), Modifier.weight(1f))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Spatial3DReadout(stringResource(R.string.sur_itd_est), "$itdUs µs", Modifier.weight(1f))
                        Spatial3DReadout(stringResource(R.string.sur_ild_est), "%.1f dB".format(ildDb), Modifier.weight(1f))
                    }
                    // 四个运行方式按钮（2x2）
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Spatial3DModeButton(stringResource(R.string.sur_mode_fixed), 0, spatial3DMode, Modifier.weight(1f)) {
                                viewModel.setSpatial3DMode(0)
                            }
                            Spatial3DModeButton(stringResource(R.string.sur_mode_cw), 1, spatial3DMode, Modifier.weight(1f)) {
                                viewModel.setSpatial3DMode(1)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Spatial3DModeButton(stringResource(R.string.sur_mode_ccw), 2, spatial3DMode, Modifier.weight(1f)) {
                                viewModel.setSpatial3DMode(2)
                            }
                            Spatial3DModeButton(stringResource(R.string.sur_mode_random), 3, spatial3DMode, Modifier.weight(1f)) {
                                viewModel.setSpatial3DMode(3)
                            }
                        }
                    }
                    // 前后方位增强（默认关）：开启后对后方 IR 加深 8k 陷波，强化"后"感
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(stringResource(R.string.sur_fb_enhance), fontSize = ScType.S11, color = ScColors.TextMain)
                        Text(stringResource(R.string.sur_fb_note), fontSize = ScType.S10, color = ScColors.TextSub)
                        Spacer(modifier = Modifier.weight(1f))
                        ScTinySwitch(
                            checked = spatial3DFrontBack,
                            onCheckedChange = { viewModel.setSpatial3DFrontBack(it) },
                        )
                    }
                    // 速度（旋转/随机模式才显示）
                    if (spatial3DMode != 0) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(stringResource(R.string.sur_speed), fontSize = ScType.S11, color = ScColors.TextMain)
                            androidx.compose.material3.Slider(
                                value = spatial3DSpeed,
                                onValueChange = { viewModel.setSpatial3DSpeed(it) },
                                valueRange = 10f..360f,
                                modifier = Modifier.weight(1f),
                            )
                            Text("%.0f°/s".format(spatial3DSpeed), fontSize = ScType.S11, color = ScColors.TextSub)
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        ScInfoChip(
                            body = stringResource(R.string.sur_3d_info),
                            title = stringResource(R.string.effect_spatial3d),
                        )
                    }
                }
}
        }
    }
    // 差分环绕（独立效果器）：右声道 250Hz 分频 + 高频延迟制造左右耳时间差。
    // 受空间环绕总闸控制；开关独立，可与上方任一解码器/3D 同时生效，不互斥。
    val diffSurroundEnabled by viewModel.diffSurroundEnabled.collectAsStateWithLifecycle()
    val diffSurroundDelayMs by viewModel.diffSurroundDelayMs.collectAsStateWithLifecycle()
    // 同上：自动跟随开关展开/收起，标题行任意状态可手动折叠/展开。
    val diffSurroundExpand = rememberExpandedFollowing(diffSurroundEnabled, "diff_surround_card")
    ScCard(modifier = Modifier.fillMaxWidth(), padded = false) {
        Column(modifier = Modifier.padding(horizontal = 20.dp)) {
            ScSlotHeader(
                title = stringResource(R.string.effect_diff_surround),
                checked = diffSurroundEnabled,
                onCheckedChange = { viewModel.setDiffSurroundEnabled(!diffSurroundEnabled) },
                switchEnabled = true,
                expanded = diffSurroundExpand.value,
                onToggleExpand = { diffSurroundExpand.value = !diffSurroundExpand.value },
            )
            if (diffSurroundExpand.value) {
                Column(
                    modifier = Modifier.padding(top = 4.dp, bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Slider(
                        value = diffSurroundDelayMs,
                        onValueChange = { viewModel.setDiffSurroundDelayMs(it) },
                        valueRange = 0f..30f,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = stringResource(R.string.sur_diff_delay, "%.1f".format(diffSurroundDelayMs)),
                        fontSize = ScType.S11,
                        color = ScColors.TextSub,
                    )
                }
            }
        }
    }
}

/** 3D 方位读数小框（标签 + 值） */
@Composable
private fun Spatial3DReadout(label: String, value: String, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(ScColors.Inset)
            .border(1.dp, ScHighlightBorder, shape)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(label, fontSize = ScType.S10, color = ScColors.TextSub)
        Text(value, fontSize = ScType.S14, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
            color = ScColors.TextMain)
    }
}

/** 3D 运行方式按钮（选中 = 主色填充 + 白字） */
@Composable
private fun Spatial3DModeButton(
    text: String,
    mode: Int,
    selected: Int,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val active = mode == selected
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .height(38.dp)
            .clip(shape)
            .background(if (active) ScColors.Primary else ScColors.Inset)
            .border(
                1.dp,
                if (active) ScColors.Primary.copy(alpha = 0.55f) else ScHighlightBorder,
                shape,
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = ScType.S12,
            fontWeight = if (active) androidx.compose.ui.text.font.FontWeight.Bold
            else androidx.compose.ui.text.font.FontWeight.Normal,
            color = if (active) Color.White else ScColors.TextMain,
        )
    }
}

/**
 * 3D 方位盘：同心圆 + 十字线 + 头部 + 可拖锚点。
 *
 * 锚点拖动 = 手绘方位（仅 enabled 时可用）；旋转/随机模式下锚点随 azimuth 自动移动。
 * 坐标约定：0=正前（上），+90=右，±180=后。
 */
@Composable
private fun Spatial3DStage(
    azimuth: Float,
    elevation: Float,
    enabled: Boolean,
    onDrag: (Float, Float) -> Unit,
) {
    val dark = ScColors.Page.red < 0.3f
    val stageShape = RoundedCornerShape(14.dp)
    val lineStrong = ScColors.TextSub.copy(alpha = if (dark) 0.52f else 0.42f)
    val lineSoft = ScColors.TextSub.copy(alpha = if (dark) 0.30f else 0.24f)
    val axisColor = ScColors.TextSub.copy(alpha = if (dark) 0.40f else 0.30f)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(260.dp)
            .clip(stageShape)
            .background(ScColors.Inset)
            // 顶部叠一层极淡主色微光，打破大片均质灰面
            .background(
                Brush.verticalGradient(
                    listOf(
                        ScColors.Primary.copy(alpha = if (dark) 0.10f else 0.06f),
                        Color.Transparent,
                    ),
                ),
            )
            .border(1.dp, ScHighlightBorder, stageShape),
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (enabled) {
                        Modifier.pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown()
                                fun apply(x: Float, y: Float) {
                                    val cx = size.width / 2f
                                    val cy = size.height / 2f
                                    val R = minOf(size.width, size.height) * 0.40f
                                    val nx = ((x - cx) / R).coerceIn(-1f, 1f)
                                    val ny = ((cy - y) / R).coerceIn(-1f, 1f)
                                    // 水平 → 方位（-180~180），垂直 → 仰角（+90~-90）
                                    onDrag(nx * 180f, ny * 90f)
                                }
                                apply(down.position.x, down.position.y)
                                drag(down.id) { change ->
                                    change.consume()
                                    apply(change.position.x, change.position.y)
                                }
                            }
                        }
                    } else Modifier
                ),
        ) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val R = minOf(size.width, size.height) * 0.40f

            // 球轮廓
            drawCircle(
                lineStrong, R, Offset(cx, cy),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.6f),
            )
            // 纬线（水平椭圆，3 条）
            for (k in listOf(-0.55f, 0f, 0.55f)) {
                val ry = R * 0.16f * (1.0f - kotlin.math.abs(k) * 0.3f)
                val yy = cy + k * R
                drawOval(
                    lineSoft,
                    topLeft = Offset(cx - R, yy - ry),
                    size = androidx.compose.ui.geometry.Size(R * 2, ry * 2),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1f),
                )
            }
            // 经线（垂直椭圆，3 条）
            for (k in listOf(-0.55f, 0f, 0.55f)) {
                val rx = R * (0.28f + 0.30f * kotlin.math.abs(k))
                drawOval(
                    lineSoft,
                    topLeft = Offset(cx - rx, cy - R),
                    size = androidx.compose.ui.geometry.Size(rx * 2, R * 2),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1f),
                )
            }
            // 前后轴线（虚线感：用两段细线示意）
            drawLine(axisColor, Offset(cx, cy - R), Offset(cx, cy + R), 1f)

            // 声源点（正射投影；z>0 前实心，z<0 后半透明）
            val azRad = Math.toRadians(azimuth.toDouble())
            val elRad = Math.toRadians(elevation.toDouble())
            val px = R * Math.cos(elRad) * Math.sin(azRad)
            val py = R * Math.sin(elRad)
            val pz = Math.cos(elRad) * Math.cos(azRad)
            val front = pz >= 0.0
            val alpha = if (front) 1f else 0.42f
            val sx = cx + px.toFloat()
            val sy = cy - py.toFloat()
            drawCircle(ScColors.Primary.copy(alpha = 0.18f * alpha), R * 0.14f, Offset(sx, sy))
            drawCircle(ScColors.Primary.copy(alpha = alpha), R * 0.055f, Offset(sx, sy))
            drawCircle(ScColors.Primary.copy(alpha = 0.45f * alpha), R * 0.09f, Offset(sx, sy),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f))
        }
        // 方位/高度标签
        Text(stringResource(R.string.sur_deg_front), fontSize = ScType.S10, color = ScColors.TextSub,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 6.dp))
        Text(stringResource(R.string.sur_deg_back), fontSize = ScType.S10, color = ScColors.TextSub,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp))
        Text(stringResource(R.string.sur_deg_left), fontSize = ScType.S10, color = ScColors.TextSub,
            modifier = Modifier.align(Alignment.CenterStart).padding(start = 8.dp))
        Text(stringResource(R.string.sur_deg_right), fontSize = ScType.S10, color = ScColors.TextSub,
            modifier = Modifier.align(Alignment.CenterEnd).padding(end = 8.dp))
        Text(stringResource(R.string.sur_deg_up), fontSize = ScType.S10, color = ScColors.TextSub.copy(alpha = 0.75f),
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 22.dp))
        Text(stringResource(R.string.sur_deg_down), fontSize = ScType.S10, color = ScColors.TextSub.copy(alpha = 0.75f),
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 22.dp))
    }
}

/** 0~1 百分比滑条（Ambisonic 的「前向聚焦 / 上方权重」） */
@Composable
private fun AmbiKnob(
    label: String,
    value: Float,
    max: Float,
    modifier: Modifier = Modifier,
    sizeDp: Int = 88,
    onChange: (Float) -> Unit,
) {
    // 百分比参数（前向聚焦 / 高度强度 / 扩散 / 环绕扩展）统一用旋钮
    ScKnob(
        label = label,
        value = value,
        min = 0f,
        max = max,
        modifier = modifier,
        sizeDp = sizeDp,
        textScale = 0.6f,
        format = { "%.2f".format(it) },
        onValueChange = onChange,
    )
}

/** 单个增益滑条：标签 + 数值 + 滑块（范围与单位可配，低音增强用 0~1） */
@Composable
private fun VsGainRow(
    label: String,
    value: Float,
    enabled: Boolean,
    onChange: (Float) -> Unit,
    range: ClosedFloatingPointRange<Float> = -12f..12f,
    suffix: String = " dB",
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(text = label, fontSize = ScType.S12, color = ScColors.TextMain)
            Text(
                text = if (suffix == " dB") "%+.1f dB".format(value) else "%.2f%s".format(value, suffix),
                fontSize = ScType.S11,
                color = ScColors.TextSub,
            )
        }
        // 滑条收窄到 78%：右侧留出手势安全区。
        // 否则整页几乎都是滑条，用户想上下滚动页面时会把参数拖走（实测踩过）。
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(0.78f),
        )
    }
}

/** 单路 Trim：竖滑条 + 数值 + 静音 */
@Composable
private fun VsTrimColumn(
    name: String,
    value: Float,
    muted: Boolean,
    enabled: Boolean,
    onValue: (Float) -> Unit,
    onMute: (Boolean) -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .width(52.dp)
                .height(190.dp),
            contentAlignment = Alignment.Center,
        ) {
            // 竖滑条：requiredWidth 让布局宽度不受父级约束（graphicsLayer 只改绘制，
            // 用 width 会被父盒子裁成很短一段），再整体旋转 −90°。
            Slider(
                value = value,
                onValueChange = onValue,
                valueRange = -12f..12f,
                enabled = enabled && !muted,
                modifier = Modifier
                    .requiredWidth(190.dp)
                    .rotate(-90f),
            )
        }
        Text(
            text = if (muted) stringResource(R.string.sur_muted) else "%.1f".format(value),
            fontSize = ScType.S10,
            color = if (muted) ScColors.TextSub else ScColors.TextMain,
        )
        ScTinySwitch(
            checked = muted,
            onCheckedChange = onMute,
        )
        Text(text = name, fontSize = ScType.S11, color = ScColors.TextSub)
    }
}

/** 一行互斥选项（中置模式 / 低音增强来源） */
@Composable
private fun VsChoiceRow(
    options: List<String>,
    selected: Int,
    enabled: Boolean,
    onSelect: (Int) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEachIndexed { index, text ->
            val active = index == selected
            val shape = RoundedCornerShape(10.dp)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(shape)
                    .background(
                        when {
                            !enabled -> ScColors.Inset.copy(alpha = 0.4f)
                            active -> ScColors.Primary
                            else -> ScColors.Inset
                        },
                    )
                    .border(
                        width = 1.dp,
                        color = when {
                            !enabled -> ScColors.Divider.copy(alpha = 0.5f)
                            active -> ScColors.Primary
                            else -> ScColors.Divider
                        },
                        shape = shape,
                    )
                    .then(
                        if (enabled) {
                            Modifier.scNoRippleClick { onSelect(index) }
                        } else {
                            Modifier
                        },
                    )
                    .padding(vertical = 10.dp, horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = text,
                    fontSize = ScType.S12,
                    maxLines = 1,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                    color = when {
                        !enabled -> ScColors.TextSub.copy(alpha = 0.5f)
                        active -> Color.White
                        else -> ScColors.TextSub
                    },
                )
            }
        }
    }
}


@Composable
internal fun VsButtonToggle(
    label: String,
    checked: Boolean,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onCheckedChange: (Boolean) -> Unit,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(
                when {
                    !enabled -> ScColors.Inset.copy(alpha = 0.4f)
                    checked -> ScColors.Primary
                    else -> ScColors.Inset
                },
            )
            .then(
                if (enabled) {
                    Modifier.scNoRippleClick { onCheckedChange(!checked) }
                } else {
                    Modifier
                },
            )
            .padding(vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = ScType.S11,
            maxLines = 1,
            fontWeight = if (checked) FontWeight.Bold else FontWeight.Normal,
            color = when {
                !enabled -> ScColors.TextSub.copy(alpha = 0.5f)
                checked -> Color.White
                else -> ScColors.TextSub
            },
        )
    }
}


