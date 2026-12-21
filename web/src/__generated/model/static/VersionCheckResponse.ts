/**
 * 版本检查响应数据类
 *
 */
export interface VersionCheckResponse {
    /**
     * 当前运行版本号
     */
    readonly current: string;
    /**
     * 最新正式发行版本号（获取失败时为空）
     */
    readonly latest: string;
    /**
     * 是否有更新可用
     */
    readonly updateAvailable: boolean;
    /**
     * 用户是否已忽略对该最新版本的提示
     */
    readonly noticeDismissed: boolean;
    /**
     * 最新发行版页面链接
     */
    readonly releaseUrl: string;
    /**
     * 最新发行版发布时间（ISO-8601，可能为空）
     */
    readonly publishedAt?: string | undefined;
}
