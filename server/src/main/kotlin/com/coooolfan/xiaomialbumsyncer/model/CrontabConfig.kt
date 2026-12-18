package com.coooolfan.xiaomialbumsyncer.model

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import org.babyfish.jimmer.sql.Serialized

@Serialized
@JsonIgnoreProperties(ignoreUnknown = true)
data class CrontabConfig(

    // cron 表达式
    // eg: "0 0 * * * ?" 每天午夜
    val expression: String,

    val timeZone: String,

    val targetPath: String,

    val downloadImages: Boolean,

    val downloadVideos: Boolean,

    val rewriteExifTime: Boolean,

    val rewriteExifTimeZone: String?,

    val skipExistingFile: Boolean = true,

    val rewriteFileSystemTime: Boolean = false,

    val checkSha1: Boolean = false,

    val fetchFromDbSize: Int = 2,

    val downloaders: Int = 8,

    val verifiers: Int = 2,

    val exifProcessors: Int = 2,

    val fileTimeWorkers: Int = 2,

    val downloadAudios: Boolean = true,

    val notify: Boolean = true,

    // 下载完成后，删除本地已存在（且 SHA-1 一致）的云端副本。默认关闭。
    // 仅支持小米云账号的图片/视频；录音不受影响。
    val deleteCloudAfterDownload: Boolean = false,

    // 删除云端时是否彻底删除。false（默认）移入云相册回收站，30 天内可恢复。
    val deleteCloudPermanent: Boolean = false,
)
