ALTER TABLE child_profiles DROP CONSTRAINT ck_child_profiles_kind_fields;

UPDATE child_profiles AS profile
SET allergen_status = CASE
    WHEN EXISTS (SELECT 1 FROM child_profile_allergens AS allergen WHERE allergen.child_id = profile.child_id)
    THEN 'SET'
    ELSE 'UNSET'
END
WHERE profile.profile_kind = 'CHILD';

ALTER TABLE child_profiles
    ALTER COLUMN allergen_status SET DEFAULT 'UNSET',
    ADD CONSTRAINT ck_child_profiles_kind_fields CHECK (
        allergen_status IN ('UNSET', 'NONE', 'SET')
        AND (
            (profile_kind = 'CHILD' AND name IS NOT NULL AND btrim(name) <> ''
                AND grade BETWEEN 1 AND 12 AND class_number BETWEEN 1 AND 99)
            OR (profile_kind = 'SELF' AND name IS NULL AND grade IS NULL AND class_number IS NULL)
        )
    );
