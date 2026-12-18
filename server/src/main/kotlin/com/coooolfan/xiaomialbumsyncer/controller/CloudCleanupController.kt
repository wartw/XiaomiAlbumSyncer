package com.coooolfan.xiaomialbumsyncer.controller

import cn.dev33.satoken.annotation.SaCheckLogin
import com.coooolfan.xiaomialbumsyncer.service.CloudCleanupPreview
import com.coooolfan.xiaomialbumsyncer.service.CloudCleanupResult
import com.coooolfan.xiaomialbumsyncer.service.CloudCleanupService
import org.babyfish.jimmer.client.meta.Api
import org.noear.solon.annotation.Body
import org.noear.solon.annotation.Controller
import org.noear.solon.annotation.Managed
import org.noear.solon.annotation.Mapping
import org.noear.solon.annotation.Param
import org.noear.solon.annotation.Path
import org.noear.solon.core.handle.MethodType

/**
 * 云端清理控制器
 *
 * 比对本地已下载文件与云端资产，当本地已存在且 SHA-1 一致时删除云端副本（默认移入回收站）。
 * 目前仅支持小米云账号的图片/视频。
 */
@Api
@Managed
@Mapping("/api/cloud-cleanup")
@Controller
@SaCheckLogin
class CloudCleanupController(private val service: CloudCleanupService) {

    /**
     * 预览指定账号（可选相册）下可清理的数量。
     *
     * @param accountId 云服务账号 ID
     * @param albumId   可选，仅统计该相册；不传则统计该账号全部相册
     * @api GET /api/cloud-cleanup/{accountId}/preview
     */
    @Api
    @Mapping("/{accountId}/preview", method = [MethodType.GET])
    fun preview(@Path accountId: Long, @Param(required = false) albumId: Long?): CloudCleanupPreview {
        return service.preview(accountId, albumId)
    }

    /**
     * 执行清理：对已下载完成的资产重新校验 SHA-1，一致则删除云端副本。
     *
     * @param accountId 云服务账号 ID
     * @param input     清理参数（可选相册、是否彻底删除）
     * @api POST /api/cloud-cleanup/{accountId}/execute
     */
    @Api
    @Mapping("/{accountId}/execute", method = [MethodType.POST])
    fun execute(@Path accountId: Long, @Body input: CloudCleanupInput): CloudCleanupResult {
        return service.cleanup(accountId, input.albumId, input.permanent)
    }
}

/** 云端清理请求参数 */
data class CloudCleanupInput(
    /** 可选：仅清理该相册；不传则清理该账号全部相册 */
    val albumId: Long? = null,
    /** true 彻底删除，false（默认）移入回收站 */
    val permanent: Boolean = false,
)
