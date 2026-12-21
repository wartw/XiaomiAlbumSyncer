package com.coooolfan.xiaomialbumsyncer.pipeline

import com.coooolfan.xiaomialbumsyncer.service.CrontabService
import org.slf4j.Logger

/**
 * 单次执行的任务日志记录器：把关键事件同时写入 SLF4J（主机日志）与数据库
 * （crontab_history_log），供 Web 界面「任务日志」页面查看。
 *
 * 持久化失败不影响任务执行，仅记录一条告警。
 */
class RunLogger(
    private val crontabService: CrontabService,
    private val historyId: Long,
    private val slf4j: Logger,
) {
    fun info(message: String) {
        slf4j.info(message)
        persist("INFO", message)
    }

    fun warn(message: String) {
        slf4j.warn(message)
        persist("WARN", message)
    }

    fun error(message: String, cause: Throwable? = null) {
        if (cause != null) slf4j.error(message, cause) else slf4j.error(message)
        val detail = cause?.let { ": ${it.message ?: it.javaClass.simpleName}" } ?: ""
        persist("ERROR", message + detail)
    }

    private fun persist(level: String, message: String) {
        try {
            crontabService.appendRunLog(historyId, level, message)
        } catch (e: Exception) {
            slf4j.warn("写入任务日志失败: {}", e.message)
        }
    }
}
