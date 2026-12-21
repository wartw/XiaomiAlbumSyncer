package com.coooolfan.xiaomialbumsyncer.model

import org.babyfish.jimmer.sql.*
import java.time.Instant

/**
 * 任务执行日志：记录单次执行（CrontabHistory）过程中的关键事件与错误，
 * 供 Web 界面查看，无需进入主机翻看日志文件。
 */
@Entity
interface CrontabHistoryLog {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long

    @OnDissociate(DissociateAction.DELETE)
    @ManyToOne
    val crontabHistory: CrontabHistory

    val createdAt: Instant

    /** 日志级别：INFO / WARN / ERROR */
    val level: String

    val message: String
}
