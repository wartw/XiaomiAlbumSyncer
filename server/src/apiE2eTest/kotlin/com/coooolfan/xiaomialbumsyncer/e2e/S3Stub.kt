package com.coooolfan.xiaomialbumsyncer.e2e

import com.sun.net.httpserver.HttpServer
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap

/** 进程内的极简 S3：path-style 的 PUT / HEAD / DELETE / ListObjectsV2。 */
class S3Stub : AutoCloseable {
    /** 解码后的「/桶/键」到内容 */
    val objects = ConcurrentHashMap<String, ByteArray>()

    private val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).apply {
        createContext("/") { exchange ->
            val path = exchange.requestURI.path
            val body = exchange.requestBody.readBytes()
            val signed = exchange.requestHeaders.getFirst("Authorization")?.startsWith("AWS4-HMAC-SHA256 ") == true
            var response = ByteArray(0)
            val status = when {
                !signed -> 403
                exchange.requestMethod == "PUT" -> 200.also { objects[path] = body }
                exchange.requestMethod == "HEAD" -> if (objects.containsKey(path)) 200 else 404
                exchange.requestMethod == "DELETE" -> 204.also { objects.remove(path) }
                else -> 200.also {
                    val prefix = exchange.requestURI.query.split('&').first { it.startsWith("prefix=") }.substringAfter('=')
                    response = objects.keys.map { it.removePrefix("$path/") }.filter { it.startsWith(prefix) }.sorted()
                        .joinToString("", "<ListBucketResult>", "</ListBucketResult>") { "<Contents><Key>$it</Key></Contents>" }
                        .toByteArray()
                }
            }
            exchange.sendResponseHeaders(status, if (response.isEmpty()) -1 else response.size.toLong())
            if (response.isNotEmpty()) exchange.responseBody.write(response)
            exchange.close()
        }
        start()
    }

    val endpoint: String get() = "http://127.0.0.1:${server.address.port}"

    override fun close() = server.stop(0)
}
