package iti.iwish.server.features.accounts;

import iti.iwish.server.common.auth.SessionService;
import iti.iwish.server.common.database.Database;
import iti.iwish.server.common.http.ApiException;
import java.sql.SQLException;
import java.util.Locale;
import java.util.Optional;

public class AccountsService {
    private static final String DUMMY_HASH = PasswordHasher.hash("A dummy value never used as an account password");
    private final AccountsRepository repository;

    public AccountsService() { this(new AccountsRepository()); }
    public AccountsService(AccountsRepository repository) { this.repository = repository; }

    public record LoginResult(Account user, SessionService.IssuedSession session) {
        @Override public String toString() { return "LoginResult[redacted]"; }
    }

    public Account register(String username, String email, String displayName, String password, String birthDate) throws SQLException {
        username = username(username); email = email(email); displayName = displayName(displayName); password(password);
        java.time.LocalDate date = birthDate(birthDate);
        String hash = PasswordHasher.hash(password);
        try { return repository.create(username, email, displayName, hash, date); }
        catch (SQLException error) {
            if (error.getErrorCode() != 1062) throw error;
            if (repository.findByUsername(username).isPresent()) throw new ApiException(409, "USERNAME_TAKEN", "This username is already in use.");
            if (repository.emailExists(email)) throw new ApiException(409, "EMAIL_TAKEN", "This email is already in use.");
            throw error;
        }
    }

    public LoginResult login(String username, String password) throws SQLException {
        try { username = username(username); password(password); }
        catch (ApiException invalid) {
            PasswordHasher.matches(password, DUMMY_HASH);
            throw invalidLogin();
        }
        String normalized = username;
        String secret = password;
        return Database.transaction(connection -> {
            Optional<AccountsRepository.Credentials> stored = repository.credentials(connection, normalized);
            boolean correct = PasswordHasher.matches(secret, stored.map(AccountsRepository.Credentials::passwordHash).orElse(DUMMY_HASH));
            if (stored.isEmpty() || !correct) throw invalidLogin();
            Account account = stored.orElseThrow().user();
            return new LoginResult(account, SessionService.issue(connection, Long.parseLong(account.id())));
        });
    }

    public Account currentUser(long userId) throws SQLException {
        return repository.findById(userId).orElseThrow(() -> new ApiException(401, "UNAUTHENTICATED", "Sign in again to continue."));
    }

    public Optional<Account> search(String username) throws SQLException { return repository.findByUsername(username(username)); }

    static String username(String value) {
        String normalized = value.strip().toLowerCase(Locale.ROOT);
        if (!normalized.matches("[a-z0-9_]{3,32}")) throw invalid("username must contain 3–32 letters, digits or underscores.");
        return normalized;
    }

    private static String email(String value) {
        String normalized = value.strip().toLowerCase(Locale.ROOT);
        if (normalized.codePointCount(0, normalized.length()) > 254 || !normalized.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+") || normalized.codePoints().anyMatch(Character::isISOControl)) {
            throw invalid("Enter a valid email address, up to 254 characters.");
        }
        return normalized;
    }

    private static String displayName(String value) {
        String normalized = value.strip();
        int length = normalized.codePointCount(0, normalized.length());
        if (length < 1 || length > 80 || normalized.codePoints().anyMatch(Character::isISOControl)) throw invalid("displayName must contain 1–80 characters on one line.");
        return normalized;
    }

    private static void password(String value) {
        int length = value.codePointCount(0, value.length());
        if (length < 8 || length > 128) throw invalid("password must contain 8–128 characters.");
    }

    static java.time.LocalDate birthDate(String value) {
        try {
            if (value == null || !value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) {
                throw new java.time.DateTimeException("Invalid date format");
            }
            java.time.LocalDate date = java.time.LocalDate.parse(value);
            if (date.isBefore(java.time.LocalDate.of(1900, 1, 1)) || date.isAfter(java.time.LocalDate.now())) {
                throw new java.time.DateTimeException("Outside accepted range");
            }
            return date;
        } catch (java.time.DateTimeException invalid) {
            throw invalid("birthDate must be a valid date from 1900-01-01 through today (YYYY-MM-DD).");
        }
    }

    private static ApiException invalidLogin() { return new ApiException(401, "UNAUTHENTICATED", "Username or password is incorrect."); }

    private static ApiException invalid(String message) { return new ApiException(400, "VALIDATION_ERROR", message); }
}
