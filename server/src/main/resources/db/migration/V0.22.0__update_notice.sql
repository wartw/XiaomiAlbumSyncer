-- 版本更新提示：记录用户已忽略提示的版本号
ALTER TABLE system_config
    ADD COLUMN update_notice_dismissed_version TEXT NOT NULL DEFAULT '';
