/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.jiangjie.Sonicraft.ui.theme

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 背景模式：纯色（跟随 Page 令牌）/ 内置淡纹理 / 用户自定义照片 */
enum class BgMode(val index: Int, val labelZh: String, val labelEn: String) {
    NONE(0, "纯色", "Solid"),
    BUILTIN(1, "内置纹理", "Built-in"),
    PHOTO(2, "自定义照片", "Custom photo");

    companion object {
        fun fromIndex(i: Int): BgMode = entries.find { it.index == i } ?: BUILTIN
    }
}

/** 内置淡纹理 5 套；深/浅各有一张对应资源（自动随主题明暗配对） */
enum class BgTexture(val key: String, val labelZh: String, val labelEn: String) {
    PAPER("paper", "细纸纹", "Paper"),
    CLOTH("cloth", "细布纹", "Cloth"),
    WOVEN("woven", "布匹条纹", "Woven stripe"),
    CLOUD("cloud", "极淡云纹", "Cloud"),
    STARS("stars", "星点", "Stars"),
    DIAGONAL("diagonal", "斜纹", "Diagonal");

    companion object {
        fun fromKey(key: String?): BgTexture = entries.find { it.key == key } ?: PAPER
    }
}

/** 玻璃样式：毛玻璃（磨砂）或液态玻璃（折射 + 小模糊）。 */
enum class GlassStyle { FROST, LIQUID }

/**
 * 单种玻璃风格的四项独立滑块参数（各自记忆，互不影响）：
 * - [dim] 暗角/暗化强度 0..1（背景层叠 ScColors.Page 遮罩）
 * - [blur] 背景模糊强度 0..1（照片 BlurEffect；半径 = blur × 24dp）
 * - [frost] 卡片磨砂 0..1（半径 = frost × 24dp）
 * - [clarity] 玻璃通透度偏移 -1..1（0=自动，正值更透、负值更实）
 */
data class StyleSliders(
    val dim: Float = 0.30f,
    val blur: Float = 0.35f,
    val frost: Float = 0.6f,
    val clarity: Float = 0f,
)

/**
 * 外观设置快照。
 *
 * 毛玻璃与液态玻璃的暗角/背景模糊/卡片磨砂/玻璃通透度各自一套 [StyleSliders]，
 * 切换 [glassStyle] 时自动加载对应那套；[dim]/[blur]/[frost]/[glassClarity] 为
 * 当前风格生效值的只读快捷属性，供既有读取点零改动使用。
 *
 * @param glassEnabled 毛玻璃总开关：开 = 卡片半透明 + 背景层模糊；关 = 卡片恢复不透明 + 背景不模糊
 * @param photoPath 自定义照片的私有缓存绝对路径（app filesDir/appearance/wallpaper.jpg）
 * @param photoLuma 裁剪后照片的平均感知亮度 0..1（保存时计算；供卡片透明度与遮罩自适应）
 */
