/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package iti.iwish.server.features.catalog;

public record CatalogItem(
        String id,
        String name,
        String description,
        String price,
        String currency,
        String imageUrl
) {
}
