package com.coooolfan.xiaomialbumsyncer.model

import org.babyfish.jimmer.sql.*
import java.time.Instant

/** 已成功删除云端副本的资产；云端清理据此跳过，避免每轮重复校验与重复请求删除。 */
@Entity
interface AssetCloudDeletion {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long

    @OnDissociate(DissociateAction.DELETE)
    @ManyToOne
    val asset: Asset

    val deletedAt: Instant
}
