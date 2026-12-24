/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.jiangjie.Sonicraft.ui.glass

import android.os.Build
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.jiangjie.Sonicraft.ui.glass.backdrop.BackdropEffectScope
import com.jiangjie.Sonicraft.ui.glass.backdrop.RuntimeShader
import com.jiangjie.Sonicraft.ui.glass.backdrop.effects.effect
import com.jiangjie.Sonicraft.ui.glass.backdrop.internal.RuntimeShaderEffect
import com.jiangjie.Sonicraft.ui.glass.backdrop.isRuntimeShaderSupported
import com.jiangjie.Sonicraft.ui.glass.backdrop.effects.blur
import com.jiangjie.Sonicraft.ui.glass.backdrop.effects.colorControls
import com.jiangjie.Sonicraft.ui.glass.backdrop.effects.lens
import com.jiangjie.Sonicraft.ui.glass.backdrop.effects.opticalLens
import com.jiangjie.Sonicraft.ui.glass.backdrop.shadow.Shadow
import com.jiangjie.Sonicraft.ui.theme.AppearanceState
import com.jiangjie.Sonicraft.ui.theme.GlassStyle
import com.jiangjie.Sonicraft.ui.theme.ScColors
import kotlin.math.pow
import org.intellij.lang.annotations.Language
import kotlin.math.sqrt


/** 中低端 SoC 白名单：命中后玻璃走静态材质/预模糊快照，不做逐表面 backdrop 采样。 */
private val LOW_END_SOC_MODELS = setOf(
    "MSM8998", "SDM845", "SDM855", "SM8150", "SM7250", "SM7150", "SM6125",
    "SDM660", "SDM636",
    "MT6895", "MT6897", "MT6893", "MT6877", "MT6873", "MT6853", "MT6833",
    "MT6785", "MT6771", "MT6768",
)

/** 当前设备是否属于需要关闭实时 backdrop 采样的中低端档位（API 31+ 判定）。 */
fun isLowEndGlassDevice(): Boolean {
    if (Build.VERSION.SDK_INT < 31) return false
    val soc = Build.SOC_MODEL.uppercase()
    return LOW_END_SOC_MODELS.any { soc.contains(it) }
}

/** 玻璃面的角色：决定折射深度、底色浓度、模糊强度与阴影。 */
enum class ScGlassRole {
    /** 内容卡片：背景采样、主题卡面底色。 */
    Card,

    /** 底部导航胶囊。 */
    TabBar,

    /** 悬浮播放条类控件。 */
    Player,

    /** 顶部/行内控制按钮。 */
    Control,

    /** 浮层（弹窗 / 菜单 / 面板）。 */
    Overlay,
}

/** 当前明暗主题是否为深色（与卡片玻璃判定同一口径）。 */
fun scGlassDark(): Boolean = ScColors.Page.red < 0.3f

/* ------------------------------------------------------------------ */
/* 光学玻璃（CLEAR）参数与着色公式                                      */
/* ------------------------------------------------------------------ */

/** 量化模糊半径（dp）：清晰度分三档，越通透模糊越小。 */
fun clearBlurRadiusDp(clarity: Float): Float {
    val sigma = when {
        clarity >= 0.9f -> 2f
        clarity >= 0.6f -> 6f
        else -> 16f
    }
    return ((sigma - 0.5f) / 0.57735f).coerceAtLeast(0f)
}

/** 由折射带宽度与深度推导折射率（1 = 不弯折）。 */
fun clearRefractionIndex(refractionWidth: Float, refractionDepth: Float): Float {
    val edgeBend = sqrt(1f - 1f / (1.7f * 1.7f)) * refractionWidth * refractionDepth * 5f / 70f
    val bend = edgeBend.coerceIn(0f, 0.95f)
    return 1f / sqrt(1f - bend * bend)
}

/** 光学玻璃的着色底：容器色按通透度叠加底色，暗色叠一层压暗。 */
fun clearGlassFill(
    container: Color,
    dark: Boolean,
    clarity: Float,
    opacity: Float,
    shade: Float,
): Color {
    val source = if (dark) container else Color.White
    val density = opacity * (0.7f + 0.3f * shade)
    var baseTint = source.copy(
        alpha = if (dark) density * 0.82f else (density * 0.88f).coerceIn(0.5f, 1f),
    )
    if (dark) baseTint = baseTint.compositeOver(Color.Black.copy(alpha = 0.35f * shade))
    val tintStrength = (1f - clarity) * (1f - clarity)
    return container.copy(alpha = tintStrength).compositeOver(baseTint)
}

