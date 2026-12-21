/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package iti.iwish.server.features.catalog;

import com.sun.net.httpserver.HttpExchange;

import iti.iwish.server.common.http.ApiException;
import iti.iwish.server.common.http.HttpRequests;
import iti.iwish.server.common.http.HttpResponses;
import iti.iwish.server.common.http.Router;

import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class CatalogController {

    private final CatalogService service;

    public CatalogController(CatalogService service) {
        this.service = service;
    }

    public void registerRoutes(Router router) {

        router.add(
                "GET",
                "/api/catalog",
                this::getCatalog
        ).add(
                "GET",
                "/api/catalog/{id}",
                this::getCatalogItem
        );
    }

    private void getCatalog(HttpExchange exchange)
            throws IOException, SQLException {

        Pagination pagination =
                parsePagination(exchange);

        CatalogService.CatalogPage page =
                service.getCatalog(
                        pagination.afterId(),
                        pagination.limit()
                );

        List<Map<String, Object>> items =
                page.items().stream()
                        .map(this::toResponse)
                        .toList();

        Map<String, Object> response =
                new LinkedHashMap<>();

        response.put("items", items);
        response.put("nextAfterId", page.nextAfterId());

        HttpResponses.send(exchange, 200, response);
    }

    private void getCatalogItem(HttpExchange exchange)
            throws IOException, SQLException {

        HttpRequests.noQuery(exchange);

        long id = Router.id(exchange, 3);

        CatalogItem item =
                service.getCatalogItem(id);

        HttpResponses.send(
                exchange,
                200,
                toResponse(item)
        );
    }

    private Map<String, Object> toResponse(
            CatalogItem item) {

        Map<String, Object> response =
                new LinkedHashMap<>();

        response.put("id", item.id());
        response.put("name", item.name());
        response.put("description", item.description());
        response.put("price", item.price());
        response.put("currency", item.currency());

        if (item.imageUrl() != null
                && !item.imageUrl().isBlank()) {

            response.put("imageUrl", item.imageUrl());
        }

        return response;
    }

    private record Pagination(
            long afterId,
            int limit
    ) {
    }

    private Pagination parsePagination(
            HttpExchange exchange) {

        String query =
                exchange.getRequestURI().getRawQuery();

        long afterId = 0;
        int limit = 50;

        if (query == null || query.isEmpty()) {
            return new Pagination(afterId, limit);
        }

        Map<String, String> params =
                new LinkedHashMap<>();

        try {
            for (String part : query.split("&", -1)) {

                String[] pair = part.split("=", 2);

                if (pair.length != 2 || pair[0].isEmpty()) {
                    throw new IllegalArgumentException();
                }

                String key = URLDecoder.decode(
                        pair[0],
                        StandardCharsets.UTF_8
                );

                String value = URLDecoder.decode(
                        pair[1],
                        StandardCharsets.UTF_8
                );

                if (params.putIfAbsent(key, value) != null) {
                    throw new IllegalArgumentException();
                }
            }
        } catch (IllegalArgumentException error) {
            throw invalidQuery();
        }

        if (!List.of("afterId", "limit")
                .containsAll(params.keySet())) {
            throw invalidQuery();
        }

        try {
            if (params.containsKey("afterId")) {

                String value = params.get("afterId");

                if (!value.matches("[0-9]{1,19}")) {
                    throw new NumberFormatException();
                }

                afterId = Long.parseLong(value);
            }

            if (params.containsKey("limit")) {

                String value = params.get("limit");

                if (!value.matches("[0-9]{1,3}")) {
                    throw new NumberFormatException();
                }

                limit = Integer.parseInt(value);

                if (limit < 1 || limit > 100) {
                    throw new NumberFormatException();
                }
            }

        } catch (NumberFormatException error) {
            throw invalidQuery();
        }

        return new Pagination(afterId, limit);
    }

    private ApiException invalidQuery() {
        return new ApiException(
                400,
                "INVALID_QUERY",
                "Provide a valid afterId and limit. "
                        + "Limit must be between 1 and 100."
        );
    }
}