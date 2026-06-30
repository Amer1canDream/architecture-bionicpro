CREATE DATABASE IF NOT EXISTS reports;

CREATE TABLE IF NOT EXISTS reports.report_mart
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

-- Watermark: the latest date fully processed by Airflow.
-- The API never serves data beyond this point.
CREATE TABLE IF NOT EXISTS reports.etl_watermark
(
    id             UInt8,
    processed_until Date,
    updated_at     DateTime DEFAULT now()
)
ENGINE = ReplacingMergeTree(updated_at)
ORDER BY (id);

INSERT INTO reports.etl_watermark (id, processed_until) VALUES (1, toDate('1970-01-01'));
