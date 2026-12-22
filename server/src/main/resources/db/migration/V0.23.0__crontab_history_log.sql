-- 任务执行日志：记录单次执行过程中的关键事件与错误
CREATE TABLE crontab_history_log
(
    id                  INTEGER  NOT NULL PRIMARY KEY AUTOINCREMENT,
    crontab_history_id  INTEGER  NOT NULL REFERENCES crontab_history (id) ON DELETE CASCADE,
    created_at          INTEGER  NOT NULL,
    level               TEXT     NOT NULL,
    message             TEXT     NOT NULL
);

CREATE INDEX idx_crontab_history_log_history ON crontab_history_log (crontab_history_id, id);
