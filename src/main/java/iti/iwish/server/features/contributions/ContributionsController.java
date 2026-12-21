/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */

package iti.iwish.server.features.contributions;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import iti.iwish.server.common.auth.SessionService;
import iti.iwish.server.common.http.ApiException;
import iti.iwish.server.common.http.HttpRequests;
import iti.iwish.server.common.http.HttpResponses;
import iti.iwish.server.common.http.Router;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public class ContributionsController {

private final ContributionsService service;

    public ContributionsController() {
        this(new ContributionsService());
    }

    public ContributionsController(
            ContributionsService service
    ) {
        this.service = service;
    }

    public void registerRoutes(Router router) {

        router.add(
                "POST",
                "/api/contributions",
                exchange -> {

                    long contributorId =
                            SessionService.requireUser(exchange);

                    HttpRequests.noQuery(exchange);

                    String idempotencyKey =
                            exchange.getRequestHeaders()
                                    .getFirst("Idempotency-Key");

                    JsonObject body =
                            HttpRequests.jsonObject(exchange);

                    if (!body.keySet().equals(
                            Set.of("allocations")
                    )) {
                        throw validationError(
                                "The request body must contain only allocations."
                        );
                    }

                    JsonElement allocationsElement =
                            body.get("allocations");

                    if (allocationsElement == null
                            || !allocationsElement.isJsonArray()) {

                        throw validationError(
                                "allocations must be a JSON array."
                        );
                    }

                    JsonArray allocationsArray =
                            allocationsElement.getAsJsonArray();

                    if (allocationsArray.isEmpty()
                            || allocationsArray.size() > 20) {

                        throw validationError(
                                "Provide between 1 and 20 allocations."
                        );
                    }

                    List<ContributionsService.RequestAllocation>
                            allocations = new ArrayList<>();

                    for (JsonElement element : allocationsArray) {

                        if (!element.isJsonObject()) {
                            throw validationError(
                                    "Each allocation must be a JSON object."
                            );
                        }

                        JsonObject allocation =
                                element.getAsJsonObject();

                        if (!allocation.keySet().equals(
                                Set.of("wishItemId", "amount")
                        )) {
                            throw validationError(
                                    "Each allocation must contain only wishItemId and amount."
                            );
                        }

                        String wishItemId =
                                requiredString(
                                        allocation,
                                        "wishItemId"
                                );

                        String amount =
                                requiredString(
                                        allocation,
                                        "amount"
                                );

                        allocations.add(
                                new ContributionsService.RequestAllocation(
                                        wishItemId,
                                        amount
                                )
                        );
                    }

                    ContributionsService.CreationResult result =
                            service.createContribution(
                                    contributorId,
                                    idempotencyKey,
                                    allocations
                            );

                    if (result.created()) {
                        exchange.getResponseHeaders().set(
                                "Location",
                                "/api/contributions/"
                                        + result.contribution().id()
                        );
                    }

                    HttpResponses.send(
                            exchange,
                            result.created() ? 201 : 200,
                            result.contribution()
                    );
                }
        ).add(
                "GET",
                "/api/contributions/{id}",
                exchange -> {

                    long contributorId =
                            SessionService.requireUser(exchange);

                    HttpRequests.noQuery(exchange);

                    long requestId =
                            Router.id(exchange, 3);

                    Contribution result =
                            service.getContribution(
                                    contributorId,
                                    requestId
                            );

                    HttpResponses.send(
                            exchange,
                            200,
                            result
                    );
                }
        );
    }

    private static String requiredString(
            JsonObject body,
            String field
    ) {

        JsonElement value = body.get(field);

        if (value == null
                || !value.isJsonPrimitive()
                || !value.getAsJsonPrimitive().isString()) {

            throw validationError(
                    field + " must be a string."
            );
        }

        return value.getAsString();
    }

    private static ApiException validationError(
            String message
    ) {
        return new ApiException(
                400,
                "VALIDATION_ERROR",
                message
        );
    }
}
