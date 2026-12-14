/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package iti.iwish.server.features.catalog;

import iti.iwish.server.common.http.ApiException;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

public class CatalogService {

    private final CatalogRepository repository;

    public CatalogService(CatalogRepository repository) {
        this.repository = repository;
    }

    public record CatalogPage(
            List<CatalogItem> items,
            String nextAfterId
    ) {
    }

    public CatalogPage getCatalog(long afterId, int limit)
            throws SQLException {

        List<CatalogItem> fetched =
                repository.findActiveAfter(afterId, limit + 1);

        boolean hasMore = fetched.size() > limit;

        List<CatalogItem> items;

        if (hasMore) {
            items = List.copyOf(fetched.subList(0, limit));
        } else {
            items = List.copyOf(fetched);
        }

        String nextAfterId = null;

        if (hasMore && !items.isEmpty()) {
            nextAfterId =
                    items.get(items.size() - 1).id();
        }

        return new CatalogPage(items, nextAfterId);
    }

    public CatalogItem getCatalogItem(long id)
            throws SQLException {

        Optional<CatalogItem> item =
                repository.findActiveById(id);

        return item.orElseThrow(() ->
                new ApiException(
                        404,
                        "NOT_FOUND",
                        "Catalog item not found."
                )
        );
    }
}