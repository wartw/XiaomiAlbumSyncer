package com.coooolfan.xiaomialbumsyncer.service

import com.coooolfan.xiaomialbumsyncer.model.*
import com.coooolfan.xiaomialbumsyncer.utils.S3Client
import org.babyfish.jimmer.sql.ast.mutation.SaveMode
import org.babyfish.jimmer.sql.kt.KSqlClient
import org.babyfish.jimmer.sql.kt.ast.expression.desc
import org.babyfish.jimmer.sql.kt.ast.expression.eq
import org.noear.solon.annotation.Init
import org.noear.solon.annotation.Managed
import org.slf4j.LoggerFactory
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.GZIPOutputStream
import javax.sql.DataSource
import kotlin.io.path.isRegularFile

/**
 * 备份服务：把数据库快照与已下载媒体增量上传到 S3 兼容存储（AWS S3 / Cloudflare R2）。
 * - 数据库：SQLite `VACUUM INTO` 一致性快照 → gzip → 上传到 <prefix>/db/<时间戳>.db.gz，按 keepLast 保留。
 * - 媒体：镜像 mediaRoot 目录，仅上传目标中尚不存在的文件（增量）。
 */
@Managed
class BackupService(
    private val sql: KSqlClient,
    private val dataSource: DataSource,
) {
    private val log = LoggerFactory.getLogger(BackupService::class.java)
    private val running = AtomicBoolean(false)

    /** 启动时把上次进程中断遗留的 RUNNING 记录标为失败。 */
    @Init
    fun closeInterrupted() {
        sql.createUpdate(BackupHistory::class) {
            set(table.status, "FAILED")
            set(table.finishedAt, Instant.now())
            set(table.message, "备份被中断（应用已重启）")
            where(table.status eq "RUNNING")
        }.execute()
    }

    /** 手动触发前的检查，不满足时抛出可展示的原因。 */
    fun requireReady() {
        check(!running.get()) { "已有备份正在进行，请稍后再试" }
        check(storedConfig().targets.any { it.enabled }) { "未配置已启用的备份目标" }
    }

    private fun storedConfig(): BackupConfig =
        sql.findById(SystemConfig::class, SystemConfigService.CONFIG_ID)?.backupConfig ?: BackupConfig()

    /** 执行一次备份（对所有启用的目标）。返回每个目标的历史记录 id。 */
    fun runBackup(manual: Boolean): List<Long> {
        if (!running.compareAndSet(false, true)) {
            throw IllegalStateException("已有备份正在进行，请稍后再试")
        }
        try {
            val config = sql.findById(SystemConfig::class, SystemConfigService.CONFIG_ID)?.backupConfig
                ?: throw IllegalStateException("系统未初始化")
            val targets = config.targets.filter { it.enabled }
            if (targets.isEmpty()) throw IllegalStateException("未配置可用的备份目标")

            return targets.map { target -> backupToTarget(target, config.includeDatabase, config.includeMedia, config.mediaRoot, config.keepLast, manual) }
        } finally {
            running.set(false)
        }
    }

    private fun backupToTarget(
        target: BackupTarget,
        includeDatabase: Boolean,
        includeMedia: Boolean,
        mediaRoot: String,
        keepLast: Int,
        manual: Boolean,
    ): Long {
        val historyId = createHistory(target.name, manual)
        var files = 0
        var bytes = 0L
        try {
            val s3 = S3Client(target.region, target.endpoint, target.accessKeyId, target.secretAccessKey)
            // 前缀为空时对象直接位于桶根目录
            val base = target.prefix.trim('/').let { if (it.isEmpty()) "" else "$it/" }

            if (includeDatabase) {
                val (uploaded, size) = backupDatabase(s3, target.bucket, base, keepLast)
                files += uploaded
                bytes += size
            }
            if (includeMedia) {
                val media = backupMedia(s3, target.bucket, base, mediaRoot)
                files += media.files
                bytes += media.bytes
                check(media.failed == 0) { "${media.failed} 个媒体文件上传失败，首个错误: ${media.firstError}" }
            }

            finishHistory(historyId, "SUCCESS", "成功上传 $files 个文件，共 ${humanBytes(bytes)}", files, bytes)
            log.info("备份完成 target={} files={} bytes={}", target.name, files, bytes)
        } catch (e: Exception) {
            val msg = e.message ?: e.javaClass.simpleName
            finishHistory(historyId, "FAILED", msg, files, bytes)
            log.error("备份失败 target={}: {}", target.name, msg, e)
        }
        return historyId
    }

    /** 数据库快照 → gzip → 上传，并按 keepLast 清理旧快照。返回 (上传文件数, 字节数)。 */
    private fun backupDatabase(s3: S3Client, bucket: String, base: String, keepLast: Int): Pair<Int, Long> {
        val tmp = Files.createTempFile("xas-backup-", ".db")
        val gz = Files.createTempFile("xas-backup-", ".db.gz")
        try {
            Files.deleteIfExists(tmp)
            // 一致性快照
            dataSource.connection.use { conn ->
                conn.createStatement().use { st ->
                    st.execute("VACUUM INTO '${tmp.toAbsolutePath().toString().replace("'", "''")}'")
                }
            }
            // gzip
            gzipFile(tmp, gz)
            val size = Files.size(gz)
            val snapshotPrefix = "${base}db/xiaomialbumsyncer-"
            val stamp = TS.format(Instant.now())
            val key = "$snapshotPrefix$stamp.db.gz"
            s3.putObject(bucket, key, gz.toFile(), "application/gzip")

            // 保留最近 keepLast 份
            if (keepLast > 0) {
                val dbKeys = s3.listObjects(bucket, snapshotPrefix)
                    .filter { it.endsWith(".db.gz") }
                    .sortedDescending()
                dbKeys.drop(keepLast).forEach { old ->
                    runCatching { s3.deleteObject(bucket, old) }
                        .onFailure { log.warn("清理旧备份失败 key={}: {}", old, it.message) }
                }
            }
            return 1 to size
        } finally {
            Files.deleteIfExists(tmp)
            Files.deleteIfExists(gz)
        }
    }

    /** 增量镜像 mediaRoot 下所有文件（仅上传目标中不存在的），跳过下载中的临时文件。 */
    private fun backupMedia(s3: S3Client, bucket: String, base: String, mediaRoot: String): MediaResult {
        val root = File(mediaRoot).absoluteFile
        check(root.isDirectory) { "媒体目录不存在: $root" }
        val rootPath = root.toPath()
        var files = 0
        var bytes = 0L
        var failed = 0
        var firstError: String? = null
        Files.walk(rootPath).use { stream ->
            stream.filter { it.isRegularFile() && !it.fileName.toString().endsWith(".tmp") }.forEach { path ->
                val rel = rootPath.relativize(path).toString().replace(File.separatorChar, '/')
                if (rel.isBlank()) return@forEach
                val key = "${base}media/$rel"
                try {
                    if (!s3.objectExists(bucket, key)) {
                        s3.putObject(bucket, key, path.toFile(), contentTypeOf(rel))
                        files++
                        bytes += Files.size(path)
                    }
                } catch (e: Exception) {
                    failed++
                    if (firstError == null) firstError = "$rel: ${e.message}"
                    log.warn("上传媒体失败 key={}: {}", key, e.message)
                }
            }
        }
        return MediaResult(files, bytes, failed, firstError)
    }

    private class MediaResult(val files: Int, val bytes: Long, val failed: Int, val firstError: String?)

    // ---- history ----

    private fun createHistory(target: String, manual: Boolean): Long {
        return sql.saveCommand(BackupHistory {
            this.target = target
            startedAt = Instant.now()
            status = "RUNNING"
            this.manual = manual
            filesUploaded = 0
            bytesUploaded = 0
            message = ""
        }, SaveMode.INSERT_ONLY).execute().modifiedEntity.id
    }

    private fun finishHistory(id: Long, status: String, message: String, files: Int, bytes: Long) {
        sql.createUpdate(BackupHistory::class) {
            set(table.status, status)
            set(table.finishedAt, Instant.now())
            set(table.message, message.take(2000))
            set(table.filesUploaded, files)
            set(table.bytesUploaded, bytes)
            where(table.id eq id)
        }.execute()
    }

    /** 读取备份配置，secretAccessKey 以空串返回（不回传密钥给前端）。 */
    fun getMaskedConfig(): BackupConfig {
        val config = storedConfig()
        return config.copy(targets = config.targets.map { it.copy(secretAccessKey = "") })
    }

    /** 更新备份配置：某目标 secretAccessKey 为空时沿用已存储的同名目标密钥。返回更新前的配置。 */
    fun updateConfig(incoming: BackupConfig): BackupConfig {
        val stored = storedConfig()
        val storedSecrets = stored.targets.associate { it.name to it.secretAccessKey }
        val merged = incoming.copy(targets = incoming.targets.map { t ->
            if (t.secretAccessKey.isBlank()) t.copy(secretAccessKey = storedSecrets[t.name] ?: "") else t
        })
        validate(merged)
        saveConfig(merged)
        return stored
    }

    fun saveConfig(config: BackupConfig) {
        sql.createUpdate(SystemConfig::class) {
            set(table.backupConfig, config)
            where(table.id eq SystemConfigService.CONFIG_ID)
        }.execute()
    }

    private fun validate(config: BackupConfig) {
        require(config.targets.map { it.name.trim() }.toSet().size == config.targets.size) { "备份目标名称不能重复" }
        config.targets.forEach {
            require(it.name.isNotBlank()) { "备份目标名称不能为空" }
            if (it.enabled) require(
                it.bucket.isNotBlank() && it.region.isNotBlank() && it.accessKeyId.isNotBlank() && it.secretAccessKey.isNotBlank()
            ) { "目标「${it.name}」的存储桶、区域或密钥未填写" }
        }
        if (config.enabled) {
            require(!config.cron.isNullOrBlank()) { "启用定时备份时必须填写 cron" }
            require(config.targets.any { it.enabled }) { "启用定时备份时至少需要一个已启用的目标" }
        }
        config.timeZone?.takeIf { it.isNotBlank() }?.let { zone ->
            require(runCatching { ZoneId.of(zone) }.isSuccess) { "时区无效: $zone" }
        }
    }

    fun listHistory(limit: Int): List<BackupHistory> {
        return sql.createQuery(BackupHistory::class) {
            orderBy(table.startedAt.desc())
            select(table)
        }.limit(limit).execute()
    }

    // ---- helpers ----

    private fun gzipFile(src: Path, dst: Path) {
        Files.newInputStream(src).use { input ->
            GZIPOutputStream(Files.newOutputStream(dst)).use { gzip ->
                input.copyTo(gzip, 1 shl 16)
            }
        }
    }

    private fun contentTypeOf(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            "heic" -> "image/heic"
            "mp4" -> "video/mp4"
            "mov" -> "video/quicktime"
            else -> "application/octet-stream"
        }
    }

    private fun humanBytes(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return "%.1f KB".format(kb)
        val mb = kb / 1024.0
        if (mb < 1024) return "%.1f MB".format(mb)
        return "%.2f GB".format(mb / 1024.0)
    }

    companion object {
        private val TS: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneOffset.UTC)
    }
}
