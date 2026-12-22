/**
 * 任务日志页面的一次执行记录汇总
 *
 */
export interface CrontabRunSummary {
    readonly historyId: number;
    readonly crontabId: number;
    readonly crontabName: string;
    readonly startTime: string;
    readonly endTime?: string | undefined;
    readonly running: boolean;
    readonly hasError: boolean;
    readonly detailsCount: number;
}
