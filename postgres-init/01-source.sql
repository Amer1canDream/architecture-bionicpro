-- Source database. In production CRM lives in Oracle and telemetry in the main app DB.
-- For a runnable stand we keep both as tables in one Postgres instance.

CREATE TABLE IF NOT EXISTS crm_clients (
    user_id     VARCHAR(64) PRIMARY KEY,   -- matches Keycloak preferred_username
    full_name   VARCHAR(255),
    city        VARCHAR(128),
    prosthesis_model VARCHAR(128),
    contract_since DATE
);

CREATE TABLE IF NOT EXISTS telemetry (
    id          BIGSERIAL PRIMARY KEY,
    user_id     VARCHAR(64) NOT NULL,
    event_date  DATE NOT NULL,
    steps       INT,
    active_minutes INT,
    battery_avg  NUMERIC(5,2),
    errors_count INT
);

CREATE INDEX IF NOT EXISTS idx_telemetry_user_date ON telemetry(user_id, event_date);

-- seed CRM
INSERT INTO crm_clients (user_id, full_name, city, prosthesis_model, contract_since) VALUES
 ('k.ivanov', 'Kirill Ivanov', 'Belgrade', 'BionicArm X2', DATE '2024-02-01'),
 ('m.petrova', 'Maria Petrova', 'Novi Sad', 'BionicLeg L1', DATE '2024-05-10')
ON CONFLICT (user_id) DO NOTHING;

-- seed telemetry for the last few days
INSERT INTO telemetry (user_id, event_date, steps, active_minutes, battery_avg, errors_count)
SELECT u.user_id,
       d::date,
       (random()*8000 + 1000)::int,
       (random()*120 + 20)::int,
       (random()*40 + 55)::numeric(5,2),
       (random()*3)::int
FROM (VALUES ('k.ivanov'), ('m.petrova')) AS u(user_id)
CROSS JOIN generate_series(CURRENT_DATE - INTERVAL '10 day', CURRENT_DATE - INTERVAL '1 day', INTERVAL '1 day') AS d
ON CONFLICT DO NOTHING;
