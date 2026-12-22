package com.coooolfan.xiaomialbumsyncer.service

import com.coooolfan.xiaomialbumsyncer.model.*
import com.coooolfan.xiaomialbumsyncer.utils.verifyFileSha1
import com.coooolfan.xiaomialbumsyncer.xiaomicloud.XiaoMiApi
import org.babyfish.jimmer.sql.ast.mutation.SaveMode
import org.babyfish.jimmer.sql.kt.KSqlClient
import org.babyfish.jimmer.sql.kt.ast.expression.asc
import org.babyfish.jimmer.sql.kt.ast.expression.eq
import org.babyfish.jimmer.sql.kt.ast.expression.gt
import org.babyfish.jimmer.sql.kt.ast.expression.ne
import org.babyfish.jimmer.sql.kt.ast.expression.notExists
import org.babyfish.jimmer.sql.kt.ast.expression.valueIn
import org.noear.solon.annotation.Managed
import org.slf4j.LoggerFactory
import java.time.Instant
import kotlin.io.path.Path

/**
 * 云端清理服务：比对「已下载完成」的本地文件与云端资产，
 * 当本地文件存在且 SHA-1 与云端一致时，删除云端副本（默认移入回收站）。
 *
 * 安全约束：
 * - 仅处理小米云账号的图片/视频资产（录音使用独立接口，暂不支持）。
 * - 删除前强制校验本地文件存在且 SHA-1 与云端 checksum 一致，任何不一致/缺失都跳过，宁可不删。
 * - 默认 permanent=false，删除的资产进入云相册回收站，30 天内可恢复。
 */
@Managed
class CloudCleanupService(
    private val sql: KSqlClient,
    private val api: XiaoMiApi,
) {
    private val log = LoggerFactory.getLogger(CloudCleanupService::class.java)

    /**
     * 预览可清理的数量（按本地文件是否存在统计，不做 SHA-1 计算以保证速度）。
     * 实际删除时会对每个文件重新计算 SHA-1，只删除摘要一致的。
     */
    fun preview(accountId: Long, albumId: Long?): CloudCleanupPreview {
        requireXiaomi(accountId)
        var total = 0L
        var localPresent = 0L
        forEachDownloadedAsset(accountId, albumId) { _, filePath ->
            total++
            if (filePath != null && Path(filePath).let { java.nio.file.Files.isRegularFile(it) }) localPresent++
        }
        return CloudCleanupPreview(total = total, localPresent = localPresent)
    }

    /**
     * 执行清理：对每个「已下载完成」的资产重新校验 SHA-1，一致则删除云端副本。
     * @param permanent true 为彻底删除；false（默认）移入回收站。
     */
    fun cleanup(accountId: Long, albumId: Long?, permanent: Boolean): CloudCleanupResult {
        requireXiaomi(accountId)
        var deleted = 0
        var failed = 0
        var skipped = 0

        forEachDownloadedAsset(accountId, albumId) { asset, filePath ->
            if (filePath == null || !verifyFileSha1(Path(filePath), asset.checksum)) {
                // 本地缺失或摘要不一致：跳过，绝不删除云端
                skipped++
                return@forEachDownloadedAsset
            }
            val ok = try {
                api.recycleGalleryAsset(accountId, asset, permanent).also { if (it) markDeleted(asset.id) }
            } catch (e: Exception) {
                log.error("删除云端资产 {} 时发生异常", asset.id, e)
                false
            }
            if (ok) deleted++ else failed++
        }

        if (deleted > 0) invalidateTimelineBaseline(accountId)

        log.info(
            "云端清理完成 account={} album={} permanent={} 删除={} 失败={} 跳过={}",
            accountId, albumId, permanent, deleted, failed, skipped
        )
        return CloudCleanupResult(deleted = deleted, failed = failed, skipped = skipped, permanent = permanent)
    }

    private fun markDeleted(assetId: Long) {
        sql.saveCommand(AssetCloudDeletion {
            asset { id = assetId }
            deletedAt = Instant.now()
        }, SaveMode.INSERT_ONLY).execute()
    }

    /**
     * 时间线对比只看每日数量的增长。云端数量因清理而减少后，旧快照会掩盖同一天新增的资产，
     * 因此清空该账号的快照，让下一轮时间线任务执行完整刷新。
     */
    private fun invalidateTimelineBaseline(accountId: Long) {
        val crontabIds = sql.executeQuery(Crontab::class) {
            where(table.accountId eq accountId)
            select(table.id)
        }
        if (crontabIds.isEmpty()) return
        sql.executeUpdate(CrontabHistory::class) {
            set(table.timelineSnapshot, emptyMap<Long, AlbumTimeline>())
            where(table.crontabId valueIn crontabIds)
        }
    }

    private fun requireXiaomi(accountId: Long) {
        val provider = sql.findById(ProviderAccount::class, accountId)?.provider
        require(provider != CloudProvider.ICLOUD) { "云端清理目前仅支持小米云账号" }
    }

    /**
     * 遍历指定账号（可选相册）下「已下载完成」的图片/视频资产，附带其本地文件路径。
     * 分页扫描以避免大相册内存压力；filePath 取该资产任一已完成下载记录的路径。
     */
    private fun forEachDownloadedAsset(
        accountId: Long,
        albumId: Long?,
        handler: (asset: Asset, filePath: String?) -> Unit,
    ) {
        val pageSize = 500
        var lastId = 0L
        while (true) {
            val assets = sql.createQuery(Asset::class) {
                where(table.album.accountId eq accountId)
                where(table.id gt lastId)
                where(table.type ne AssetType.AUDIO)
                where(notExists(subQuery(AssetCloudDeletion::class) {
                    where(table.assetId eq parentTable.id)
                    select(table)
                }))
                if (albumId != null) where(table.albumId eq albumId)
                orderBy(table.id.asc())
                select(table.fetchBy {
                    remoteKey()
                    fileName()
                    type()
                    checksum()
                })
            }.limit(pageSize).execute()

            if (assets.isEmpty()) break
            lastId = assets.last().id

            // 批量取出这批资产的「已完成下载」路径，避免逐条查询
            val assetIds = assets.map { it.id }
            val pathByAssetId = sql.createQuery(CrontabHistoryDetail::class) {
                where(table.asset.id valueIn assetIds)
                where(table.downloadCompleted eq true)
                orderBy(table.id.asc())
                select(table.fetchBy {
                    filePath()
                    asset { }
                })
            }.execute().associate { it.asset.id to it.filePath }

            assets.forEach { asset -> handler(asset, pathByAssetId[asset.id]) }
        }
    }
}

data class CloudCleanupPreview(
    val total: Long,
    val localPresent: Long,
)

data class CloudCleanupResult(
    val deleted: Int,
    val failed: Int,
    val skipped: Int,
    val permanent: Boolean,
)
