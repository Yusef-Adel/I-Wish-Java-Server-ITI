/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */


package iti.iwish.server.features.contributions;

import iti.iwish.server.common.database.Database;
import iti.iwish.server.common.http.ApiException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

public class ContributionsService {

    private static final int MAX_ALLOCATIONS = 20;
    private static final int MAX_ATTEMPTS = 3;

    private static final Pattern ID_PATTERN =
            Pattern.compile("[1-9][0-9]{0,18}");

    private static final Pattern KEY_PATTERN =
            Pattern.compile("[A-Za-z0-9_-]{1,64}");

    private static final Pattern AMOUNT_PATTERN =
            Pattern.compile("[0-9]{1,10}\\.[0-9]{2}");

    private final ContributionsRepository repository;

    public ContributionsService() {
        this(new ContributionsRepository());
    }

    public ContributionsService(
            ContributionsRepository repository
    ) {
        this.repository = repository;
    }

    public record RequestAllocation(
            String wishItemId,
            String amount
    ) {}

    public record CreationResult(
            Contribution contribution,
            boolean created
    ) {}

    private record NormalizedAllocation(
            long wishItemId,
            BigDecimal amount
    ) {}

    public CreationResult createContribution(
            long contributorId,
            String idempotencyKey,
            List<RequestAllocation> requestedAllocations
    ) throws SQLException {

        if (contributorId <= 0) {
            throw new ApiException(
                    401,
                    "UNAUTHENTICATED",
                    "Please sign in again."
            );
        }

        validateIdempotencyKey(idempotencyKey);

        List<NormalizedAllocation> allocations =
                normalizeAllocations(requestedAllocations);

        byte[] requestHash = calculateRequestHash(allocations);

        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {

            try {

                return Database.transaction(connection ->
                        processContribution(
                                connection,
                                contributorId,
                                idempotencyKey,
                                requestHash,
                                allocations
                        )
                );

            } catch (SQLException error) {

                if (isDuplicateIdempotencyKey(error)) {
                    return getExistingContribution(
                            contributorId,
                            idempotencyKey,
                            requestHash
                    );
                }

                if (isRetryableError(error)
                        && attempt < MAX_ATTEMPTS - 1) {
                    continue;
                }

                throw error;
            }
        }

        throw new SQLException(
                "Contribution could not be completed."
        );
    }

    private CreationResult processContribution(
            Connection connection,
            long contributorId,
            String idempotencyKey,
            byte[] requestHash,
            List<NormalizedAllocation> allocations
    ) throws SQLException {

        Optional<ContributionsRepository.ContributionRequest> existing =
                repository.findRequest(
                        connection,
                        contributorId,
                        idempotencyKey
                );

        if (existing.isPresent()) {

            Contribution contribution =
                    resolveExistingRequest(
                            connection,
                            existing.get(),
                            requestHash
                    );

            return new CreationResult(contribution, false);
        }

        long ownerId = repository.findWishItemOwner(
                connection,
                allocations.get(0).wishItemId()
        ).orElseThrow(
                ContributionsService::notFound
        );

        if (ownerId == contributorId) {
            throw forbidden();
        }

        if (!repository.lockAcceptedFriendship(
                connection,
                contributorId,
                ownerId
        )) {
            throw forbidden();
        }

        long requestId = repository.createRequest(
                connection,
                contributorId,
                idempotencyKey,
                requestHash
        );

        List<ContributionsRepository.WishItemFunding> lockedItems =
                new ArrayList<>();

        for (NormalizedAllocation allocation : allocations) {

            ContributionsRepository.WishItemFunding item =
                    repository.lockWishItem(
                            connection,
                            allocation.wishItemId()
                    ).orElseThrow(
                            ContributionsService::notFound
                    );

            if (item.ownerId() != ownerId) {
                throw validationError(
                        "All wish items must belong to the same owner."
                );
            }

            if (!"ACTIVE".equals(item.wishlistStatus())) {
                throw new ApiException(
                        409,
                        "WISHLIST_UNAVAILABLE",
                        "This wishlist is not available."
                );
            }

            if (!"ACTIVE".equals(item.itemStatus())) {

                throw new ApiException(
                        409,
                        "WISH_ITEM_UNAVAILABLE",
                        "This wish item is no longer available for contributions."
                );
            }

            if (!"EGP".equals(item.currency())) {
                throw validationError(
                        "Only EGP contributions are supported."
                );
            }

            lockedItems.add(item);
        }

        List<ContributionsRepository.Allocation> savedAllocations =
                new ArrayList<>();

        List<Long> completedWishItemIds =
                new ArrayList<>();

        for (int i = 0; i < allocations.size(); i++) {

            NormalizedAllocation allocation =
                    allocations.get(i);

            ContributionsRepository.WishItemFunding item =
                    lockedItems.get(i);

            BigDecimal fundedAmount =
                    repository.getFundedAmount(
                            connection,
                            item.id()
                    );

            BigDecimal remainingAmount =
                    item.targetAmount().subtract(fundedAmount);

            if (remainingAmount.signum() <= 0) {
                throw overfunded();
            }

            if (allocation.amount().compareTo(remainingAmount) > 0) {
                throw overfunded();
            }

            BigDecimal newFundedAmount =
                    fundedAmount.add(allocation.amount());

            long contributionId =
                    repository.createAllocation(
                            connection,
                            requestId,
                            item.id(),
                            allocation.amount()
                    );

            savedAllocations.add(
                    new ContributionsRepository.Allocation(
                            contributionId,
                            item.id(),
                            allocation.amount()
                    )
            );

            if (newFundedAmount.compareTo(
                    item.targetAmount()
            ) == 0) {

                repository.markWishItemFunded(
                        connection,
                        item.id()
                );

                long completionId =
                        repository.createGiftCompletion(
                                connection,
                                item.id(),
                                requestId
                        );

                repository.createGiftNotifications(
                        connection,
                        completionId,
                        item.id(),
                        ownerId
                );

                completedWishItemIds.add(item.id());
            }
        }

        ContributionsRepository.ContributionReceipt receipt =
                new ContributionsRepository.ContributionReceipt(
                        requestId,
                        savedAllocations,
                        completedWishItemIds
                );

        return new CreationResult(
                toContribution(receipt),
                true
        );
    }

