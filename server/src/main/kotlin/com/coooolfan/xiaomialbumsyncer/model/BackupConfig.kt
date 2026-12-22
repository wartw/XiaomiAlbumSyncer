package com.coooolfan.xiaomialbumsyncer.model

import org.babyfish.jimmer.sql.Serialized

/**
 * 备份到 S3 兼容存储（AWS S3 / Cloudflare R2 等）的配置。
 * 作为 JSON 列存储在 system_config 上。
 */
@Serialized
data class BackupConfig(
    /** 是否启用定时备份 */
    val enabled: Boolean = false,
    /** 定时备份 cron 表达式（Solon 调度格式）；为空则不定时，仅支持手动 */
    val cron: String? = null,
    /** cron 时区，如 Asia/Shanghai */
    val timeZone: String? = null,
    /** 是否备份数据库 */
    val includeDatabase: Boolean = true,
    /** 是否备份已下载的媒体文件 */
    val includeMedia: Boolean = false,
    /** 媒体根目录（增量镜像其下所有文件到 S3）；默认 ./download，对应 Docker 的 /app/download */
    val mediaRoot: String = "./download",
    /** 数据库快照保留份数（按时间戳保留最近 N 份，多余的自动清理）；<=0 表示全部保留 */
    val keepLast: Int = 7,
    /** 备份目标列表（AWS S3 / R2 等，均为 S3 兼容） */
    val targets: List<BackupTarget> = emptyList(),
)

/**
 * 单个 S3 兼容备份目标。AWS S3 与 Cloudflare R2 共用：
 * - AWS S3：endpoint 可留空（按 region 推导 https://s3.<region>.amazonaws.com），region 如 ap-northeast-1
 * - R2：endpoint 形如 https://<accountid>.r2.cloudflarestorage.com，region 用 auto
 */
@Serialized
data class BackupTarget(
    /** 目标名称（唯一，用于界面展示与凭证保留匹配） */
    val name: String,
    /** S3 endpoint；留空则按 AWS region 推导 */
    val endpoint: String? = null,
    /** 区域；R2 用 "auto" */
    val region: String = "auto",
    val bucket: String,
    val accessKeyId: String,
    val secretAccessKey: String,
    /** 对象键前缀，如 "xiaomi-album-syncer"（不以 / 开头/结尾） */
    val prefix: String = "xiaomi-album-syncer",
    val enabled: Boolean = true,
)
