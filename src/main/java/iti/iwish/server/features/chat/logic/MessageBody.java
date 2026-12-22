package iti.iwish.server.features.chat.logic;

/** Rules for a message's text: plain text, 1-2000 characters, something visible, line breaks and tabs allowed. */
public final class MessageBody {

    public static final int MAX_LENGTH = 2000;

    private MessageBody() {}

    /** Removes spaces around the text and checks it, or throws 400 VALIDATION_ERROR. */
    public static String clean(String text) {
        String body = text.strip();
        requireValidLength(body);
        requireNoControlCharacters(body);
        requireSomethingVisible(body);
        return body;
    }

    /** Counts real characters (code points), so an emoji counts as one. */
    private static void requireValidLength(String body) {
        int length = body.codePointCount(0, body.length());
        if (length < 1 || length > MAX_LENGTH) {
            throw ChatErrors.invalid("body must contain 1–" + MAX_LENGTH + " characters.");
        }
    }

    private static void requireNoControlCharacters(String body) {
        if (body.codePoints().anyMatch(MessageBody::isForbiddenControl)) {
            throw ChatErrors.invalid("body can't contain control characters.");
        }
    }

    /** Only non-breaking spaces or zero-width characters would show as an empty bubble. */
    private static void requireSomethingVisible(String body) {
        if (body.codePoints().allMatch(MessageBody::isInvisible)) {
            throw ChatErrors.invalid("body must contain visible text.");
        }
    }

    private static boolean isInvisible(int character) {
        return Character.isWhitespace(character) || Character.isSpaceChar(character)
                || Character.getType(character) == Character.FORMAT;
    }

    private static boolean isForbiddenControl(int character) {
        boolean allowedWhitespace = character == '\n' || character == '\r' || character == '\t';
        return Character.isISOControl(character) && !allowedWhitespace;
    }
}