data class AppearanceState(
    val bgMode: BgMode = BgMode.BUILTIN,
    val texture: BgTexture = BgTexture.PAPER,
    val photoPath: String? = null,
    val photoLuma: Float? = null,
    /** 毛玻璃专属四项滑块参数 */
    val frostSliders: StyleSliders = StyleSliders(),
    /** 液态玻璃专属四项滑块参数 */
    val liquidSliders: StyleSliders = StyleSliders(),
    val glassEnabled: Boolean = true,
    val glassStyle: GlassStyle = GlassStyle.FROST,
    /** 玻璃折射强度 0..1.5（仅液态玻璃生效；0 = 关闭边缘折射，毛玻璃无边缘折射） */
    val glassRefraction: Float = 1f,
    /** 减少动态模糊：停止逐帧录制背景，玻璃退化为半透明实色 */
    val reduceDynamicBlur: Boolean = false,
    /** 减少动画：所有界面动效直接落位 */
    val reduceAnimation: Boolean = false,
) {
    /** 当前玻璃风格生效的四项滑块参数 */
    val activeSliders: StyleSliders get() = if (glassStyle == GlassStyle.LIQUID) liquidSliders else frostSliders

    /** 当前风格的暗角/暗化强度（只读快捷属性） */
    val dim: Float get() = activeSliders.dim

    /** 当前风格的背景模糊强度（只读快捷属性） */
    val blur: Float get() = activeSliders.blur

    /** 当前风格的卡片磨砂强度（只读快捷属性） */
    val frost: Float get() = activeSliders.frost

    /** 当前风格的玻璃通透度偏移（只读快捷属性） */
    val glassClarity: Float get() = activeSliders.clarity

    /** 按当前风格更新四项滑块，另一套保持不动 */
    fun withActiveSliders(transform: (StyleSliders) -> StyleSliders): AppearanceState =
        if (glassStyle == GlassStyle.LIQUID) {
            copy(liquidSliders = transform(liquidSliders))
        } else {
            copy(frostSliders = transform(frostSliders))
        }

    /**
     * 供「玻璃卡面透明度自动融合」使用的背景亮度代理：
     * 照片用实测亮度，内置纹理/纯色用主题底色的近似亮度（明暗两档）。
     */
    fun backgroundLumaForCard(dark: Boolean): Float = when (bgMode) {
        BgMode.PHOTO -> photoLuma ?: 0.50f
        else -> if (dark) 0.30f else 0.97f
    }

    /** 主题页面底色的近似感知亮度（与 photoLuma 同一 0..1 量纲） */
    fun pageLuma(dark: Boolean): Float = if (dark) 0.28f else 0.98f

    /**
     * 背景遮罩强度（ScAppBackground 绘制与 Theme 文字/卡面亮度计算共用同一口径）。
     * 自定义照片模式下除用户暗化强度外，还按亮度自动抬底：
     * 浅色目标页底 ≥0.82、深色目标 ≤0.42，保证页面标题文字始终有足够对比度；
     * API<31 无法模糊照片时再加额外遮罩弱化细节。
     */
    fun scrimAlpha(dark: Boolean, canBlur: Boolean): Float {
        if (bgMode == BgMode.NONE) return 0f
        // 背景模糊 0% 时照片完全还原，不加任何遮罩（用户要求 0% 就是原图）
        if (bgMode == BgMode.PHOTO && blur <= 0f) return 0f
        val base = (0.15f + dim.coerceIn(0f, 1f) * 0.55f).coerceIn(0f, 0.72f)
        val autoFloor = if (bgMode == BgMode.PHOTO && photoLuma != null) {
            val lum = photoLuma
            val p = pageLuma(dark)
            if (dark) {
                val target = 0.42f
                if (lum > target) {
                    ((lum - target) / (lum - p).coerceAtLeast(1e-3f)).coerceIn(0f, 0.88f)
                } else 0f
            } else {
                val target = 0.82f
                if (lum < target) {
                    ((target - lum) / (p - lum).coerceAtLeast(1e-3f)).coerceIn(0f, 0.88f)
                } else 0f
            }
        } else 0f
        val lowApiExtra = if (bgMode == BgMode.PHOTO && glassEnabled && !canBlur) {
            blur.coerceIn(0f, 1f) * 0.18f
        } else 0f
        return (maxOf(base, autoFloor) + lowApiExtra).coerceIn(0f, 0.88f)
    }

    /** 玻璃通透度偏移（-1 更实 .. 0 自动 .. +1 更透） */
    fun glassClarityBias(): Float = glassClarity.coerceIn(-1f, 1f)

    /** 光学玻璃清晰度 0..1（0 最浓浊、1 最通透；偏移 0 时取 0.75） */
    fun glassClarity01(): Float = (0.75f + glassClarityBias() * 0.25f).coerceIn(0f, 1f)

    /** 毛玻璃卡面透明度：随背景亮度自动融合 + 通透度偏移 */
    fun glassCardAlpha(dark: Boolean): Float {
        if (!glassEnabled) return 1f
        val l = backgroundLumaForCard(dark)
        val bias = glassClarityBias()
        val moreClear = bias.coerceAtLeast(0f)
        val moreSolid = bias.coerceAtMost(0f)
        // 深色底本身很暗，基准 0.44~0.68；浅色 0.48~0.64。
        // 通透度偏移：正值更透（降 alpha），负值更实；夹在安全区间内保住文字对比度。
        // 「更透」侧幅度按用户要求 +50%（浅 0.14→0.21、深 0.08→0.12），更实侧保持原幅度。
        return if (dark) {
            ((0.44f + 0.20f * l) - moreClear * 0.12f - moreSolid * 0.08f).coerceIn(0.32f, 0.72f)
        } else {
            ((0.48f + 0.10f * l) - moreClear * 0.21f - moreSolid * 0.14f).coerceIn(0.30f, 0.74f)
        }
    }

    /** 浅色奶白层 alpha：随通透度偏移（更透时减少，更实时增加）；更透侧幅度 +50% */
    fun glassMilkAlpha(): Float = (
        0.20f - glassClarityBias().coerceAtLeast(0f) * 0.12f -
            glassClarityBias().coerceAtMost(0f) * 0.08f
        ).coerceIn(0.08f, 0.28f)

    /** 遮罩后页面背景的有效感知亮度 */
    fun effectivePageLuma(dark: Boolean, canBlur: Boolean): Float {
        val raw = when (bgMode) {
            BgMode.PHOTO -> photoLuma ?: 0.50f
            else -> pageLuma(dark)
        }
        val s = scrimAlpha(dark, canBlur)
        return s * pageLuma(dark) + (1f - s) * raw
    }

    /** 卡片表面的有效感知亮度（卡面底色 × 透明度 + 背景透出） */
    fun effectiveCardLuma(dark: Boolean, canBlur: Boolean): Float {
        val alpha = glassCardAlpha(dark)
        val cardBase = if (dark) 0.35f else 1.0f
        return alpha * cardBase + (1f - alpha) * effectivePageLuma(dark, canBlur)
    }
}

