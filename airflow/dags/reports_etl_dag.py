"""
Reports ETL.

Extracts CRM client data and prosthesis telemetry from the source database,
aggregates telemetry per user, joins the CRM attributes and loads the result into
the ClickHouse report mart. Then it advances the watermark so the API only ever
serves periods that are fully processed.

Schedule: daily. Only days strictly before the current run date are treated as
complete, so we never publish a partially collected day.
"""
from datetime import datetime, timedelta

import clickhouse_connect
import psycopg2
from airflow import DAG
from airflow.operators.python import PythonOperator

PG = dict(host="postgres-source", port=5432, dbname="sources",
          user="sources", password="sources")
CH = dict(host="clickhouse", port=8123, username="default", password="")

DEFAULT_ARGS = {
    "owner": "bionicpro",
    "retries": 1,
    "retry_delay": timedelta(minutes=2),
}


def _pg_conn():
    return psycopg2.connect(**PG)


def _ch_client():
    return clickhouse_connect.get_client(**CH)


def extract_and_load(**context):
    # complete days only: everything before today's run date
    run_date = context["data_interval_end"].date()
    cutoff = run_date  # load rows with event_date < cutoff

    conn = _pg_conn()
    cur = conn.cursor()
    # aggregate telemetry per user per day. CRM attributes are NOT joined here anymore,
    # they arrive into ClickHouse via Debezium CDC and are merged by the MaterializedView.
    cur.execute(
        """
        SELECT t.user_id,
               t.event_date,
               SUM(t.steps)          AS steps,
               SUM(t.active_minutes) AS active_minutes,
               AVG(t.battery_avg)    AS battery_avg,
               SUM(t.errors_count)   AS errors_count
        FROM telemetry t
        WHERE t.event_date < %s
        GROUP BY t.user_id, t.event_date
        ORDER BY t.user_id, t.event_date
        """,
        (cutoff,),
    )
    rows = cur.fetchall()
    cur.close()
    conn.close()

    if not rows:
        return

    data = [
        [r[0], r[1], int(r[2] or 0), int(r[3] or 0), float(r[4] or 0), int(r[5] or 0)]
        for r in rows
    ]
    columns = ["user_id", "event_date", "steps", "active_minutes",
               "battery_avg", "errors_count"]

    ch = _ch_client()
    # insert into telemetry_daily; the report_mv then enriches with CRM and writes the mart
    ch.insert("reports.telemetry_daily", data, column_names=columns)

    # advance watermark to the last fully processed day
    max_date = max(r[1] for r in rows)
    ch.command(
        f"INSERT INTO reports.etl_watermark (id, processed_until) "
        f"VALUES (1, toDate('{max_date.isoformat()}'))"
    )


with DAG(
    dag_id="reports_etl",
    description="CRM + telemetry into ClickHouse report mart",
    default_args=DEFAULT_ARGS,
    start_date=datetime(2024, 1, 1),
    schedule="@daily",
    catchup=False,
    tags=["bionicpro", "reports", "etl"],
) as dag:

    etl = PythonOperator(
        task_id="extract_transform_load",
        python_callable=extract_and_load,
    )