/** 当前主题下的玻璃容器底色（不透明版本，供 CLEAR 着色公式使用）。 */
fun scGlassContainer(): Color = ScColors.CardTop.copy(alpha = 1f)

/** 各角色的 CLEAR 底色浓度。 */
fun ScGlassRole.clearTintOpacity(dark: Boolean, appearance: AppearanceState): Float = when (this) {
    ScGlassRole.TabBar, ScGlassRole.Control -> if (dark) 0.36f else 0.49f
    ScGlassRole.Player -> if (dark) 0.60f else 0.70f
    ScGlassRole.Overlay -> 0.78f
    ScGlassRole.Card -> appearance.glassCardAlpha(dark)
}

/** 各角色的边缘折射深度。 */
fun ScGlassRole.clearDepth(): Float = when (this) {
    ScGlassRole.TabBar -> 0.45f
    ScGlassRole.Card -> 0.28f
    else -> 0.30f
}

/** 边缘光：一瓣朝指定角度的光带。 */
class ScRimLight(
    val thickness: Float,
    val angleDegrees: Float,
    /** 0 = 集中在光轴方向的窄弧，1 = 近整圈均匀。 */
    val spread: Float,
    val intensity: Float,
    val red: Float = 1f,
    val green: Float = 1f,
    val blue: Float = 1f,
    val colorAlpha: Float = 0f,
)

/** 锐利边缘高光（两侧弧段）。 */
fun clearSpecular(dark: Boolean, density: Float, scale: Float, strength: Float = 1f): ScRimLight =
    ScRimLight(
        thickness = 0.75f * 5.4f * density * scale,
        angleDegrees = 0f,
        spread = 0.2f,
        intensity = (if (dark) 0.25f else 0.12f) * strength,
        red = 1f,
        green = 1f,
        blue = 1f,
        colorAlpha = if (dark) 1f else 0x88 / 255f,
    )

/** 柔和侧边光晕。 */
fun clearGlow(density: Float, scale: Float, strength: Float = 1f): ScRimLight =
    ScRimLight(
        thickness = 0.75f * 29.4f * density * scale,
        angleDegrees = 39f,
        spread = 0.9f,
        intensity = 0.05f * strength,
    )

/** 光学玻璃浮起的柔和投影。 */
fun scClearShadow(dark: Boolean): Shadow = Shadow(
    radius = 8.dp,
    offset = DpOffset(0.dp, 2.dp),
    color = Color.Black.copy(alpha = if (dark) 0.14f else 0.08f),
)

private fun RuntimeShader.applyRim(name: String, light: ScRimLight?) {
    if (light == null || light.intensity <= 0f || light.thickness <= 0f) {
        setFloatUniform("${name}Shape", 1f, 0f, 0f, 1f)
        setFloatUniform("${name}Color", 1f, 1f, 1f, 0f)
        setFloatUniform("${name}Power", 1f)
        return
    }
    val angle = light.angleDegrees * (Math.PI / 180.0).toFloat()
    setFloatUniform("${name}Shape", kotlin.math.cos(angle), -kotlin.math.sin(angle), light.intensity, light.thickness)
    setFloatUniform("${name}Color", light.red, light.green, light.blue, light.colorAlpha)
    setFloatUniform("${name}Power", (1f - light.spread.coerceIn(0f, 1f)).pow(2f) * 12f + 0.35f)
}

/**
 * 光学边缘透镜：在形状边缘带内按轮廓法线做 3D 斜面折射，带色散与高光/光晕。
 * 需要 Android 13+ 的 RuntimeShader。
 */
fun BackdropEffectScope.opticalLens(
    band: Float,
    refractionIndex: Float,
    travel: Float,
    dispersion: Float = 0f,
    dispersionMin: Float = 0f,
    specular: ScRimLight? = null,
    glow: ScRimLight? = null,
) {
    if (!isRuntimeShaderSupported()) return
    if (band <= 0f) return
    val radii = cornerRadii ?: return

    if (padding > 0f) {
        padding = (padding - band).coerceAtLeast(0f)
    }

    val shader = obtainRuntimeShader("OpticalLens", OPTICAL_LENS_SHADER).apply {
        setFloatUniform("size", size.width, size.height)
        setFloatUniform("offset", -padding, -padding)
        setFloatUniform("cornerRadii", radii)
        setFloatUniform("band", band)
        setFloatUniform("eta", 1f / refractionIndex.coerceAtLeast(1f))
        setFloatUniform("travel", travel)
        setFloatUniform("dispersion", dispersion, dispersionMin)
        applyRim("specular", specular)
        applyRim("glow", glow)
    }
    effect(RuntimeShaderEffect(shader, "content"))
}

