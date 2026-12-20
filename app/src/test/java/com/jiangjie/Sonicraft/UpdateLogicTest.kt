package com.jiangjie.Sonicraft

import com.jiangjie.Sonicraft.update.ApkVerifier
import com.jiangjie.Sonicraft.update.UpdateChecker
import com.jiangjie.Sonicraft.update.UpdateSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateLogicTest {

    private val hex64 = "a".repeat(64)

    @Test
    fun updateSourceKeyAndFallbackOrder() {
        assertEquals(UpdateSource.GITEE, UpdateSource.DEFAULT)
        assertEquals(UpdateSource.GITEE, UpdateSource.fromKey(null))
        assertEquals(UpdateSource.GITEE, UpdateSource.fromKey(""))
        assertEquals(UpdateSource.GITEE, UpdateSource.fromKey("unknown-source"))
        assertEquals(UpdateSource.GITHUB, UpdateSource.fromKey("github"))
        assertEquals(UpdateSource.GITEE, UpdateSource.fromKey("gitee"))
        assertEquals(listOf(UpdateSource.GITEE, UpdateSource.GITHUB), UpdateSource.GITEE.fallbackOrder())
        assertEquals(listOf(UpdateSource.GITHUB, UpdateSource.GITEE), UpdateSource.GITHUB.fallbackOrder())
    }

    @Test
    fun parseManifestValid() {
        val json = """
            {
              "versionCode": 17,
              "versionName": "0.7.2",
              "url": "https://example.com/Sonicraft-0.7.2.apk",
              "sha256": "SHA256:${hex64.uppercase()}",
              "size": 15851939,
              "note": "更新说明"
            }
        """.trimIndent()
        val m = UpdateChecker.parseManifest(json).getOrThrow()
        assertEquals(17, m.versionCode)
        assertEquals("0.7.2", m.versionName)
        assertEquals("https://example.com/Sonicraft-0.7.2.apk", m.url)
        assertEquals(hex64, m.sha256)
        assertEquals(15851939L, m.size)
        assertEquals("更新说明", m.note)
    }

    @Test
    fun parseManifestRejectsInvalidFields() {
        // 非 https
        assertTrue(
            UpdateChecker.parseManifest(
                """{"versionCode":17,"url":"http://example.com/a.apk","sha256":"$hex64"}""",
            ).isFailure,
        )
        // SHA-256 缺失/长度错
        assertTrue(
            UpdateChecker.parseManifest(
                """{"versionCode":17,"url":"https://example.com/a.apk","sha256":""}""",
            ).isFailure,
        )
        assertTrue(
            UpdateChecker.parseManifest(
                """{"versionCode":17,"url":"https://example.com/a.apk","sha256":"abc"}""",
            ).isFailure,
        )
        // versionCode 非正
        assertTrue(
            UpdateChecker.parseManifest(
                """{"versionCode":0,"url":"https://example.com/a.apk","sha256":"$hex64"}""",
            ).isFailure,
        )
        // size 负数
        assertTrue(
            UpdateChecker.parseManifest(
                """{"versionCode":17,"url":"https://example.com/a.apk","sha256":"$hex64","size":-1}""",
            ).isFailure,
        )
    }

    @Test
    fun sha256HexMatchesKnownVector() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            ApkVerifier.sha256Hex("abc".toByteArray(Charsets.UTF_8)),
        )
    }
}
