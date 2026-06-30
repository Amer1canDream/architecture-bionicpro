package com.bionicpro.reports;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads the prepared report straight from the OLAP mart. No heavy computation at request time,
 * the mart is already aggregated by Airflow. The service never returns data past the watermark.
 */
@Service
public class ReportService {

    private final ClickHouseClient ch;

    public ReportService(ClickHouseClient ch) {
        this.ch = ch;
    }

    /** Latest day fully processed by the ETL. */
    public LocalDate watermark() {
        List<JsonNode> rows = ch.query(
                "SELECT max(processed_until) AS w FROM reports.etl_watermark");
        if (rows.isEmpty() || rows.get(0).path("w").isNull()) {
            return LocalDate.of(1970, 1, 1);
        }
        return LocalDate.parse(rows.get(0).path("w").asText());
    }

    /**
     * Build the report for one user, capped at the watermark so we never serve
     * a period that Airflow has not processed yet.
     */
    public Map<String, Object> report(String userId, LocalDate from, LocalDate to) {
        LocalDate wm = watermark();
        LocalDate effectiveTo = to.isAfter(wm) ? wm : to;

        Map<String, Object> result = new HashMap<>();
        result.put("userId", userId);
        result.put("requestedFrom", from.toString());
        result.put("requestedTo", to.toString());
        result.put("processedUntil", wm.toString());
        result.put("truncatedToProcessed", to.isAfter(wm));

        if (from.isAfter(effectiveTo)) {
            // entire requested window is beyond what ETL has processed
            result.put("items", List.of());
            result.put("note", "Requested period is not processed by ETL yet");
            return result;
        }

        String safeUser = userId.replace("'", "");
        String sql = String.format(
                "SELECT user_id, event_date, full_name, city, prosthesis_model, " +
                "steps, active_minutes, battery_avg, errors_count " +
                "FROM reports.report_mart_v2 FINAL " +
                "WHERE user_id = '%s' AND event_date >= '%s' AND event_date <= '%s' " +
                "ORDER BY event_date",
                safeUser, from, effectiveTo);

        List<JsonNode> rows = ch.query(sql);
        List<Map<String, Object>> items = new ArrayList<>();
        long totalSteps = 0;
        long totalActive = 0;
        for (JsonNode r : rows) {
            Map<String, Object> item = new HashMap<>();
            item.put("date", r.path("event_date").asText());
            item.put("steps", r.path("steps").asInt());
            item.put("activeMinutes", r.path("active_minutes").asInt());
            item.put("batteryAvg", r.path("battery_avg").asDouble());
            item.put("errorsCount", r.path("errors_count").asInt());
            items.add(item);
            totalSteps += r.path("steps").asInt();
            totalActive += r.path("active_minutes").asInt();
            result.putIfAbsent("fullName", r.path("full_name").asText());
            result.putIfAbsent("city", r.path("city").asText());
            result.putIfAbsent("prosthesisModel", r.path("prosthesis_model").asText());
        }
        result.put("items", items);
        result.put("totalSteps", totalSteps);
        result.put("totalActiveMinutes", totalActive);
        return result;
    }
}