private val BackdropEffectScope.cornerRadii: FloatArray?
    get() = when (val shape = shape) {
        is androidx.compose.foundation.shape.CornerBasedShape -> {
            val s = size
            val maxRadius = s.minDimension / 2f
            val ltr = layoutDirection == androidx.compose.ui.unit.LayoutDirection.Ltr
            val topLeft = if (ltr) shape.topStart.toPx(s, this) else shape.topEnd.toPx(s, this)
            val topRight = if (ltr) shape.topEnd.toPx(s, this) else shape.topStart.toPx(s, this)
            val bottomRight = if (ltr) shape.bottomEnd.toPx(s, this) else shape.bottomStart.toPx(s, this)
            val bottomLeft = if (ltr) shape.bottomStart.toPx(s, this) else shape.bottomEnd.toPx(s, this)
            floatArrayOf(
                topLeft.coerceAtMost(maxRadius),
                topRight.coerceAtMost(maxRadius),
                bottomRight.coerceAtMost(maxRadius),
                bottomLeft.coerceAtMost(maxRadius),
            )
        }

        else -> null
    }

/* ------------------------------------------------------------------ */
/* 统一玻璃效果应用                                                     */
/* ------------------------------------------------------------------ */

/** FROSTED 风格（毛玻璃）录制缩放：降低 1/9 像素量，模糊掩盖放大痕迹。 */
const val FROSTED_BACKDROP_SCALE = 0.33f

/** 当前外观设定下，玻璃面应使用的录制缩放倍率。 */
fun scBackdropScale(appearance: AppearanceState): Float =
    if (appearance.glassStyle == GlassStyle.FROST) FROSTED_BACKDROP_SCALE else 1f

/**
 * 为当前玻璃风格套用渲染链：
 * - 毛玻璃（FROST）：提饱和 → 模糊 → 边缘折射（含色散）[Android 13+]
 * - 液态玻璃（LIQUID）：量化模糊 → 光学透镜（折射 + 色散 + 高光/光晕）[Android 13+]
 */
fun BackdropEffectScope.scApplyGlassEffects(
    appearance: AppearanceState,
    dark: Boolean,
    role: ScGlassRole,
    /** 是否启用边缘折射/高光；关闭后只保留模糊与提饱和，不产生边缘亮弧。 */
    edgeLens: Boolean = true,
) {
    if (!appearance.glassEnabled) return
    val refraction = appearance.glassRefraction.coerceIn(0f, 1.5f)
    if (appearance.glassStyle == GlassStyle.FROST) {
        val scale = FROSTED_BACKDROP_SCALE
        val overlayFactor = if (role == ScGlassRole.Overlay) 1.5f else 1f
        val blurPx = (appearance.frost.coerceIn(0f, 1f) * 24f).dp.toPx() * scale * overlayFactor
        val lensH = 24f.dp.toPx() * scale
        val lensA = 24f.dp.toPx() * scale * refraction
        colorControls(saturation = 1.5f)
        if (blurPx > 0f) blur(blurPx)
        if (edgeLens && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && refraction > 0.01f) {
            lens(
                refractionHeight = lensH,
                refractionAmount = lensA,
                depthEffect = true,
                chromaticAberration = true,
            )
        }
    } else {
        val clarity = appearance.glassClarity01()
        val blurPx = clearBlurRadiusDp(clarity).dp.toPx()
        if (blurPx > 0f) blur(blurPx)
        if (edgeLens && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && refraction > 0.01f) {
            opticalLens(
                band = 20f.dp.toPx(),
                refractionIndex = clearRefractionIndex(20f, role.clearDepth()),
                travel = 70f.dp.toPx() * refraction,
                dispersion = 1.32f.dp.toPx() * clarity * refraction,
                dispersionMin = 0.66f.dp.toPx() * refraction,
                specular = clearSpecular(dark, density, scale = 1f),
                glow = clearGlow(density, scale = 1f),
            )
        }
    }
}

/** 液态玻璃模式下的底色（毛玻璃模式由各绘制方使用卡面笔刷）。 */
fun scOpticalGlassFill(
    appearance: AppearanceState,
    dark: Boolean,
    role: ScGlassRole,
): Color = clearGlassFill(
    container = scGlassContainer(),
    dark = dark,
    clarity = appearance.glassClarity01(),
    opacity = role.clearTintOpacity(dark, appearance),
    shade = 0.5f,
)

