ALTER TABLE notification_targets DROP CONSTRAINT ux_notification_targets_child_date;

ALTER TABLE notification_targets
    ADD CONSTRAINT ux_notification_targets_context_time
    UNIQUE (child_id, notification_date, context_version, notification_time);
