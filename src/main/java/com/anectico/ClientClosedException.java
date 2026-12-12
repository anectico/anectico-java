package com.anectico;

public final class ClientClosedException extends AnecticoException {
    private static final long serialVersionUID = 1L;

    public ClientClosedException(String message) {
        super(message);
    }
}