/**
 * 外观设置的 prefs 持有者（与 ThemeManager 同构、独立于 MainViewModel：
 * 隐私同意前根背景就要能读，且 MainActivity 需要在创建 ViewModel 前拿到状态）。
 *
 * 天花板：新增键时只需补常量与 listener 分支；配置备份直接读写 SharedPreferences，
 * 新键自动进备份 JSON；照片本体不入 prefs/备份（只存私有文件路径）。
 */
object AppearanceManager {
    private const val PREFS_NAME = "sonicraft_settings"
    const val KEY_BG_MODE = "appearance_bg_mode"
    const val KEY_BG_TEXTURE = "appearance_bg_texture"
    const val KEY_BG_PHOTO = "appearance_bg_photo"
    const val KEY_BG_LUMA = "appearance_bg_luma"
    // 旧公共键：仅用于首次升级迁移与当前生效值镜像，不再作为唯一真相源
    const val KEY_BG_DIM = "appearance_bg_dim"
    const val KEY_BG_BLUR = "appearance_bg_blur"
    const val KEY_FROST = "appearance_frost"
    const val KEY_GLASS_CLARITY = "appearance_glass_clarity"
    // 两套风格独立记忆的四项滑块键（暗角/背景模糊/卡片磨砂/玻璃通透度）
    const val KEY_FROST_DIM = "appearance_frost_dim"
    const val KEY_FROST_BLUR = "appearance_frost_blur"
    const val KEY_FROST_FROST = "appearance_frost_frost"
    const val KEY_FROST_CLARITY = "appearance_frost_clarity"
    const val KEY_LIQUID_DIM = "appearance_liquid_dim"
    const val KEY_LIQUID_BLUR = "appearance_liquid_blur"
    const val KEY_LIQUID_FROST = "appearance_liquid_frost"
    const val KEY_LIQUID_CLARITY = "appearance_liquid_clarity"
    const val KEY_GLASS = "appearance_glass_enabled"
    const val KEY_GLASS_STYLE = "appearance_glass_style"
    const val KEY_GLASS_REFRACTION = "appearance_glass_refraction"
    const val KEY_REDUCE_BLUR = "appearance_reduce_dynamic_blur"
    const val KEY_REDUCE_ANIM = "appearance_reduce_animation"

    private val _state = MutableStateFlow(AppearanceState())
    val state: StateFlow<AppearanceState> = _state.asStateFlow()

