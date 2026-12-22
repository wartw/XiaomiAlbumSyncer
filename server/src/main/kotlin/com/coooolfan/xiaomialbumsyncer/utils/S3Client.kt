package com.coooolfan.xiaomialbumsyncer.utils

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.security.MessageDigest
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * 极简 S3 兼容客户端，基于 OkHttp + AWS Signature V4，仅实现备份所需操作：
 * PutObject / ListObjectsV2 / DeleteObject / HeadObject。
 *
 * 使用 path-style 寻址（`<endpoint>/<bucket>/<key>`）兼容 AWS S3 与 Cloudflare R2；
 * 上传用 UNSIGNED-PAYLOAD（HTTPS 下安全）以避免对大文件二次哈希。
 *
 * 不引入 AWS SDK：SDK 在 GraalVM 原生镜像下需要大量反射元数据，而 CI 无法在无真实
 * 凭证时自动采集；手写签名以 AWS 文档的完整请求示例单测验证。
 *
 * 签名要点：canonicalUri 与 canonicalQuery 直接取自实际发出的 URL（encodedPath /
 * encodedQuery），保证与 S3 端据以校验的内容完全一致。
 */
class S3Client(
    private val region: String,
    endpoint: String?,
    private val accessKeyId: String,
    private val secretAccessKey: String,
    private val httpClient: OkHttpClient = defaultClient,
) {
    private val baseUrl: String = (endpoint?.trim()?.trimEnd('/').takeUnless { it.isNullOrEmpty() }
        ?: "https://s3.$region.amazonaws.com")

    internal fun objectUrl(bucket: String, key: String): HttpUrl {
        val builder = baseUrl.toHttpUrl().newBuilder().addEncodedPathSegment(uriEncode(bucket, true))
        key.split('/').filter { it.isNotEmpty() }.forEach { builder.addEncodedPathSegment(uriEncode(it, true)) }
        return builder.build()
    }

    /** 上传文件。 */
    fun putObject(bucket: String, key: String, file: File, contentType: String = "application/octet-stream") {
        put(bucket, key, file.asRequestBody(contentType.toMediaType()))
    }

    /** 上传字节内容。 */
    fun putObject(bucket: String, key: String, bytes: ByteArray, contentType: String = "application/octet-stream") {
        put(bucket, key, bytes.toRequestBody(contentType.toMediaType()))
    }

    private fun put(bucket: String, key: String, body: RequestBody) {
        val req = signedRequest("PUT", objectUrl(bucket, key), body = body, payloadHash = UNSIGNED_PAYLOAD)
        httpClient.newCall(req).execute().use { res ->
            check(res.isSuccessful) { "PutObject 失败 key=$key code=${res.code}: ${res.body?.string()?.take(300)}" }
        }
    }

    /** 对象是否存在。 */
    fun objectExists(bucket: String, key: String): Boolean {
        val req = signedRequest("HEAD", objectUrl(bucket, key), body = null, payloadHash = EMPTY_PAYLOAD_HASH)
        httpClient.newCall(req).execute().use { res ->
            if (res.code == 404) return false
            check(res.isSuccessful) { "HeadObject 失败 key=$key code=${res.code}" }
            return true
        }
    }

    /** 删除对象。 */
    fun deleteObject(bucket: String, key: String) {
        val req = signedRequest("DELETE", objectUrl(bucket, key), body = null, payloadHash = EMPTY_PAYLOAD_HASH)
        httpClient.newCall(req).execute().use { res ->
            check(res.isSuccessful || res.code == 404) { "DeleteObject 失败 key=$key code=${res.code}" }
        }
    }

    /** 列出指定前缀下的所有对象键（ListObjectsV2，自动翻页）。 */
    fun listObjects(bucket: String, prefix: String): List<String> {
        val keys = mutableListOf<String>()
        var continuationToken: String? = null
        do {
            val params = sortedMapOf("list-type" to "2", "prefix" to prefix)
            if (continuationToken != null) params["continuation-token"] = continuationToken
            val canonicalQuery = params.entries.joinToString("&") {
                "${uriEncode(it.key, true)}=${uriEncode(it.value, true)}"
            }
            val url = "$baseUrl/$bucket".toHttpUrl().newBuilder().encodedQuery(canonicalQuery).build()
            val req = signedRequest("GET", url, body = null, payloadHash = EMPTY_PAYLOAD_HASH)
            val xml = httpClient.newCall(req).execute().use { res ->
                check(res.isSuccessful) { "ListObjects 失败 code=${res.code}: ${res.body?.string()?.take(300)}" }
                res.body?.string().orEmpty()
            }
            KEY_REGEX.findAll(xml).forEach { keys.add(unescapeXml(it.groupValues[1])) }
            continuationToken = NEXT_TOKEN_REGEX.find(xml)?.groupValues?.get(1)?.let { unescapeXml(it) }
        } while (!continuationToken.isNullOrEmpty())
        return keys
    }

    // ---- SigV4 ----

    internal fun signedRequest(
        method: String,
        url: HttpUrl,
        body: RequestBody?,
        payloadHash: String,
        now: Instant = Instant.now(),
    ): Request {
        val amzDate = AMZ_DATE.format(now)
        val dateStamp = DATE_STAMP.format(now)
        val defaultPort = if (url.scheme == "https") 443 else 80
        val host = if (url.port == defaultPort) url.host else "${url.host}:${url.port}"

        val headers = sortedMapOf(
            "host" to host,
            "x-amz-content-sha256" to payloadHash,
            "x-amz-date" to amzDate,
        )
        val canonicalHeaders = headers.entries.joinToString("") { "${it.key}:${it.value}\n" }
        val signedHeaders = headers.keys.joinToString(";")

        val canonicalRequest = listOf(
            method,
            url.encodedPath,
            url.encodedQuery ?: "",
            canonicalHeaders,
            signedHeaders,
            payloadHash,
        ).joinToString("\n")

        val scope = "$dateStamp/$region/s3/aws4_request"
        val stringToSign = listOf(
            "AWS4-HMAC-SHA256",
            amzDate,
            scope,
            hex(sha256(canonicalRequest.toByteArray(Charsets.UTF_8))),
        ).joinToString("\n")

        val signingKey = signatureKey(secretAccessKey, dateStamp, region, "s3")
        val signature = hex(hmacSha256(signingKey, stringToSign.toByteArray(Charsets.UTF_8)))
        val authorization =
            "AWS4-HMAC-SHA256 Credential=$accessKeyId/$scope, SignedHeaders=$signedHeaders, Signature=$signature"

        val builder = Request.Builder()
            .url(url)
            .header("Host", host)
            .header("x-amz-content-sha256", payloadHash)
            .header("x-amz-date", amzDate)
            .header("Authorization", authorization)
        when (method) {
            "GET" -> builder.get()
            "HEAD" -> builder.head()
            "DELETE" -> builder.delete()
            "PUT" -> builder.put(body!!)
            else -> error("unsupported method $method")
        }
        return builder.build()
    }

    companion object {
        private const val UNSIGNED_PAYLOAD = "UNSIGNED-PAYLOAD"
        internal const val EMPTY_PAYLOAD_HASH =
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"
        private val AMZ_DATE: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC)
        private val DATE_STAMP: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyyMMdd").withZone(ZoneOffset.UTC)
        private val KEY_REGEX = Regex("<Key>(.*?)</Key>")
        private val NEXT_TOKEN_REGEX = Regex("<NextContinuationToken>(.*?)</NextContinuationToken>")

        private val defaultClient: OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(Duration.ofSeconds(30))
            .writeTimeout(Duration.ofMinutes(30))
            .readTimeout(Duration.ofMinutes(5))
            .retryOnConnectionFailure(true)
            .build()

        /** AWS 风格 URI 编码：unreserved 不编码，其余 %XX（大写）；encodeSlash=false 时保留 '/'。 */
        fun uriEncode(input: String, encodeSlash: Boolean): String {
            val sb = StringBuilder()
            for (b in input.toByteArray(Charsets.UTF_8)) {
                val ch = b.toInt() and 0xFF
                val c = ch.toChar()
                when {
                    c in 'A'..'Z' || c in 'a'..'z' || c in '0'..'9' || c == '-' || c == '_' || c == '.' || c == '~' ->
                        sb.append(c)
                    c == '/' -> sb.append(if (encodeSlash) "%2F" else "/")
                    else -> sb.append('%').append("%02X".format(ch))
                }
            }
            return sb.toString()
        }

        fun signatureKey(secret: String, dateStamp: String, region: String, service: String): ByteArray {
            val kDate = hmacSha256("AWS4$secret".toByteArray(Charsets.UTF_8), dateStamp.toByteArray(Charsets.UTF_8))
            val kRegion = hmacSha256(kDate, region.toByteArray(Charsets.UTF_8))
            val kService = hmacSha256(kRegion, service.toByteArray(Charsets.UTF_8))
            return hmacSha256(kService, "aws4_request".toByteArray(Charsets.UTF_8))
        }

        fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(key, "HmacSHA256"))
            return mac.doFinal(data)
        }

        fun sha256(data: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(data)

        fun hex(bytes: ByteArray): String {
            val sb = StringBuilder(bytes.size * 2)
            for (b in bytes) sb.append("%02x".format(b.toInt() and 0xFF))
            return sb.toString()
        }

        private fun unescapeXml(s: String): String =
            s.replace("&lt;", "<").replace("&gt;", ">")
                .replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")
    }
}
