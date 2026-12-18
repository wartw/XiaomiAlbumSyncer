import type {Executor} from '../';
import type {
    CloudCleanupInput, 
    CloudCleanupPreview, 
    CloudCleanupResult
} from '../model/static/';

/**
 * 云端清理控制器
 * 
 * 比对本地已下载文件与云端资产，当本地已存在且 SHA-1 一致时删除云端副本（默认移入回收站）。
 * 目前仅支持小米云账号的图片/视频。
 * 
 */
export class CloudCleanupController {
    
    constructor(private executor: Executor) {}
    
    /**
     * 预览指定账号（可选相册）下可清理的数量。
     * 
     * @parameter {CloudCleanupControllerOptions['preview']} options
     * - accountId 云服务账号 ID
     * - albumId   可选，仅统计该相册；不传则统计该账号全部相册
     * 
     */
    readonly preview: (options: CloudCleanupControllerOptions['preview']) => Promise<
        CloudCleanupPreview
    > = async(options) => {
        let _uri = '/api/cloud-cleanup/';
        _uri += encodeURIComponent(options.accountId);
        _uri += '/preview';
        let _separator = _uri.indexOf('?') === -1 ? '?' : '&';
        let _value: any = undefined;
        _value = options.albumId;
        if (_value !== undefined && _value !== null) {
            _uri += _separator
            _uri += 'albumId='
            _uri += encodeURIComponent(_value);
            _separator = '&';
        }
        return (await this.executor({uri: _uri, method: 'GET'})) as Promise<CloudCleanupPreview>;
    }
    
    /**
     * 执行清理：对已下载完成的资产重新校验 SHA-1，一致则删除云端副本。
     * 
     * @parameter {CloudCleanupControllerOptions['execute']} options
     * - accountId 云服务账号 ID
     * - input     清理参数（可选相册、是否彻底删除）
     * 
     */
    readonly execute: (options: CloudCleanupControllerOptions['execute']) => Promise<
        CloudCleanupResult
    > = async(options) => {
        let _uri = '/api/cloud-cleanup/';
        _uri += encodeURIComponent(options.accountId);
        _uri += '/execute';
        return (await this.executor({uri: _uri, method: 'POST', body: options.body})) as Promise<CloudCleanupResult>;
    }
}

export type CloudCleanupControllerOptions = {
    'preview': {
        /**
         * 云服务账号 ID
         */
        readonly accountId: number, 
        /**
         * 可选，仅统计该相册；不传则统计该账号全部相册
         */
        readonly albumId?: number | undefined
    }, 
    'execute': {
        /**
         * 云服务账号 ID
         */
        readonly accountId: number, 
        /**
         * 清理参数（可选相册、是否彻底删除）
         */
        readonly body: CloudCleanupInput
    }
}
