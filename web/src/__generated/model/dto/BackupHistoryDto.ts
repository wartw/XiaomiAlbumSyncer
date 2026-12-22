export type BackupHistoryDto = {
    'BackupController/BACKUP_HISTORY_FETCHER': {
        readonly id: number;
        readonly target: string;
        readonly startedAt: string;
        readonly finishedAt?: string | undefined;
        readonly status: string;
        readonly manual: boolean;
        readonly filesUploaded: number;
        readonly bytesUploaded: number;
        readonly message: string;
    }
}
