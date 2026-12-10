package iti.iwish.server.features.accounts;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PasswordHasherTest {
    @Test void usesSaltAndRejectsWrongOrMalformedPasswords() {
        String password = "  Keep outer spaces 42!";
        String first = PasswordHasher.hash(password);
        assertNotEquals(first, PasswordHasher.hash(password));
        assertTrue(first.startsWith("pbkdf2-sha256$600000$"));
        assertTrue(PasswordHasher.matches(password, first));
        assertFalse(PasswordHasher.matches(password.strip(), first));
        assertFalse(PasswordHasher.matches("a different password", first));
        for (String invalid : new String[]{"", "plain text", "pbkdf2-sha256$9999999999$a$b", "pbkdf2-sha256$600000$bad$bad"}) {
            assertFalse(PasswordHasher.matches(password, invalid));
        }
    }
}
