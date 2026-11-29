ALTER TABLE child_profiles
    ADD COLUMN allergen_updated_at TIMESTAMPTZ;

ALTER TABLE child_profiles
    ADD CONSTRAINT ck_child_profiles_allergen_updated_at CHECK (
        profile_kind = 'SELF' OR allergen_updated_at IS NULL
    );
