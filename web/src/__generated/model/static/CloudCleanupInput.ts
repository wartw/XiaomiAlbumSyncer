export interface CloudCleanupInput {
    /**
     * 可选：仅清理该相册；不传则清理该账号全部相册
     */
    readonly albumId?: number | undefined;
    /**
     * true 彻底删除，false（默认）移入回收站
     */
    readonly permanent: boolean;
}
