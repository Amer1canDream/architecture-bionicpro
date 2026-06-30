CREATE DATABASE IF NOT EXISTS reports;

CREATE TABLE IF NOT EXISTS reports.telemetry_daily
(
    user_id        String,
    event_date     Date,
    steps          UInt32,
    active_minutes UInt32,
    battery_avg    Float32,
    errors_count   UInt32,
    loaded_at      DateTime DEFAULT now()
)
ENGINE = ReplacingMergeTree(loaded_at)
ORDER BY (user_id, event_date);

CREATE TABLE IF NOT EXISTS reports.crm_kafka
(
    user_id          String,
    full_name        String,
    city             String,
    prosthesis_model String
)
ENGINE = Kafka
SETTINGS
    kafka_broker_list = 'kafka:9092',
    kafka_topic_list = 'dbserver1.public.crm_clients',
    kafka_group_name = 'clickhouse_crm',
    kafka_format = 'JSONEachRow',
    kafka_num_consumers = 1,
    kafka_skip_broken_messages = 100,
    input_format_skip_unknown_fields = 1;

CREATE TABLE IF NOT EXISTS reports.crm_clients_cdc
(
    user_id          String,
    full_name        String,
    city             String,
    prosthesis_model String,
    ingested_at      DateTime DEFAULT now()
)
ENGINE = ReplacingMergeTree(ingested_at)
ORDER BY (user_id);

CREATE MATERIALIZED VIEW IF NOT EXISTS reports.crm_cdc_mv
TO reports.crm_clients_cdc AS
SELECT user_id, full_name, city, prosthesis_model, now() AS ingested_at
FROM reports.crm_kafka;

CREATE TABLE IF NOT EXISTS reports.report_mart_v2
(
    user_id          String,
    event_date       Date,
    full_name        String,
    city             String,
    prosthesis_model String,
    steps            UInt32,
    active_minutes   UInt32,
    battery_avg      Float32,
    errors_count     UInt32,
    loaded_at        DateTime DEFAULT now()
)
ENGINE = ReplacingMergeTree(loaded_at)
ORDER BY (user_id, event_date);

CREATE MATERIALIZED VIEW IF NOT EXISTS reports.report_mv
TO reports.report_mart_v2 AS
SELECT
    t.user_id           AS user_id,
    t.event_date        AS event_date,
    crm.full_name       AS full_name,
    crm.city            AS city,
    crm.prosthesis_model AS prosthesis_model,
    t.steps             AS steps,
    t.active_minutes    AS active_minutes,
    t.battery_avg       AS battery_avg,
    t.errors_count      AS errors_count
FROM reports.telemetry_daily AS t
LEFT JOIN
(
    SELECT
        user_id,
        argMax(full_name, ingested_at)        AS full_name,
        argMax(city, ingested_at)             AS city,
        argMax(prosthesis_model, ingested_at) AS prosthesis_model
    FROM reports.crm_clients_cdc
    GROUP BY user_id
) AS crm USING (user_id);