    private var prefs: SharedPreferences? = null
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
        if (key in WATCH_KEYS) _state.value = read(sp)
    }

    private val WATCH_KEYS = setOf(
        KEY_BG_MODE, KEY_BG_TEXTURE, KEY_BG_PHOTO, KEY_BG_LUMA,
        KEY_BG_DIM, KEY_BG_BLUR, KEY_FROST, KEY_GLASS_CLARITY,
        KEY_FROST_DIM, KEY_FROST_BLUR, KEY_FROST_FROST, KEY_FROST_CLARITY,
        KEY_LIQUID_DIM, KEY_LIQUID_BLUR, KEY_LIQUID_FROST, KEY_LIQUID_CLARITY,
        KEY_GLASS, KEY_GLASS_STYLE, KEY_GLASS_REFRACTION, KEY_REDUCE_BLUR, KEY_REDUCE_ANIM,
    )

    /** 在 Activity.onCreate 尽早调用；重复调用幂等 */
    fun attach(context: Context) {
        if (prefs != null) return
        val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = sp
        var st = read(sp)
        // 旧版本保存的照片没有亮度记录：启动时按小图采样补算一次（inSampleSize=8，几毫秒）
        if (st.photoPath != null && st.photoLuma == null) {
            val luma = runCatching { WallpaperStore.sampleLuminance(st.photoPath) }.getOrNull()
            if (luma != null) {
                st = st.copy(photoLuma = luma)
                sp.edit().putFloat(KEY_BG_LUMA, luma).apply()
            }
        }
        _state.value = st
        sp.registerOnSharedPreferenceChangeListener(listener)
    }

    private fun read(sp: SharedPreferences): AppearanceState {
        // 照片路径仅在私有文件真实存在时有效（跨设备恢复/清数据后自动回落内置纹理）
        val photo = sp.getString(KEY_BG_PHOTO, null)?.takeIf {
            it.isNotBlank() && java.io.File(it).isFile
        }
        val rawMode = BgMode.fromIndex(sp.getInt(KEY_BG_MODE, BgMode.BUILTIN.index))
        // 旧公共键仅作首次升级迁移的默认源：老用户两套风格先沿用同一组值，
        // 之后各自调整独立写入，互不覆盖。
        val legacyDim = sp.getFloat(KEY_BG_DIM, 0.30f).coerceIn(0f, 1f)
        val legacyBlur = sp.getFloat(KEY_BG_BLUR, 0.35f).coerceIn(0f, 1f)
        val legacyFrost = sp.getFloat(KEY_FROST, 0.6f).coerceIn(0f, 1f)
        val legacyClarity = sp.getFloat(KEY_GLASS_CLARITY, 0f).coerceIn(-1f, 1f)
        val frostSliders = StyleSliders(
            dim = sp.getFloat(KEY_FROST_DIM, legacyDim).coerceIn(0f, 1f),
            blur = sp.getFloat(KEY_FROST_BLUR, legacyBlur).coerceIn(0f, 1f),
            frost = sp.getFloat(KEY_FROST_FROST, legacyFrost).coerceIn(0f, 1f),
            clarity = sp.getFloat(KEY_FROST_CLARITY, legacyClarity).coerceIn(-1f, 1f),
        )
        val liquidSliders = StyleSliders(
            dim = sp.getFloat(KEY_LIQUID_DIM, legacyDim).coerceIn(0f, 1f),
            blur = sp.getFloat(KEY_LIQUID_BLUR, legacyBlur).coerceIn(0f, 1f),
            frost = sp.getFloat(KEY_LIQUID_FROST, legacyFrost).coerceIn(0f, 1f),
            clarity = sp.getFloat(KEY_LIQUID_CLARITY, legacyClarity).coerceIn(-1f, 1f),
        )
        return AppearanceState(
            bgMode = if (rawMode == BgMode.PHOTO && photo == null) BgMode.BUILTIN else rawMode,
            texture = BgTexture.fromKey(sp.getString(KEY_BG_TEXTURE, BgTexture.PAPER.key)),
            photoPath = photo,
            photoLuma = if (sp.contains(KEY_BG_LUMA)) {
                sp.getFloat(KEY_BG_LUMA, 0.5f).coerceIn(0f, 1f)
            } else {
                null
            },
            frostSliders = frostSliders,
            liquidSliders = liquidSliders,
            glassEnabled = sp.getBoolean(KEY_GLASS, true),
            glassStyle = runCatching { GlassStyle.valueOf(sp.getString(KEY_GLASS_STYLE, GlassStyle.FROST.name)!!) }.getOrDefault(GlassStyle.FROST),
            glassRefraction = sp.getFloat(KEY_GLASS_REFRACTION, 1f).coerceIn(0f, 1.5f),
            reduceDynamicBlur = sp.getBoolean(KEY_REDUCE_BLUR, false),
            reduceAnimation = sp.getBoolean(KEY_REDUCE_ANIM, false),
        )
    }

    private fun coerceSliders(s: StyleSliders): StyleSliders = StyleSliders(
        dim = s.dim.coerceIn(0f, 1f),
        blur = s.blur.coerceIn(0f, 1f),
        frost = s.frost.coerceIn(0f, 1f),
        clarity = s.clarity.coerceIn(-1f, 1f),
    )

    private fun apply(transform: (AppearanceState) -> AppearanceState) {
        val next = transform(_state.value).let {
            it.copy(
                frostSliders = coerceSliders(it.frostSliders),
                liquidSliders = coerceSliders(it.liquidSliders),
                glassRefraction = it.glassRefraction.coerceIn(0f, 1.5f),
            )
        }
        _state.value = next
        prefs?.edit()?.apply {
            putInt(KEY_BG_MODE, next.bgMode.index)
            putString(KEY_BG_TEXTURE, next.texture.key)
            putString(KEY_BG_PHOTO, next.photoPath)
            if (next.photoLuma != null) putFloat(KEY_BG_LUMA, next.photoLuma)
            else remove(KEY_BG_LUMA)
            // 旧键镜像当前生效值，供配置备份/旧版读取；独立性以两套新键为准
            putFloat(KEY_BG_DIM, next.dim)
            putFloat(KEY_BG_BLUR, next.blur)
            putFloat(KEY_FROST, next.frost)
            putFloat(KEY_GLASS_CLARITY, next.glassClarity)
            putFloat(KEY_FROST_DIM, next.frostSliders.dim)
            putFloat(KEY_FROST_BLUR, next.frostSliders.blur)
            putFloat(KEY_FROST_FROST, next.frostSliders.frost)
            putFloat(KEY_FROST_CLARITY, next.frostSliders.clarity)
            putFloat(KEY_LIQUID_DIM, next.liquidSliders.dim)
            putFloat(KEY_LIQUID_BLUR, next.liquidSliders.blur)
            putFloat(KEY_LIQUID_FROST, next.liquidSliders.frost)
            putFloat(KEY_LIQUID_CLARITY, next.liquidSliders.clarity)
            putBoolean(KEY_GLASS, next.glassEnabled)
            putString(KEY_GLASS_STYLE, next.glassStyle.name)
            putFloat(KEY_GLASS_REFRACTION, next.glassRefraction)
            putBoolean(KEY_REDUCE_BLUR, next.reduceDynamicBlur)
            putBoolean(KEY_REDUCE_ANIM, next.reduceAnimation)
            apply()
        }
    }

    fun setMode(mode: BgMode) = apply { it.copy(bgMode = mode) }

    fun setTexture(texture: BgTexture) = apply {
        it.copy(bgMode = BgMode.BUILTIN, texture = texture)
    }

    fun setPhoto(path: String?) = apply {
        it.copy(bgMode = BgMode.PHOTO, photoPath = path)
    }

    /** 裁剪保存时写入实测亮度（WallpaperStore 调用），用于卡片透明度/遮罩自适应 */
    fun setPhotoLuma(luma: Float?) = apply {
        it.copy(photoLuma = luma?.coerceIn(0f, 1f))
    }

    fun removePhoto() = apply {
        it.copy(
            photoPath = null,
            photoLuma = null,
            bgMode = if (it.bgMode == BgMode.PHOTO) BgMode.BUILTIN else it.bgMode,
        )
    }

    fun setDim(v: Float) = apply { it.withActiveSliders { s -> s.copy(dim = v) } }

    fun setBlur(v: Float) = apply { it.withActiveSliders { s -> s.copy(blur = v) } }

    fun setFrost(v: Float) = apply { it.withActiveSliders { s -> s.copy(frost = v) } }

    fun setGlassEnabled(enabled: Boolean) = apply { it.copy(glassEnabled = enabled) }

    fun setGlassClarity(v: Float) = apply { it.withActiveSliders { s -> s.copy(clarity = v) } }

    fun setGlassStyle(v: GlassStyle) = apply { it.copy(glassStyle = v) }

    fun setGlassRefraction(v: Float) = apply { it.copy(glassRefraction = v) }

    fun setReduceDynamicBlur(v: Boolean) = apply { it.copy(reduceDynamicBlur = v) }

    fun setReduceAnimation(v: Boolean) = apply { it.copy(reduceAnimation = v) }

    fun resetDefaults() = apply { AppearanceState() }
}

/**
 * 全局外观快照（与 CurrentPalette 同构）：供非 Composable 的令牌门面读取。
 * SonicraftTheme 组合时写入；ThemeManager 的监听会触发上层重组并刷新。
 */
object CurrentAppearance {
    val state = mutableStateOf(AppearanceState())
    val snapshot: AppearanceState get() = state.value
    fun update(appearance: AppearanceState) { state.value = appearance }
}
