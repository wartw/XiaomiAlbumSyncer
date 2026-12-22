package com.coooolfan.xiaomialbumsyncer.utils

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.Instant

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
    fun signsRequestMatchingAwsS3Example() {
        // AWS 文档「Signature Calculations: Examples」中的 GET Bucket (List Objects)
        val client = S3Client("us-east-1", null, "AKIAIOSFODNN7EXAMPLE", "wJalrXUtnFEMI/K7MDENG/bPxRfiCYEXAMPLEKEY")
        val request = client.signedRequest(
            "GET",
            "https://examplebucket.s3.amazonaws.com/?max-keys=2&prefix=J".toHttpUrl(),
            null,
            S3Client.EMPTY_PAYLOAD_HASH,
            Instant.parse("2013-05-24T00:00:00Z"),
        )
        assertEquals(
            "34b48302e7b5fa45bde8084f4b7868a86f0a534bc59db6670ed5711ef69dc6f7",
            request.header("Authorization")!!.substringAfter("Signature="),
        )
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