/** 卡片类液态玻璃的圆角阴影（tab / 控件 / 卡片可按需取用）。 */
fun scGlassCornerDp(role: ScGlassRole): Dp = when (role) {
    ScGlassRole.Overlay -> 24.dp
    ScGlassRole.TabBar -> 32.dp
    else -> 28.dp
}

/** 供调用方按需构造的轻量毛玻璃（无背景采样时的静态材质）。 */
fun scGlassEffectPreviewEnabled(appearance: AppearanceState): Boolean =
    appearance.glassEnabled && !appearance.reduceDynamicBlur

@Language("AGSL")
private const val OPTICAL_LENS_SHADER = """
uniform shader content;

uniform float2 size;
uniform float2 offset;
uniform float4 cornerRadii;
uniform float band;
uniform float eta;
uniform float travel;
uniform float2 dispersion;

uniform float4 specularShape;
uniform float4 specularColor;
uniform float specularPower;
uniform float4 glowShape;
uniform float4 glowColor;
uniform float glowPower;

float radiusAt(float2 coord, float4 radii) {
    if (coord.x >= 0.0) {
        if (coord.y <= 0.0) return radii.y;
        else return radii.z;
    } else {
        if (coord.y <= 0.0) return radii.x;
        else return radii.w;
    }
}

float sdRoundedRect(float2 coord, float2 halfSize, float radius) {
    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
    float outside = length(max(cornerCoord, 0.0)) - radius;
    float inside = min(max(cornerCoord.x, cornerCoord.y), 0.0);
    return outside + inside;
}

float2 gradSdRoundedRect(float2 coord, float2 halfSize, float radius) {
    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
    if (cornerCoord.x >= 0.0 || cornerCoord.y >= 0.0) {
        return sign(coord) * normalize(max(cornerCoord, 0.0));
    } else {
        float gradX = step(cornerCoord.y, cornerCoord.x);
        return sign(coord) * float2(gradX, 1.0 - gradX);
    }
}

float3 lift(float3 c) {
    return c + (1.0 - c) * 0.55;
}

float rimWeight(float inside, float2 normal, float4 shape, float power) {
    if (shape.z <= 0.0) return 0.0;
    float t = clamp(inside / max(shape.w, 0.0001), 0.0, 1.0);
    float ramp = (1.0 - t) * (1.0 - t);
    float facing = dot(normal, shape.xy);
    float arc = pow(max(facing * facing, 0.0001), power);
    return clamp(shape.z * ramp * arc, 0.0, 1.0);
}

half4 main(float2 coord) {
    float2 halfSize = size * 0.5;
    float2 centered = (coord + offset) - halfSize;
    float radius = radiusAt(centered, cornerRadii);
    float inside = -sdRoundedRect(centered, halfSize, radius);
    float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));
    float2 normal = normalize(gradSdRoundedRect(centered, halfSize, gradRadius));

    half4 color = half4(0.0);
    if (inside >= band) {
        color = content.eval(coord);
    } else {
        float h = clamp(inside / band, 0.0, 1.0);
        float zoneT = 1.0 - h;
        float bulge = sqrt(max(1.0 - h * h, 0.0));
        float3 n3 = normalize(float3(normal * bulge, h));
        float3 r = refract(float3(0.0, 0.0, -1.0), n3, eta);
        float2 refracted = coord + r.xy * (travel * zoneT);
        color = content.eval(refracted);

        float shift = dispersion.x * zoneT;
        if (shift >= dispersion.y && shift > 0.0) {
            float luma = dot(float3(color.rgb), float3(0.2126, 0.7152, 0.0722));
            float2 split = float2(shift * luma);
            color.r = content.eval(refracted + split).r;
            color.b = content.eval(refracted - split).b;
        }
    }

    float3 base = float3(color.rgb);
    float ws = rimWeight(inside, normal, specularShape, specularPower);
    if (ws > 0.0) {
        float3 c = mix(lift(base), specularColor.rgb, specularColor.a);
        base = mix(base, c, ws);
    }
    float wg = rimWeight(inside, normal, glowShape, glowPower) * 0.7;
    if (wg > 0.0) {
        float3 c = mix(lift(base), glowColor.rgb, glowColor.a);
        base = mix(base, c, wg);
    }
    return half4(half3(base), color.a);
}
"""