    public Contribution getContribution(
            long contributorId,
            long requestId
    ) throws SQLException {

        if (contributorId <= 0 || requestId <= 0) {
            throw notFound();
        }

        try (Connection connection = Database.openConnection()) {

            Optional<Long> requestOwner =
                    repository.findRequestOwner(
                            connection,
                            requestId
                    );

            if (!requestOwner.isPresent()
                    || requestOwner.get().longValue() != contributorId) {
                throw notFound();
            }

            ContributionsRepository.ContributionReceipt receipt =
                    repository.findReceipt(
                            connection,
                            requestId
                    );

            if (receipt.allocations().isEmpty()) {
                throw notFound();
            }

            return toContribution(receipt);
        }
    }

    private CreationResult getExistingContribution(
            long contributorId,
            String idempotencyKey,
            byte[] requestHash
    ) throws SQLException {

        try (Connection connection = Database.openConnection()) {

            Optional<ContributionsRepository.ContributionRequest> existing =
                    repository.findRequest(
                            connection,
                            contributorId,
                            idempotencyKey
                    );

            if (!existing.isPresent()) {
                throw new SQLException(
                        "The previous contribution request was not found."
                );
            }

            Contribution contribution =
                    resolveExistingRequest(
                            connection,
                            existing.get(),
                            requestHash
                    );

            return new CreationResult(
                    contribution,
                    false
            );
        }
    }

    private Contribution resolveExistingRequest(
            Connection connection,
            ContributionsRepository.ContributionRequest existing,
            byte[] requestHash
    ) throws SQLException {

        if (!MessageDigest.isEqual(
                existing.requestHash(),
                requestHash
        )) {

            throw new ApiException(
                    409,
                    "IDEMPOTENCY_CONFLICT",
                    "This idempotency key was already used with different contribution details."
            );
        }

        ContributionsRepository.ContributionReceipt receipt =
                repository.findReceipt(
                        connection,
                        existing.id()
                );

        if (receipt.allocations().isEmpty()) {
            throw new SQLException(
                    "The previous contribution receipt was not found."
            );
        }

        return toContribution(receipt);
    }

