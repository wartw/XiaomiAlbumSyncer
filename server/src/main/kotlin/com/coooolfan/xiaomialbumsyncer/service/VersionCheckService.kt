package com.coooolfan.xiaomialbumsyncer.service

import com.coooolfan.xiaomialbumsyncer.utils.AppVersion
import com.coooolfan.xiaomialbumsyncer.utils.VersionCompare
import com.coooolfan.xiaomialbumsyncer.utils.client
import com.coooolfan.xiaomialbumsyncer.utils.executeWithRetry
import com.coooolfan.xiaomialbumsyncer.utils.objectMapper
import com.coooolfan.xiaomialbumsyncer.utils.readTree
import com.coooolfan.xiaomialbumsyncer.utils.throwIfNotSuccess
import okhttp3.Request
import org.noear.solon.Solon
import org.noear.solon.annotation.Managed
import org.slf4j.LoggerFactory
import java.time.Duration
import java.time.Instant

/**
 * 版本更新检查：查询 GitHub 最新正式发行版（releases/latest，自动排除预发布），
 * 与当前运行版本比较。结果带 6 小时内存缓存，网络失败时回退到旧缓存，避免频繁请求 GitHub。
 */
@Managed
class VersionCheckService {

    private val log = LoggerFactory.getLogger(VersionCheckService::class.java)

    @Volatile
    private var cache: LatestRelease? = null

    private val ttl: Duration = Duration.ofHours(6)

    data class LatestRelease(
        val version: String,
        val htmlUrl: String,
        val publishedAt: String?,
        val fetchedAt: Instant,
    )

    data class VersionCheckResult(
        val current: String,
        val latest: String,
        val updateAvailable: Boolean,
        val releaseUrl: String,
        val publishedAt: String?,
    )

    /** 获取最新正式版本，命中缓存则直接返回；失败返回旧缓存（可能为 null）。 */
    fun latestRelease(): LatestRelease? {
        cache?.let { if (Duration.between(it.fetchedAt, Instant.now()) < ttl) return it }
        return try {
            val req = Request.Builder()
                .url("https://api.github.com/repos/$REPO/releases/latest")
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "XiaomiAlbumSyncer")
                .get()
                .build()
            val tree = client().executeWithRetry(req).use { res ->
                throwIfNotSuccess(res.code)
                Solon.context().objectMapper.readTree(res.body)
            }
            val tag = tree.at("/tag_name").asText("").removePrefix("v").removePrefix("V")
            if (tag.isBlank()) return cache
            LatestRelease(
                version = tag,
                htmlUrl = tree.at("/html_url").asText("https://github.com/$REPO/releases/latest"),
                publishedAt = tree.at("/published_at").asText(null),
                fetchedAt = Instant.now(),
            ).also { cache = it }
        } catch (e: Exception) {
            log.warn("检查最新版本失败: {}", e.message)
            cache
        }
    }

    /** 比较当前版本与最新正式版本。 */
    fun check(current: String = AppVersion.current()): VersionCheckResult {
        val release = latestRelease()
        val latest = release?.version.orEmpty()
        val updateAvailable = latest.isNotBlank() && VersionCompare.isNewer(latest, current)
        return VersionCheckResult(
            current = current,
            latest = latest,
            updateAvailable = updateAvailable,
            releaseUrl = release?.htmlUrl ?: "https://github.com/$REPO/releases/latest",
            publishedAt = release?.publishedAt,
        )
    }

    companion object {
        const val REPO = "wartw/XiaomiAlbumSyncer"
    }
}
