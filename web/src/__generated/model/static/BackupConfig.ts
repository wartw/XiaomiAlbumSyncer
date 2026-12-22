import type {BackupTarget} from './BackupTarget';

/**
 * S3/R2 备份配置
 *
 */
export interface BackupConfig {
    readonly enabled: boolean;
    readonly cron?: string | undefined;
    readonly timeZone?: string | undefined;
    readonly includeDatabase: boolean;
    readonly includeMedia: boolean;
    readonly mediaRoot: string;
    readonly keepLast: number;
    readonly targets: ReadonlyArray<BackupTarget>;
}
