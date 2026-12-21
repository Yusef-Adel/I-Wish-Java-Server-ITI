package iti.iwish.server.features.home;

import java.util.List;

public record Home(String displayName, long wishCount, long upcomingBirthdayCount, long giftsInProgressCount,
                   List<Birthday> birthdays, List<ProgressGift> giftsInProgress, List<Activity> recentActivity,
                   List<SearchResult> searchResults) {
    public record Birthday(String id, String displayName, long daysUntil) {}
    public record ProgressGift(String wishItemId, String name, String recipientId, String recipientName, String imageUrl,
                               String fundedAmount, String targetAmount, String currency) {}
    public record Activity(String kind, String text, String createdAt, String giftId) {}
    public record SearchResult(String kind, String id, String label, String detail) {}
}
