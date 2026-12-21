package com.coooolfan.xiaomialbumsyncer.utils

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.writeText

class Sha1HelperTest {
    // "hello" 的 SHA-1
    private val helloSha1 = "aaf4c61ddcc5e8a2dabede0f3b482cd9aea9434d"

    @Test
    fun computesSha1Hex(@TempDir dir: Path) {
        val file = dir.resolve("a.txt").also { it.writeText("hello") }
        assertEquals(helloSha1, sha1OfFile(file))
    }

    @Test
    fun verifyMatchesIgnoringCase(@TempDir dir: Path) {
        val file = dir.resolve("a.txt").also { it.writeText("hello") }
        assertTrue(verifyFileSha1(file, helloSha1))
        assertTrue(verifyFileSha1(file, helloSha1.uppercase()))
    }

    @Test
    fun verifyRejectsMismatch(@TempDir dir: Path) {
        val file = dir.resolve("a.txt").also { it.writeText("hello world") }
        assertFalse(verifyFileSha1(file, helloSha1))
    }

    @Test
    fun verifyRejectsMissingFile(@TempDir dir: Path) {
        assertFalse(verifyFileSha1(dir.resolve("nope.txt"), helloSha1))
    }

    @Test
    fun verifyRejectsBlankExpected(@TempDir dir: Path) {
        val file = dir.resolve("a.txt").also { it.writeText("hello") }
        assertFalse(verifyFileSha1(file, ""))
    }

    @Test
    fun verifyRejectsDirectory(@TempDir dir: Path) {
        val sub = dir.resolve("sub").also { Files.createDirectories(it) }
        assertFalse(verifyFileSha1(sub, helloSha1))
    }
}
