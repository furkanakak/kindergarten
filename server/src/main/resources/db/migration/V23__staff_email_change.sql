-- Müdürün personel e-postasını değiştirmesi de personel yetki kaydına yazılır (eski → yeni adres maskeli).
ALTER TABLE staff_access_log DROP CONSTRAINT staff_access_log_action_check;
ALTER TABLE staff_access_log ADD CONSTRAINT staff_access_log_action_check CHECK (action IN
    ('CREATED', 'ROLE_CHANGED', 'PERMISSION_GRANTED', 'PERMISSION_REVOKED', 'MODULE_GRANTED', 'MODULE_REVOKED',
     'DEACTIVATED', 'REACTIVATED', 'EMAIL_CHANGED'));
