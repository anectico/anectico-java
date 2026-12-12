package com.anectico;

public final class FlagsException extends AnecticoException {
    private static final long serialVersionUID = 1L;

    public FlagsException(String message) {
        super(message);
    }

    public FlagsException(String message, Throwable cause) {
        super(message, cause);
    }
}
