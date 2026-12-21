/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */

package iti.iwish.server.features.contributions;

import java.util.List;

public record Contribution(
        String id,
        List<Allocation> allocations,
        List<String> completedWishItemIds
) {

    public record Allocation(
            String contributionId,
            String wishItemId,
            String amount
    ) {}

}
