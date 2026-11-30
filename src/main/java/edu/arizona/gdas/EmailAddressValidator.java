package edu.arizona.gdas;

final class EmailAddressValidator {
    private EmailAddressValidator() {}

    static boolean isValid(String email) {
        int at = email.indexOf('@');
        int dot = email.indexOf('.', at + 1);
        if (at <= 0 || at != email.lastIndexOf('@') || dot <= at + 1 || dot == email.length() - 1) {
            return false;
        }
        for (int i = 0; i < email.length(); i++) {
            char character = email.charAt(i);
            if (character == ' ' || character == '\t' || character == '\n'
                || character == '\u000B' || character == '\f' || character == '\r') {
                return false;
            }
        }
        return true;
    }
}

