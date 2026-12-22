package com.coooolfan.xiaomialbumsyncer.utils

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class S3ClientTest {

    @Test
    fun derivesSignatureKeyMatchingAwsVector() {
        // AWS 官方示例：secret / 20150830 / us-east-1 / iam
        val key = S3Client.signatureKey(
            "wJalrXUtnFEMI/K7MDENG+bPxRfiCYEXAMPLEKEY",
            "20150830",
            "us-east-1",
            "iam",
        )
        assertEquals(
            "c4afb1cc5771d871763a393e44b703571b55cc28424d1a5e86da6ed3c154a4b9",
            S3Client.hex(key),
        )
    }

    @Test
    fun sha256OfEmptyMatchesConstant() {
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            S3Client.hex(S3Client.sha256(ByteArray(0))),
        )
    }

    @Test
    fun hmacSha256KnownVector() {
        val mac = S3Client.hmacSha256(
            "key".toByteArray(Charsets.UTF_8),
            "The quick brown fox jumps over the lazy dog".toByteArray(Charsets.UTF_8),
        )
        assertEquals("f7bc83f430538424b13298e6aa6fb143ef4d59a14946175997479dbc2d1a3cd8", S3Client.hex(mac))
    }

    @Test
    fun objectUrlUsesAwsEncoding() {
        val client = S3Client("auto", "https://example.com/", "ak", "sk")
        assertEquals(
            "/bucket/media/%E4%B8%AD%20a%2Bb%281%29.jpg",
            client.objectUrl("bucket", "media/中 a+b(1).jpg").encodedPath,
        )
    }

    @Test
    fun uriEncodeFollowsAwsRules() {
        assertEquals("a%20b/c", S3Client.uriEncode("a b/c", false))
        assertEquals("a%20b%2Fc", S3Client.uriEncode("a b/c", true))
        assertEquals("~-_.", S3Client.uriEncode("~-_.", false))
        assertEquals("%E4%B8%AD", S3Client.uriEncode("中", false))
    }
}
