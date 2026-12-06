-- Run by Hibernate after create / create-drop (the test schema). JPA cannot express a partial unique index;
-- production creates it in db/schema/notification-service-prod.sql (Task 74).
CREATE UNIQUE INDEX IF NOT EXISTS uk_push_deliveries_group_device_pending ON push_deliveries (group_id, device_id) WHERE status = 'PENDING';
