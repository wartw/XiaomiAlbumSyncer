package com.coooolfan.xiaomialbumsyncer.controller

import cn.dev33.satoken.annotation.SaCheckLogin
import com.coooolfan.xiaomialbumsyncer.config.TaskScheduler
import com.coooolfan.xiaomialbumsyncer.model.BackupConfig
import com.coooolfan.xiaomialbumsyncer.model.BackupHistory
import com.coooolfan.xiaomialbumsyncer.model.by
import com.coooolfan.xiaomialbumsyncer.service.BackupService
import org.babyfish.jimmer.client.FetchBy
import org.babyfish.jimmer.client.meta.Api
import org.babyfish.jimmer.sql.kt.fetcher.newFetcher
import org.noear.solon.annotation.Body
import org.noear.solon.annotation.Controller
import org.noear.solon.annotation.Mapping
import org.noear.solon.annotation.Param
import org.noear.solon.core.handle.MethodType
import org.slf4j.LoggerFactory
import java.util.concurrent.Executor

/**
 * S3/R2 备份控制器：读取/更新备份配置、手动触发备份、查看备份历史。
 * 均需登录认证。
 */
@Api
@Controller
@Mapping("/api/backup")
class BackupController(
    private val backupService: BackupService,
    private val taskScheduler: TaskScheduler,
    private val thread: Executor
) {

    private val log = LoggerFactory.getLogger(BackupController::class.java)

    /** 读取备份配置（密钥不回传，secretAccessKey 为空串） */
    @Api
    @Mapping("/config", method = [MethodType.GET])
    @SaCheckLogin
    fun getConfig(): BackupConfig = backupService.getMaskedConfig()

    /** 更新备份配置并重新注册定时任务（目标 secretAccessKey 留空则沿用已存储密钥） */
    @Api
    @Mapping("/config", method = [MethodType.PUT])
    @SaCheckLogin
    fun updateConfig(@Body config: BackupConfig) {
        val previous = backupService.updateConfig(config)
        taskScheduler.initJobs()
        if (config.enabled && !taskScheduler.backupScheduled) {
            backupService.saveConfig(previous)
            taskScheduler.initJobs()
            throw IllegalArgumentException("cron 表达式无效: ${config.cron}")
        }
    }

    /** 手动触发一次备份（异步执行，立即返回） */
    @Api
    @Mapping("/run", method = [MethodType.POST])
    @SaCheckLogin
    fun run() {
        backupService.requireReady()
        thread.execute {
            runCatching { backupService.runBackup(manual = true) }
                .onFailure { log.error("手动备份失败: {}", it.message, it) }
        }
    }

    /** 最近的备份历史 */
    @Api
    @Mapping("/history", method = [MethodType.GET])
    @SaCheckLogin
    fun history(@Param(required = false) limit: Int?): List<@FetchBy("BACKUP_HISTORY_FETCHER") BackupHistory> {
        return backupService.listHistory((limit ?: 50).coerceIn(1, 500))
    }

    companion object {
        val BACKUP_HISTORY_FETCHER = newFetcher(BackupHistory::class).by {
            allScalarFields()
        }
    }
}
