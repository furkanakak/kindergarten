-- Onaylanan rol ve yetki modeli.
--
-- Öğretmen temel roldür ve bütün sınıfları görür; müdür = öğretmen + yalnız müdüre ait işler.
-- Personele verilen izinler artık yalnızca iki pakettir: FEES (muhasebe) ve TRANSPORT (servis).
-- Kayıt bilgisi, kurum geneli paylaşım, yemek listesi, raporlar rolden hesaplanır; personel yönetimi ve
-- kurum ayarları yalnızca müdürdedir. Eski tek tek verilmiş izinler bu yüzden silinir (rolden gelir ya da müdürdedir).
DELETE FROM user_permissions WHERE permission NOT IN ('FEES', 'TRANSPORT');

-- Servis rotaları: servis görevlisi yalnızca kendi rotasındaki çocukları görür.
CREATE TABLE transport_routes (
    id          UUID PRIMARY KEY,
    org_id      UUID        NOT NULL REFERENCES organizations (id) ON DELETE CASCADE,
    name        TEXT        NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL
);
CREATE INDEX transport_routes_org_idx ON transport_routes (org_id);

CREATE TABLE route_drivers (
    route_id  UUID NOT NULL REFERENCES transport_routes (id) ON DELETE CASCADE,
    user_id   UUID NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    PRIMARY KEY (route_id, user_id)
);
CREATE INDEX route_drivers_user_idx ON route_drivers (user_id);

CREATE TABLE route_stops (
    route_id        UUID    NOT NULL REFERENCES transport_routes (id) ON DELETE CASCADE,
    participant_id  UUID    NOT NULL REFERENCES participants (id) ON DELETE CASCADE,
    position        INT     NOT NULL,
    stop_name       TEXT,
    PRIMARY KEY (route_id, participant_id)
);
CREATE INDEX route_stops_participant_idx ON route_stops (participant_id);

-- Eskiden servis görevlisi sınıfa atanırdı. Her görevli için atandığı sınıfların aktif çocuklarından bir rota açılır;
-- sınıf ataması artık yalnızca öğretmen içindir.
CREATE TEMPORARY TABLE driver_routes ON COMMIT DROP AS
    SELECT u.id AS user_id, u.org_id, u.display_name, gen_random_uuid() AS route_id
    FROM users u
    WHERE u.role = 'DRIVER' AND EXISTS (SELECT 1 FROM staff_groups sg WHERE sg.user_id = u.id);

INSERT INTO transport_routes (id, org_id, name, created_at)
    SELECT route_id, org_id, display_name || ' rotası', now() FROM driver_routes;
INSERT INTO route_drivers (route_id, user_id) SELECT route_id, user_id FROM driver_routes;
INSERT INTO route_stops (route_id, participant_id, position)
    SELECT d.route_id, p.id, (row_number() OVER (PARTITION BY d.route_id ORDER BY p.first_name, p.last_name) - 1)::int
    FROM driver_routes d
    JOIN staff_groups sg ON sg.user_id = d.user_id
    JOIN participants p ON p.group_id = sg.group_id AND p.active;
DELETE FROM staff_groups sg USING users u WHERE u.id = sg.user_id AND u.role <> 'TEACHER';
