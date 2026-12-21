package iti.iwish.server.features.friends;

import java.sql.Date;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FriendsBirthdayCountdownTest {
    @Test void handlesTodayLeapDayNullAndRange() {
        LocalDate today = LocalDate.now();
        assertEquals(0, FriendsRepository.daysUntilBirthday(Date.valueOf(today)));
        LocalDate birthday = LocalDate.of(2000, 2, 29), next = birthday.withYear(today.getYear());
        if (next.isBefore(today)) next = birthday.withYear(today.getYear() + 1);
        int days = FriendsRepository.daysUntilBirthday(Date.valueOf(birthday));
        assertEquals(ChronoUnit.DAYS.between(today, next), days);
        assertTrue(days >= 0 && days <= 366);
        assertNull(FriendsRepository.daysUntilBirthday(null));
    }
}
