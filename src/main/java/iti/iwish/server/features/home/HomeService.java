package iti.iwish.server.features.home;

import java.sql.SQLException;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

public final class HomeService {
    private final HomeRepository repository;

    public HomeService() { this(new HomeRepository()); }
    HomeService(HomeRepository repository) { this.repository = repository; }

    public Home load(long actor, String query) throws SQLException {
        return repository.load(actor, query);
    }

    static long daysUntil(LocalDate birthday, LocalDate today) {
        LocalDate next = birthday.withYear(today.getYear());
        if (next.isBefore(today)) next = birthday.withYear(today.getYear() + 1);
        return ChronoUnit.DAYS.between(today, next);
    }
}
