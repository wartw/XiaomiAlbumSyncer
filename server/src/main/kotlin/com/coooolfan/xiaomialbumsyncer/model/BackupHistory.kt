package com.coooolfan.xiaomialbumsyncer.model

import org.babyfish.jimmer.sql.Entity
import org.babyfish.jimmer.sql.GeneratedValue
import org.babyfish.jimmer.sql.GenerationType
import org.babyfish.jimmer.sql.Id
import java.time.Instant

/**
 * 一次备份运行的记录，供界面查看备份是否成功、上传了多少、失败原因。
 */
@Entity
interface BackupHistory {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long

    /** 备份目标名称 */
    val target: String

    val startedAt: Instant

    val finishedAt: Instant?

    /** RUNNING / SUCCESS / FAILED */
    val status: String

    /** 是否手动触发 */
    val manual: Boolean

    val filesUploaded: Int

    val bytesUploaded: Long

    /** 失败原因或摘要信息 */
    val message: String
}
