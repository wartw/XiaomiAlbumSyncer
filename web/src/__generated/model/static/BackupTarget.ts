/**
 * 单个 S3 兼容备份目标（AWS S3 / Cloudflare R2 等）
 *
 */
export interface BackupTarget {
    readonly name: string;
    readonly endpoint?: string | undefined;
    readonly region: string;
    readonly bucket: string;
    readonly accessKeyId: string;
    /** 回传时为空串；保存时留空则沿用已存储密钥 */
    readonly secretAccessKey: string;
    readonly prefix: string;
    readonly enabled: boolean;
}
