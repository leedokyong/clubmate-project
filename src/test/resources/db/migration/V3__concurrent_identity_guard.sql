-- A stable row serializes external identity creation and linking across application instances.
CREATE TABLE operation_locks (
 lock_key VARCHAR(64) PRIMARY KEY
);
INSERT INTO operation_locks(lock_key) VALUES('SOCIAL_LOGIN');
INSERT INTO operation_locks(lock_key) VALUES('ADMIN_BOOTSTRAP');
INSERT INTO operation_locks(lock_key) VALUES('DEMO_SEED');
CREATE UNIQUE INDEX ux_social_user_provider ON social_accounts(user_id,provider);
