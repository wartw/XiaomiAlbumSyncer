export interface CloudCleanupResult {
    readonly deleted: number;
    readonly failed: number;
    readonly skipped: number;
    readonly permanent: boolean;
}
