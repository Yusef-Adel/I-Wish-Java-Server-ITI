/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package iti.iwish.server.features.catalog;

import iti.iwish.server.common.database.Database;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class CatalogRepository {

    public List<CatalogItem> findActiveAfter(long afterId, int limit) throws SQLException {

        String sql = """
                SELECT id, name, description, price,
                       currency, image_url
                FROM catalog_items
                WHERE active = TRUE
                  AND id > ?
                ORDER BY id ASC
                LIMIT ?
                """;

        List<CatalogItem> items = new ArrayList<>();

        try (Connection connection = Database.openConnection();
             PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setLong(1, afterId);
            statement.setInt(2, limit);

            try (ResultSet result = statement.executeQuery()) {

                while (result.next()) {
                    items.add(mapItem(result));
                }
            }
        }

        return items;
    }

    public Optional<CatalogItem> findActiveById(long id)
            throws SQLException {

        String sql = """
                SELECT id, name, description, price,
                       currency, image_url
                FROM catalog_items
                WHERE id = ?
                  AND active = TRUE
                """;

        try (Connection connection = Database.openConnection();
             PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setLong(1, id);

            try (ResultSet result = statement.executeQuery()) {

                if (result.next()) {
                    return Optional.of(mapItem(result));
                }
            }
        }

        return Optional.empty();
    }

    private CatalogItem mapItem(ResultSet result)
            throws SQLException {

        BigDecimal price = result.getBigDecimal("price")
                .setScale(2, RoundingMode.UNNECESSARY);

        return new CatalogItem(
                String.valueOf(result.getLong("id")),
                result.getString("name"),
                result.getString("description"),
                price.toPlainString(),
                result.getString("currency"),
                result.getString("image_url")
        );
    }
}