package com.coooolfan.xiaomialbumsyncer.model

import org.babyfish.jimmer.sql.Entity
import org.babyfish.jimmer.sql.GeneratedValue
import org.babyfish.jimmer.sql.GenerationType
import org.babyfish.jimmer.sql.Id

@Entity
interface SystemConfig {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long

    val password: String

    val exifToolPath: String

    val assetsDateMapTimeZone: String

    val notifyConfig: NotifyConfig

    val starNoticeDismissed: Boolean

    /** 已忽略更新提示的版本号；与检测到的最新版本相同则不再提示该版本。空表示从未忽略。 */
    val updateNoticeDismissedVersion: String

    /** S3/R2 备份配置 */
    val backupConfig: BackupConfig
}
