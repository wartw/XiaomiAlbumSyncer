package com.coooolfan.xiaomialbumsyncer.service

import com.coooolfan.xiaomialbumsyncer.model.*
import com.coooolfan.xiaomialbumsyncer.xiaomicloud.TokenManager
import com.coooolfan.xiaomialbumsyncer.xiaomicloud.XiaoMiApi
import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import org.babyfish.jimmer.sql.ast.mutation.SaveMode
import org.babyfish.jimmer.sql.dialect.SQLiteDialect
import org.babyfish.jimmer.sql.kt.KSqlClient
import org.babyfish.jimmer.sql.kt.newKSqlClient
import org.babyfish.jimmer.sql.runtime.ConnectionManager
import org.babyfish.jimmer.sql.runtime.DefaultDatabaseNamingStrategy
import org.flywaydb.core.Flyway
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.time.Instant
import kotlin.io.path.writeText

/**
 * 云端清理「本地有了就删云端」比对逻辑的回归测试。
 *
 * 用真实的 SQLite 测试库造数据、在磁盘上造真实文件，配合记录调用的 XiaoMiApi 替身，
 * 验证只有「本地文件存在且 SHA-1 与云端 checksum 一致」的资产才会被删除（移入回收站），
 * 其余（摘要不一致、本地缺失、未完成下载、录音）一律跳过。这样无需真实账号/照片即可回归。
 */
class CloudCleanupServiceTest {

    /** 记录 recycle 调用、永不触网的 XiaoMiApi 替身。 */
    private class RecordingXiaoMiApi(sql: KSqlClient) :
        XiaoMiApi(TokenManager(sql, NotifyService(sql))) {
        val recycled = mutableListOf<Pair<Long, Boolean>>() // assetId -> permanent
        override fun recycleGalleryAsset(accountId: Long, asset: Asset, permanent: Boolean): Boolean {
            recycled.add(asset.id to permanent)
            return true
        }
    }

    @Test
    fun deletesOnlyLocallyPresentShaMatchingAssets(@TempDir dir: Path) {
        val downloadDir = dir.resolve("download").also { Files.createDirectories(it) }
        val matchFile = downloadDir.resolve("match.jpg").also { it.writeText("real-cloud-bytes") }
        val mismatchFile = downloadDir.resolve("mismatch.jpg").also { it.writeText("locally-different") }
        val missingPath = downloadDir.resolve("missing.jpg") // 故意不创建

        withTestDb(dir) { sql, source ->
            val accountId = insertAccount(sql, CloudProvider.XIAOMI)
            val albumId = insertAlbum(sql, accountId)

            source.connection.use { c ->
                c.createStatement().use { st ->
                    st.executeUpdate("INSERT INTO crontab(id,name,config,description,enabled,account_id,sync_mode) VALUES(1,'t','{}','',0,$accountId,'FULL')")
                    st.executeUpdate("INSERT INTO crontab_history(id,crontab_id,start_time) VALUES(1,1,0)")

                    // 10: sha1 一致、本地存在、已完成下载 → 应删除
                    insertAsset(st, 10, "match.jpg", "IMAGE", albumId, sha1(matchFile))
                    insertDetail(st, 10, 10, matchFile.toString(), completed = true)
                    // 11: 本地存在但 sha1 不一致 → 跳过
                    insertAsset(st, 11, "mismatch.jpg", "IMAGE", albumId, "0".repeat(40))
                    insertDetail(st, 11, 11, mismatchFile.toString(), completed = true)
                    // 12: 已完成但本地文件缺失 → 跳过
                    insertAsset(st, 12, "missing.jpg", "IMAGE", albumId, "a".repeat(40))
                    insertDetail(st, 12, 12, missingPath.toString(), completed = true)
                    // 13: 文件在、sha1 一致，但下载未完成 → 不是候选，跳过
                    insertAsset(st, 13, "pending.jpg", "IMAGE", albumId, sha1(matchFile))
                    insertDetail(st, 13, 13, matchFile.toString(), completed = false)
                    // 14: 录音 → 永远忽略
                    insertAsset(st, 14, "voice.mp3", "AUDIO", albumId, "b".repeat(40))
                    insertDetail(st, 14, 14, matchFile.toString(), completed = true)
                }
            }

            val api = RecordingXiaoMiApi(sql)
            val service = CloudCleanupService(sql, api)

            // preview：非录音资产 4 个（10/11/12/13）；本地文件存在的 2 个（match、mismatch）
            val preview = service.preview(accountId, null)
            assertEquals(4L, preview.total)
            assertEquals(2L, preview.localPresent)

            // cleanup：仅 asset 10 被删除（移入回收站 permanent=false）
            val result = service.cleanup(accountId, null, permanent = false)
            assertEquals(1, result.deleted)
            assertEquals(0, result.failed)
            assertEquals(3, result.skipped)
            assertEquals(false, result.permanent)
            assertEquals(listOf(10L to false), api.recycled)

            // 再次清理：已删除的不再重复请求
            assertEquals(0, service.cleanup(accountId, null, permanent = false).deleted)
            assertEquals(3L, service.preview(accountId, null).total)
            assertEquals(listOf(10L to false), api.recycled)
        }
    }

