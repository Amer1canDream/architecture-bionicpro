package com.bionicpro.reports;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Reports endpoint with S3 + CDN offload to take load off the OLAP base.
 *
 * Flow:
 *   1. self only access check (Task 4 of the reports sprint)
 *   2. compute the object key from userId + ETL watermark
 *   3. if the report already sits in S3, just return the CDN link (no OLAP query at all)
 *   4. otherwise generate it from ClickHouse once, store it in S3, return the CDN link
 *
 * Because the key carries the watermark, repeated requests for an unchanged period never hit
 * ClickHouse again and the CDN serves the cached object.
 */
@RestController
@RequestMapping("/api/reports")
public class ReportsController {

    private final ReportService reports;
    private final ReportStorageService storage;
    private final ObjectMapper mapper;

    public ReportsController(ReportService reports, ReportStorageService storage, ObjectMapper mapper) {
        this.reports = reports;
        this.storage = storage;
        this.mapper = mapper;
    }

    @GetMapping("/me")
    public ResponseEntity<Map<String, Object>> myReport(@AuthenticationPrincipal Jwt jwt) {
        return build(jwt.getClaimAsString("preferred_username"), jwt);
    }

    @GetMapping("/{userId}")
    public ResponseEntity<Map<String, Object>> userReport(@PathVariable String userId,
                                                          @AuthenticationPrincipal Jwt jwt) {
        String me = jwt.getClaimAsString("preferred_username");
        if (me == null || !me.equals(userId)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "you may only request your own report"));
        }
        return build(userId, jwt);
    }

    private ResponseEntity<Map<String, Object>> build(String userId, Jwt jwt) {
        LocalDate processedUntil = reports.watermark();
        String key = storage.objectKey(userId, processedUntil);

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("userId", userId);
        response.put("processedUntil", processedUntil.toString());
        response.put("cdnUrl", storage.cdnUrl(key));

        // step 3: already prepared -> just hand back the CDN link, OLAP is not touched
        if (storage.exists(key)) {
            response.put("cached", true);
            response.put("source", "s3-cdn");
            return ResponseEntity.ok(response);
        }

        // step 4: first request for this period -> generate once, store, then serve via CDN
        LocalDate from = processedUntil.minusDays(30);
        Map<String, Object> report = reports.report(userId, from, processedUntil);
        try {
            storage.put(key, mapper.writeValueAsString(report));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "cannot store report", "detail", e.getMessage()));
        }
        response.put("cached", false);
        response.put("source", "generated");
        return ResponseEntity.ok(response);
    }
}
