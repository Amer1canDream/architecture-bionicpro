package com.bionicpro.reports;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.ArrayList;
import java.util.List;

/**
 * Thin client over the ClickHouse HTTP interface (port 8123).
 * We append FORMAT JSON to every query and parse the data array.
 */
@Component
public class ClickHouseClient {

    private final RestClient http = RestClient.create();
    private final ObjectMapper mapper = new ObjectMapper();
    private final String baseUrl;
    private final String user;
    private final String password;

    public ClickHouseClient(
            @Value("${clickhouse.url:http://clickhouse:8123}") String baseUrl,
            @Value("${clickhouse.user:default}") String user,
            @Value("${clickhouse.password:}") String password) {
        this.baseUrl = baseUrl;
        this.user = user;
        this.password = password;
    }

    public List<JsonNode> query(String sql) {
        String uri = UriComponentsBuilder.fromUriString(baseUrl)
                .queryParam("user", user)
                .queryParam("password", password)
                .build(true).toUriString();

        String body = http.post()
                .uri(uri)
                .contentType(MediaType.TEXT_PLAIN)
                .body(sql + " FORMAT JSON")
                .retrieve()
                .body(String.class);

        List<JsonNode> rows = new ArrayList<>();
        try {
            JsonNode root = mapper.readTree(body);
            for (JsonNode r : root.path("data")) {
                rows.add(r);
            }
        } catch (Exception e) {
            throw new IllegalStateException("Cannot parse ClickHouse response", e);
        }
        return rows;
    }
}