    @Test
    fun honorsAlbumScopeAndPermanentFlag(@TempDir dir: Path) {
        val downloadDir = dir.resolve("download").also { Files.createDirectories(it) }
        val fileA = downloadDir.resolve("a.jpg").also { it.writeText("album-a-bytes") }
        val fileB = downloadDir.resolve("b.jpg").also { it.writeText("album-b-bytes") }

        withTestDb(dir) { sql, source ->
            val accountId = insertAccount(sql, CloudProvider.XIAOMI)
            val albumA = insertAlbum(sql, accountId, remoteKey = "1", name = "A")
            val albumB = insertAlbum(sql, accountId, remoteKey = "2", name = "B")

            source.connection.use { c ->
                c.createStatement().use { st ->
                    st.executeUpdate("INSERT INTO crontab(id,name,config,description,enabled,account_id,sync_mode) VALUES(1,'t','{}','',0,$accountId,'FULL')")
                    st.executeUpdate("INSERT INTO crontab_history(id,crontab_id,start_time) VALUES(1,1,0)")
                    insertAsset(st, 20, "a.jpg", "IMAGE", albumA, sha1(fileA))
                    insertDetail(st, 20, 20, fileA.toString(), completed = true)
                    insertAsset(st, 21, "b.jpg", "IMAGE", albumB, sha1(fileB))
                    insertDetail(st, 21, 21, fileB.toString(), completed = true)
                }
            }

            val api = RecordingXiaoMiApi(sql)
            val service = CloudCleanupService(sql, api)

            // 仅限相册 A，且彻底删除
            val result = service.cleanup(accountId, albumA, permanent = true)
            assertEquals(1, result.deleted)
            assertEquals(true, result.permanent)
            assertEquals(listOf(20L to true), api.recycled) // 相册 B 的 21 不受影响
        }
    }

    @Test
    fun rejectsICloudAccount(@TempDir dir: Path) {
        withTestDb(dir) { sql, _ ->
            val accountId = insertAccount(sql, CloudProvider.ICLOUD)
            val service = CloudCleanupService(sql, RecordingXiaoMiApi(sql))
            assertThrows(IllegalArgumentException::class.java) { service.preview(accountId, null) }
            assertThrows(IllegalArgumentException::class.java) { service.cleanup(accountId, null, permanent = false) }
        }
    }

