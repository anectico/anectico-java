package com.anectico;

public class AnecticoException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    protected AnecticoException(String message) {
        super(message);
    }

    protected AnecticoException(String message, Throwable cause) {
        super(message, cause);
    }
}
