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

/**
 * 外观设置快照。
 *
 * @param dim 暗化强度 0..1（背景层叠 ScColors.Page 遮罩；越高纹理/照片越退到主题底色后面）
 * @param blur 背景模糊强度 0..1（毛玻璃开启且 API 31+ 时对背景照片做实时 BlurEffect；半径 = blur × 24dp）
 * @param frost 卡片雾化半径 0..1（毛玻璃开启时卡片自身磨砂的模糊半径 = frost × 32dp，独立于背景模糊）
 * @param glassEnabled 毛玻璃总开关：开 = 卡片半透明 + 背景层模糊；关 = 卡片恢复不透明 + 背景不模糊
 * @param glassClarity 玻璃通透度偏移 -1..1：0=自动（随背景亮度适配）；
 *   正值更透（降卡面底/减奶白层/提高光），负值更实（加奶白层/卡面底）
 * @param photoPath 自定义照片的私有缓存绝对路径（app filesDir/appearance/wallpaper.jpg）
 * @param photoLuma 裁剪后照片的平均感知亮度 0..1（保存时计算；供卡片透明度与遮罩自适应）
 */
/** 玻璃样式：毛玻璃（磨砂）或液态玻璃（折射 + 小模糊）。 */
enum class GlassStyle { FROST, LIQUID }

data class AppearanceState(
    val bgMode: BgMode = BgMode.BUILTIN,
    val texture: BgTexture = BgTexture.PAPER,
    val photoPath: String? = null,
    val photoLuma: Float? = null,
    val dim: Float = 0.30f,
    val blur: Float = 0.35f,
    val frost: Float = 0.6f,
    val glassEnabled: Boolean = true,
    val glassClarity: Float = 0f,
    val glassStyle: GlassStyle = GlassStyle.FROST,
    /** 玻璃折射强度 0..1.5（0 = 关闭边缘折射） */
    val glassRefraction: Float = 1f,
    /** 减少动态模糊：停止逐帧录制背景，玻璃退化为半透明实色 */
    val reduceDynamicBlur: Boolean = false,
    /** 减少动画：所有界面动效直接落位 */
    val reduceAnimation: Boolean = false,
) {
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
    const val KEY_BG_DIM = "appearance_bg_dim"
    const val KEY_BG_BLUR = "appearance_bg_blur"
    const val KEY_FROST = "appearance_frost"
    const val KEY_GLASS = "appearance_glass_enabled"
    const val KEY_GLASS_CLARITY = "appearance_glass_clarity"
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
        KEY_BG_MODE, KEY_BG_TEXTURE, KEY_BG_PHOTO, KEY_BG_LUMA, KEY_BG_DIM, KEY_BG_BLUR, KEY_FROST,
        KEY_GLASS, KEY_GLASS_CLARITY, KEY_GLASS_STYLE, KEY_GLASS_REFRACTION, KEY_REDUCE_BLUR, KEY_REDUCE_ANIM,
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
        return AppearanceState(
            bgMode = if (rawMode == BgMode.PHOTO && photo == null) BgMode.BUILTIN else rawMode,
            texture = BgTexture.fromKey(sp.getString(KEY_BG_TEXTURE, BgTexture.PAPER.key)),
            photoPath = photo,
            photoLuma = if (sp.contains(KEY_BG_LUMA)) {
                sp.getFloat(KEY_BG_LUMA, 0.5f).coerceIn(0f, 1f)
            } else {
                null
            },
            dim = sp.getFloat(KEY_BG_DIM, 0.30f).coerceIn(0f, 1f),
            blur = sp.getFloat(KEY_BG_BLUR, 0.35f).coerceIn(0f, 1f),
            frost = sp.getFloat(KEY_FROST, 0.6f).coerceIn(0f, 1f),
            glassEnabled = sp.getBoolean(KEY_GLASS, true),
            glassClarity = sp.getFloat(KEY_GLASS_CLARITY, 0f).coerceIn(-1f, 1f),
            glassStyle = runCatching { GlassStyle.valueOf(sp.getString(KEY_GLASS_STYLE, GlassStyle.FROST.name)!!) }.getOrDefault(GlassStyle.FROST),
            glassRefraction = sp.getFloat(KEY_GLASS_REFRACTION, 1f).coerceIn(0f, 1.5f),
            reduceDynamicBlur = sp.getBoolean(KEY_REDUCE_BLUR, false),
            reduceAnimation = sp.getBoolean(KEY_REDUCE_ANIM, false),
        )
    }

    private fun apply(transform: (AppearanceState) -> AppearanceState) {
        val next = transform(_state.value).let {
            it.copy(
                dim = it.dim.coerceIn(0f, 1f),
                blur = it.blur.coerceIn(0f, 1f),
                frost = it.frost.coerceIn(0f, 1f),
                glassClarity = it.glassClarity.coerceIn(-1f, 1f),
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
            putFloat(KEY_BG_DIM, next.dim)
            putFloat(KEY_BG_BLUR, next.blur)
            putFloat(KEY_FROST, next.frost)
            putBoolean(KEY_GLASS, next.glassEnabled)
            putFloat(KEY_GLASS_CLARITY, next.glassClarity)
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

    fun setDim(v: Float) = apply { it.copy(dim = v) }

    fun setBlur(v: Float) = apply { it.copy(blur = v) }

    fun setFrost(v: Float) = apply { it.copy(frost = v) }

    fun setGlassEnabled(enabled: Boolean) = apply { it.copy(glassEnabled = enabled) }

    fun setGlassClarity(v: Float) = apply { it.copy(glassClarity = v) }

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