    @Test
    fun timelineBaselineIgnoresIncompleteRunsAndIsResetByCleanup(@TempDir dir: Path) {
        val file = dir.resolve("a.jpg").also { it.writeText("bytes") }
        withTestDb(dir) { sql, source ->
            val accountId = insertAccount(sql, CloudProvider.XIAOMI)
            val albumId = insertAlbum(sql, accountId)
            val snapshot = """{"1":{"indexHash":"%s","dayCount":{"2026-01-01":3}}}"""
            source.connection.use { c ->
                c.createStatement().use { st ->
                    st.executeUpdate("INSERT INTO crontab(id,name,config,description,enabled,account_id,sync_mode) VALUES(1,'t','{}','',0,$accountId,'TIMELINE')")
                    fun history(id: Int, hash: String, fetched: Int) = st.executeUpdate(
                        "INSERT INTO crontab_history(id,crontab_id,start_time,end_time,timeline_snapshot,fetched_all_assets) " +
                            "VALUES($id,1,$id,$id,'${snapshot.format(hash)}',$fetched)"
                    )
                    history(1, "complete", 1)
                    history(2, "aborted", 0)
                    insertAsset(st, 30, "a.jpg", "IMAGE", albumId, sha1(file))
                    insertDetail(st, 30, 30, file.toString(), completed = true)
                }
            }
            val current = CrontabHistory {
                id = 3
                crontab { id = 1 }
            }
            val crontabs = CrontabService(sql)
            assertEquals("complete", crontabs.getAlbumTimelinesHistory(current)[1L]?.indexHash)

            CloudCleanupService(sql, RecordingXiaoMiApi(sql)).cleanup(accountId, null, permanent = false)
            assertTrue(crontabs.getAlbumTimelinesHistory(current).isEmpty())
        }
    }

    // ---- 测试基建 ----

    private fun withTestDb(dir: Path, block: (KSqlClient, HikariDataSource) -> Unit) {
        HikariDataSource(HikariConfig().apply {
            jdbcUrl = "jdbc:sqlite:${dir.resolve("cleanup.db")}"
            maximumPoolSize = 1
            connectionInitSql = "PRAGMA foreign_keys=ON"
        }).use { source ->
            Flyway.configure().dataSource(source).locations("classpath:db/migration").load().migrate()
            val sql = newKSqlClient {
                setDialect(SQLiteDialect())
                setConnectionManager(ConnectionManager.simpleConnectionManager(source))
                setDatabaseNamingStrategy(DefaultDatabaseNamingStrategy.LOWER_CASE)
            }
            block(sql, source)
        }
    }

    private fun insertAccount(sql: KSqlClient, provider: CloudProvider): Long =
        sql.saveCommand(ProviderAccount {
            nickname = provider.name
            this.provider = provider
            userId = provider.name
            credentials = "{}"
        }, SaveMode.INSERT_ONLY).execute().modifiedEntity.id

    private fun insertAlbum(sql: KSqlClient, accountId: Long, remoteKey: String = "1", name: String = "cam"): Long =
        sql.saveCommand(Album {
            this.accountId = accountId
            this.remoteKey = remoteKey
            this.name = name
            assetCount = 0
            lastUpdateTime = Instant.EPOCH
            shadow = false
        }, SaveMode.INSERT_ONLY).execute().modifiedEntity.id

    private fun insertAsset(st: java.sql.Statement, id: Long, name: String, type: String, albumId: Long, checksum: String) {
        st.executeUpdate(
            "INSERT INTO asset(id,remote_key,file_name,type,date_taken,album_id,checksum,mime_type,title,size) " +
                "VALUES($id,'$id','$name','$type',0,$albumId,'$checksum','image/jpeg','$name',10)"
        )
    }

    private fun insertDetail(st: java.sql.Statement, id: Long, assetId: Long, path: String, completed: Boolean) {
        val flag = if (completed) 1 else 0
        st.executeUpdate(
            "INSERT INTO crontab_history_detail(id,crontab_history_id,asset_id,download_time,file_path,download_completed) " +
                "VALUES($id,1,$assetId,0,'$path',$flag)"
        )
    }

    /** 独立计算 SHA-1（不复用被测代码），作为云端 checksum 的参照。 */
    private fun sha1(path: Path): String =
        MessageDigest.getInstance("SHA-1").digest(Files.readAllBytes(path))
            .joinToString("") { "%02x".format(it) }
}
