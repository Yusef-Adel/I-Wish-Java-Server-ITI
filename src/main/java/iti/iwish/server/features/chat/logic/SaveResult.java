package iti.iwish.server.features.chat.logic;

/** What a save returned, and whether it made a new row (201) or found the existing one (200). */
public record SaveResult<T>(T value, boolean created) {

    public static <T> SaveResult<T> created(T value) {
        return new SaveResult<>(value, true);
    }

    public static <T> SaveResult<T> existing(T value) {
        return new SaveResult<>(value, false);
    }
}
