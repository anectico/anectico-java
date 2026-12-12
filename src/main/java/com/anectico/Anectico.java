package com.anectico;

public final class Anectico {
    public static final String SDK_NAME = Version.SDK_NAME;
    public static final String VERSION = Version.VERSION;
    private static final Object LOCK = new Object();
    private static AnecticoClient current;

    private Anectico() {
    }

    public static AnecticoClient configure(AnecticoOptions options) {
        AnecticoClient client = new AnecticoClient(options);
        AnecticoClient previous;
        synchronized (LOCK) {
            previous = current;
            current = client;
        }
        if (previous != null) {
            previous.shutdown();
        }
        return client;
    }

    public static AnecticoClient client() {
        synchronized (LOCK) {
            if (current == null) {
                throw new ConfigurationException("call Anectico.configure(options) first");
            }
            return current;
        }
    }

    public static boolean isConfigured() {
        synchronized (LOCK) {
            return current != null;
        }
    }

    static void forget(AnecticoClient client) {
        synchronized (LOCK) {
            if (current == client) {
                current = null;
            }
        }
    }
}
