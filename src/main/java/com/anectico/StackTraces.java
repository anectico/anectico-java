package com.anectico;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class StackTraces {
    static final int MAX_FRAMES_BYTES = 32 * 1024;
    private static final List<String> NON_APP_PREFIXES = List.of(
        "java.", "javax.", "jakarta.", "jdk.", "sun.", "com.sun.", "kotlin.", "kotlinx.", "scala.", "groovy.",
        "com.anectico.", "io.opentelemetry.", "org.springframework.", "org.apache.", "org.eclipse.", "io.netty.",
        "io.micronaut.", "io.quarkus.", "io.vertx.", "io.undertow.", "io.grpc.", "com.google.", "com.fasterxml.",
        "org.hibernate.", "org.slf4j.", "ch.qos.logback.", "reactor.", "io.reactivex.", "rx.", "okhttp3.", "okio.",
        "org.junit.", "org.glassfish.", "com.zaxxer.", "org.postgresql.", "com.mysql.", "org.jboss.",
        "io.dropwizard.", "org.aspectj.", "net.bytebuddy.", "feign.", "retrofit2.", "io.micrometer.");

    private StackTraces() {
    }

    static String format(Throwable error, int maxFrames) {
        StringBuilder out = new StringBuilder();
        Set<Throwable> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        Throwable current = error;
        boolean first = true;
        while (current != null && seen.add(current)) {
            if (!first) {
                out.append("Caused by: ");
            }
            out.append(current).append('\n');
            StackTraceElement[] frames = current.getStackTrace();
            int shown = maxFrames > 0 ? Math.min(frames.length, maxFrames) : frames.length;
            for (int index = 0; index < shown; index++) {
                out.append("\tat ").append(frames[index]).append('\n');
            }
            if (shown < frames.length) {
                out.append("\t... ").append(frames.length - shown).append(" more\n");
            }
            first = false;
            current = current.getCause();
        }
        return out.toString();
    }

    static String current(int skip, int maxFrames) {
        StackTraceElement[] frames = new Throwable().getStackTrace();
        StringBuilder out = new StringBuilder();
        int start = Math.min(skip, frames.length);
        int end = maxFrames > 0 ? Math.min(frames.length, start + maxFrames) : frames.length;
        for (int index = start; index < end; index++) {
            out.append(frames[index].getClassName()).append('.').append(frames[index].getMethodName()).append('\n');
            out.append('\t').append(filename(frames[index])).append(':').append(Math.max(frames[index].getLineNumber(), 0))
                .append('\n');
        }
        return out.toString();
    }

    static String framesJson(Throwable error, List<String> inAppPackages) {
        StringBuilder out = new StringBuilder("[");
        int size = 2;
        boolean any = false;
        for (StackTraceElement frame : error.getStackTrace()) {
            String filename = filename(frame);
            String function = frame.getClassName() + "." + frame.getMethodName();
            if (!Ids.wellFormed(filename) || !Ids.wellFormed(function)) {
                continue;
            }
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("filename", filename);
            entry.put("function", function);
            entry.put("lineno", Math.max(frame.getLineNumber(), 0));
            entry.put("colno", 0);
            entry.put("in_app", inApp(frame, inAppPackages));
            String encoded = Json.write(entry);
            int added = encoded.getBytes(StandardCharsets.UTF_8).length + (any ? 1 : 0);
            if (size + added > MAX_FRAMES_BYTES) {
                break;
            }
            if (any) {
                out.append(',');
            }
            out.append(encoded);
            size += added;
            any = true;
        }
        return any ? out.append(']').toString() : "";
    }

    static String filename(StackTraceElement frame) {
        String file = frame.getFileName();
        String className = frame.getClassName();
        int dot = className.lastIndexOf('.');
        String directory = dot < 0 ? "" : className.substring(0, dot).replace('.', '/') + "/";
        if (file == null || file.isEmpty()) {
            String simple = dot < 0 ? className : className.substring(dot + 1);
            int nested = simple.indexOf('$');
            file = (nested < 0 ? simple : simple.substring(0, nested)) + ".java";
        }
        return directory + file;
    }

    static boolean inApp(StackTraceElement frame, List<String> inAppPackages) {
        String className = frame.getClassName();
        String module = frame.getModuleName();
        if (module != null && (module.startsWith("java.") || module.startsWith("jdk."))) {
            return false;
        }
        if (!inAppPackages.isEmpty()) {
            for (String name : inAppPackages) {
                String prefix = name.endsWith(".") ? name : name + ".";
                if (className.startsWith(prefix) || className.equals(name)) {
                    return true;
                }
            }
            return false;
        }
        for (String prefix : NON_APP_PREFIXES) {
            if (className.startsWith(prefix)) {
                return false;
            }
        }
        return true;
    }
}
