package dev.achievement.app.service;

public final class ValidationException extends RuntimeException {
    public ValidationException(String message) {
        super(message);
    }
}
