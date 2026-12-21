package iti.iwish.server.features.profile;

import iti.iwish.server.common.http.ApiException;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ProfileValidationTest {
    @Test void displayNamePhoneAndDateBounds() {
        assertEquals("سارة", ProfileService.displayName("  سارة  "));
        assertEquals("+20 (100) 123-4567", ProfileService.phone(" +20 (100) 123-4567 "));
        assertNull(ProfileService.phone("   "));
        assertEquals("2000-02-29", ProfileService.birthDate("2000-02-29").toString());
        assertEquals("1900-01-01", ProfileService.birthDate("1900-01-01").toString());
        assertThrows(ApiException.class, () -> ProfileService.displayName("bad\nname"));
        assertThrows(ApiException.class, () -> ProfileService.displayName("x".repeat(81)));
        assertThrows(ApiException.class, () -> ProfileService.phone("123456"));
        assertThrows(ApiException.class, () -> ProfileService.phone("1234567890123456"));
        assertThrows(ApiException.class, () -> ProfileService.phone("1234567\n"));
        assertThrows(ApiException.class, () -> ProfileService.phone("++1234567"));
        assertThrows(ApiException.class, () -> ProfileService.birthDate("2001-02-29"));
        assertThrows(ApiException.class, () -> ProfileService.birthDate("1899-12-31"));
        assertThrows(ApiException.class, () -> ProfileService.birthDate("2999-01-01"));
    }

    @Test void imageFormatDimensionsAndDecodedPayloadAreChecked() throws Exception {
        byte[] small = image(2, 2);
        byte[] clean = ProfileService.cleanImage("image/png", small);
        assertTrue(clean.length > 0);
        assertEquals(2, ImageIO.read(new java.io.ByteArrayInputStream(clean)).getWidth());
        assertThrows(ApiException.class, () -> ProfileService.cleanImage("image/jpeg", small));
        assertThrows(ApiException.class, () -> ProfileService.cleanImage("image/png", new byte[]{1, 2, 3}));
        assertThrows(ApiException.class, () -> ProfileService.cleanImage("image/png", image(513, 1)));
    }

    private static byte[] image(int width, int height) throws Exception {
        var output = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB), "png", output);
        return output.toByteArray();
    }
}