    private List<NormalizedAllocation> normalizeAllocations(
            List<RequestAllocation> requested
    ) {

        if (requested == null
                || requested.isEmpty()
                || requested.size() > MAX_ALLOCATIONS) {

            throw validationError(
                    "Provide between 1 and 20 allocations."
            );
        }

        List<NormalizedAllocation> normalized =
                new ArrayList<>();

        Set<Long> uniqueIds = new HashSet<>();

        for (RequestAllocation allocation : requested) {

            if (allocation == null
                    || allocation.wishItemId() == null
                    || allocation.amount() == null) {

                throw validationError(
                        "Each allocation must contain a wish item ID and amount."
                );
            }

            long wishItemId =
                    parseWishItemId(allocation.wishItemId());

            if (!uniqueIds.add(wishItemId)) {
                throw validationError(
                        "Duplicate wish item IDs are not allowed."
                );
            }

            if (!AMOUNT_PATTERN.matcher(
                    allocation.amount()
            ).matches()) {

                throw validationError(
                        "Amount must contain exactly two decimal places."
                );
            }

            BigDecimal amount;

            try {
                amount = new BigDecimal(
                        allocation.amount()
                ).setScale(2, RoundingMode.UNNECESSARY);

            } catch (NumberFormatException error) {

                throw validationError(
                        "Invalid contribution amount."
                );
            }

            if (amount.signum() <= 0) {
                throw validationError(
                        "Contribution amount must be greater than zero."
                );
            }

            normalized.add(
                    new NormalizedAllocation(
                            wishItemId,
                            amount
                    )
            );
        }

        normalized.sort(
                Comparator.comparingLong(
                        NormalizedAllocation::wishItemId
                )
        );

        return normalized;
    }

    private long parseWishItemId(String value) {

        if (!ID_PATTERN.matcher(value).matches()) {
            throw new ApiException(
                    400,
                    "INVALID_ID",
                    "Invalid wish item ID."
            );
        }

        try {
            return Long.parseLong(value);

        } catch (NumberFormatException error) {

            throw new ApiException(
                    400,
                    "INVALID_ID",
                    "Invalid wish item ID."
            );
        }
    }

    private void validateIdempotencyKey(String key) {

        if (key == null
                || !KEY_PATTERN.matcher(key).matches()) {

            throw validationError(
                    "A valid Idempotency-Key header is required."
            );
        }
    }

    private byte[] calculateRequestHash(
            List<NormalizedAllocation> allocations
    ) {

        StringBuilder canonical = new StringBuilder();

        for (NormalizedAllocation allocation : allocations) {

            canonical.append(allocation.wishItemId())
                    .append(':')
                    .append(allocation.amount().toPlainString())
                    .append(';');
        }

        try {

            MessageDigest digest =
                    MessageDigest.getInstance("SHA-256");

            return digest.digest(
                    canonical.toString().getBytes(
                            StandardCharsets.UTF_8
                    )
            );

        } catch (NoSuchAlgorithmException error) {

            throw new IllegalStateException(
                    "SHA-256 is not available.",
                    error
            );
        }
    }

    private Contribution toContribution(
            ContributionsRepository.ContributionReceipt receipt
    ) {

        List<Contribution.Allocation> allocations =
                new ArrayList<>();

        for (ContributionsRepository.Allocation allocation :
                receipt.allocations()) {

            allocations.add(
                    new Contribution.Allocation(
                            String.valueOf(allocation.contributionId()),
                            String.valueOf(allocation.wishItemId()),
                            allocation.amount().toPlainString()
                    )
            );
        }

        List<String> completedIds =
                new ArrayList<>();

        for (Long id : receipt.completedWishItemIds()) {
            completedIds.add(String.valueOf(id));
        }

        return new Contribution(
                String.valueOf(receipt.id()),
                allocations,
                completedIds
        );
    }

    private boolean isDuplicateIdempotencyKey(
            SQLException error
    ) {

        for (SQLException current = error;
                current != null;
                current = current.getNextException()) {

            if (current.getErrorCode() == 1062
                    && current.getMessage() != null
                    && current.getMessage().contains(
                            "uq_contribution_retry"
                    )) {

                return true;
            }
        }

        return false;
    }

    private boolean isRetryableError(
            SQLException error
    ) {

        for (SQLException current = error;
                current != null;
                current = current.getNextException()) {

            int code = current.getErrorCode();

            if (code == 1213
                    || code == 1205
                    || "40001".equals(current.getSQLState())) {

                return true;
            }
        }

        return false;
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

    private static ApiException forbidden() {
        return new ApiException(
                403,
                "FORBIDDEN",
                "You do not have permission to contribute to this wishlist."
        );
    }

    private static ApiException notFound() {
        return new ApiException(
                404,
                "NOT_FOUND",
                "Contribution or wish item not found."
        );
    }

    private static ApiException overfunded() {
        return new ApiException(
                409,
                "OVERFUNDED",
                "The contribution exceeds the remaining amount."
        );
    }
}
