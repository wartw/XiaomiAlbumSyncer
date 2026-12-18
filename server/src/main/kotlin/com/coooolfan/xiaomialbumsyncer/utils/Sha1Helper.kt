package com.coooolfan.xiaomialbumsyncer.utils

import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest

/**
 * 计算本地文件的 SHA-1 摘要（小写 16 进制）。
 *
 * 小米云相册的 Asset.checksum 字段即为该文件的 SHA-1，
 * 用于「本地已下载」比对：只有本地文件存在且摘要与云端一致时，才允许删除云端副本。
 */
fun sha1OfFile(path: Path): String {
    val digest = MessageDigest.getInstance("SHA-1")
    Files.newInputStream(path).use { input ->
        val buffer = ByteArray(1 shl 16)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            digest.update(buffer, 0, read)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

/**
 * 校验本地文件的 SHA-1 是否与期望值一致（忽略大小写）。
 * 文件不存在或读取失败时返回 false，确保删除云端前永远「宁可不删」。
 */
fun verifyFileSha1(path: Path, expectedSha1: String): Boolean {
    if (expectedSha1.isBlank()) return false
    if (!Files.isRegularFile(path)) return false
    return runCatching { sha1OfFile(path).equals(expectedSha1, ignoreCase = true) }.getOrDefault(false)
}
