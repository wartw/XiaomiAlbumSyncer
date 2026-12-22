import type {Executor} from '../';
import type {BackupHistoryDto} from '../model/dto/';
import type {BackupConfig} from '../model/static/';

/**
 * S3/R2 备份控制器
 */
export class BackupController {

    constructor(private executor: Executor) {}

    readonly getConfig: () => Promise<
        BackupConfig
    > = async() => {
        let _uri = '/api/backup/config';
        return (await this.executor({uri: _uri, method: 'GET'})) as Promise<BackupConfig>;
    }

    readonly updateConfig: (options: BackupControllerOptions['updateConfig']) => Promise<
        void
    > = async(options) => {
        let _uri = '/api/backup/config';
        return (await this.executor({uri: _uri, method: 'PUT', body: options.body})) as Promise<void>;
    }

    readonly run: () => Promise<
        void
    > = async() => {
        let _uri = '/api/backup/run';
        return (await this.executor({uri: _uri, method: 'POST'})) as Promise<void>;
    }

    readonly history: (options: BackupControllerOptions['history']) => Promise<
        ReadonlyArray<BackupHistoryDto['BackupController/BACKUP_HISTORY_FETCHER']>
    > = async(options) => {
        let _uri = '/api/backup/history';
        const _value = options.limit;
        if (_value !== undefined && _value !== null) {
            _uri += '?limit=';
            _uri += encodeURIComponent(_value);
        }
        return (await this.executor({uri: _uri, method: 'GET'})) as Promise<ReadonlyArray<BackupHistoryDto['BackupController/BACKUP_HISTORY_FETCHER']>>;
    }
}

export type BackupControllerOptions = {
    'getConfig': {},
    'updateConfig': {
        readonly body: BackupConfig
    },
    'run': {},
    'history': {
        readonly limit?: number | undefined
    }
}
