-- The original schema restricted users.role to Admin/User. Keep the database
-- validation, while explicitly allowing the distinct platform-operator role.
ALTER TABLE users
    DROP CONSTRAINT IF EXISTS users_role_check;

ALTER TABLE users
    ADD CONSTRAINT users_role_check
        CHECK (role IN ('Admin', 'User', 'PlatformAdmin'));
