-- 已删除云端副本的资产记录
CREATE TABLE asset_cloud_deletion
(
    id         INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT,
    asset_id   INTEGER NOT NULL UNIQUE REFERENCES asset (id) ON DELETE CASCADE,
    deleted_at INTEGER NOT NULL
);
