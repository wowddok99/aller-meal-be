ALTER TABLE child_profiles
    ADD COLUMN profile_kind VARCHAR(10) NOT NULL DEFAULT 'CHILD',
    ADD COLUMN allergen_status VARCHAR(10) NOT NULL DEFAULT 'NONE',
    ADD COLUMN context_version BIGINT NOT NULL DEFAULT 0;

ALTER TABLE child_profiles
    ALTER COLUMN name DROP NOT NULL,
    ALTER COLUMN grade DROP NOT NULL,
    ALTER COLUMN class_number DROP NOT NULL;

ALTER TABLE child_profiles
    ADD CONSTRAINT ck_child_profiles_kind_fields CHECK (
        (profile_kind = 'CHILD' AND name IS NOT NULL AND btrim(name) <> ''
            AND grade BETWEEN 1 AND 12 AND class_number BETWEEN 1 AND 99
            AND allergen_status = 'NONE')
        OR (profile_kind = 'SELF' AND name IS NULL AND grade IS NULL AND class_number IS NULL
            AND allergen_status IN ('UNSET', 'NONE', 'SET'))
    ),
    ADD CONSTRAINT ck_child_profiles_context_version CHECK (context_version >= 0);

CREATE UNIQUE INDEX ux_child_profiles_one_self_per_user
    ON child_profiles (user_id) WHERE profile_kind = 'SELF';

ALTER TABLE notification_targets
    ADD COLUMN context_version BIGINT NOT NULL DEFAULT 0
        CONSTRAINT ck_notification_targets_context_version CHECK (context_version >= 0);
