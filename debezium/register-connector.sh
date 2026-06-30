#!/bin/sh
# Registers the Debezium Postgres connector that captures changes from the CRM table
# public.crm_clients and streams them into the Kafka topic dbserver1.public.crm_clients.
# Run after kafka-connect is up: sh debezium/register-connector.sh
set -e
CONNECT_URL="${CONNECT_URL:-http://localhost:8083}"
echo "waiting for kafka-connect at $CONNECT_URL ..."
until curl -s -o /dev/null "$CONNECT_URL/connectors"; do sleep 3; done
curl -s -X POST -H "Content-Type: application/json" \
  --data @"$(dirname "$0")/crm-connector.json" \
  "$CONNECT_URL/connectors" | tee /dev/stderr
echo
echo "connector registered"
