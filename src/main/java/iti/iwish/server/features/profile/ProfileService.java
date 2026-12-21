package iti.iwish.server.features.profile;

import iti.iwish.server.common.database.Database;
import iti.iwish.server.common.http.ApiException;
import iti.iwish.server.features.accounts.PasswordHasher;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.sql.SQLException;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.Base64;
import java.util.Iterator;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;

public final class ProfileService {
    private final ProfileRepository repository;
    public ProfileService() { this(new ProfileRepository()); }
    public ProfileService(ProfileRepository repository) { this.repository = repository; }

    public Profile get(long actor) throws SQLException { return repository.get(actor); }
    public Profile update(long actor, String displayName, String phone, String birthDate) throws SQLException {
        return repository.update(actor, displayName(displayName), phone(phone), birthDate(birthDate));
    }
    public ProfileRepository.Photo photo(long actor) throws SQLException { return repository.photo(actor); }
    public void deletePhoto(long actor) throws SQLException { repository.deletePhoto(actor); }
    public void uploadPhoto(long actor, String type, String base64) throws SQLException {
        if (!"image/jpeg".equals(type) && !"image/png".equals(type)) throw invalid("contentType must be image/jpeg or image/png.");
        byte[] raw;
        try { raw = Base64.getDecoder().decode(base64); }
        catch (IllegalArgumentException error) { throw invalid("data must be valid base64."); }
        if (raw.length == 0 || raw.length > 45_000) throw invalid("Photo must be at most 45000 bytes.");
        repository.setPhoto(actor, type, cleanImage(type, raw));
    }

    public void changePassword(long actor, String current, String replacement) throws SQLException {
        int length = replacement.codePointCount(0, replacement.length());
        if (length < 8 || length > 128) throw invalid("newPassword must contain 8–128 characters.");
        Database.transaction(connection -> {
            String oldHash = repository.lockedPasswordHash(connection, actor);
            if (!PasswordHasher.matches(current, oldHash))
                throw new ApiException(403, "INVALID_CURRENT_PASSWORD", "Current password is incorrect.");
            repository.replacePasswordAndSessions(connection, actor, PasswordHasher.hash(replacement));
            return null;
        });
    }

    static String displayName(String value) {
        if (value.codePoints().anyMatch(Character::isISOControl)) throw invalid("displayName cannot contain controls.");
        String result = value.strip();
        int length = result.codePointCount(0, result.length());
        if (length < 1 || length > 80 || result.codePoints().anyMatch(Character::isISOControl))
            throw invalid("displayName must contain 1–80 characters on one line.");
        return result;
    }
    static String phone(String value) {
        if (value == null) return null;
        if (value.codePoints().anyMatch(Character::isISOControl)) throw invalid("phone cannot contain controls.");
        String result = value.strip();
        if (result.isEmpty()) return null;
        if (result.length() > 32 || !result.matches("\\+?[0-9(][0-9() -]*") || result.chars().filter(Character::isDigit).count() < 7
                || result.chars().filter(Character::isDigit).count() > 15)
            throw invalid("phone must contain 7–15 digits and only +, (), spaces or hyphens.");
        return result;
    }
    static LocalDate birthDate(String value) {
        if (value == null) return null;
        try {
            if (!value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) throw new DateTimeException("Invalid format");
            LocalDate date = LocalDate.parse(value);
            if (date.isBefore(LocalDate.of(1900, 1, 1)) || date.isAfter(LocalDate.now())) throw new DateTimeException("Out of range");
            return date;
        } catch (DateTimeException error) { throw invalid("birthDate must be a valid date from 1900 through today."); }
    }

    static byte[] cleanImage(String type, byte[] raw) {
        String format = type.equals("image/png") ? "png" : "JPEG";
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(raw))) {
            if (input == null) throw invalid("Invalid photo image.");
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw invalid("Invalid photo image.");
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                String actual = reader.getFormatName();
                if (!(type.equals("image/png") ? actual.equalsIgnoreCase("png") : actual.equalsIgnoreCase("jpeg")))
                    throw invalid("Photo data does not match contentType.");
                int width = reader.getWidth(0), height = reader.getHeight(0);
                if (width < 1 || width > 512 || height < 1 || height > 512) throw invalid("Photo dimensions must be 1–512 pixels.");
                BufferedImage decoded = reader.read(0);
                if (decoded == null || decoded.getWidth() != width || decoded.getHeight() != height) throw invalid("Invalid photo image.");
                if (type.equals("image/jpeg") && decoded.getType() != BufferedImage.TYPE_INT_RGB) {
                    BufferedImage rgb = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
                    Graphics2D graphics = rgb.createGraphics();
                    try { graphics.drawImage(decoded, 0, 0, null); } finally { graphics.dispose(); }
                    decoded = rgb;
                }
                Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName(format);
                if (!writers.hasNext()) throw invalid("Photo format is unsupported.");
                ImageWriter writer = writers.next();
                try (var output = new ByteArrayOutputStream(); ImageOutputStream stream = ImageIO.createImageOutputStream(output)) {
                    writer.setOutput(stream);
                    writer.write(decoded);
                    stream.flush();
                    byte[] clean = output.toByteArray();
                    if (clean.length == 0 || clean.length > 45_000) throw invalid("Photo must be at most 45000 bytes after processing.");
                    return clean;
                } finally { writer.dispose(); }
            } finally { reader.dispose(); }
        } catch (IOException | IndexOutOfBoundsException error) { throw invalid("Invalid photo image."); }
    }
    private static ApiException invalid(String message) { return new ApiException(400, "VALIDATION_ERROR", message); }
}
