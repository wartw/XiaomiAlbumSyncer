-- S3/R2 备份：system_config 增加备份配置列 + 备份历史表

ALTER TABLE system_config
    ADD COLUMN backup_config TEXT NOT NULL DEFAULT '{"enabled":false,"cron":null,"timeZone":null,"includeDatabase":true,"includeMedia":false,"mediaRoot":"./download","keepLast":7,"targets":[]}';

CREATE TABLE backup_history
(
    id              INTEGER  NOT NULL PRIMARY KEY AUTOINCREMENT,
    target          TEXT     NOT NULL,
    started_at      INTEGER  NOT NULL,
    finished_at     INTEGER,
    status          TEXT     NOT NULL,
    manual          INTEGER  NOT NULL DEFAULT 0,
    files_uploaded  INTEGER  NOT NULL DEFAULT 0,
    bytes_uploaded  INTEGER  NOT NULL DEFAULT 0,
    message         TEXT     NOT NULL DEFAULT ''
);

CREATE INDEX idx_backup_history_started ON backup_history (started_at);
