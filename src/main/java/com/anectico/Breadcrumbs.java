package com.anectico;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class Breadcrumbs {
    static final int MAX = 100;
    private final Deque<Map<String, Object>> entries = new ArrayDeque<>();

    synchronized void add(String category, String message, Severity level, Map<String, ?> data) {
        Map<String, Object> crumb = new LinkedHashMap<>();
        crumb.put("timestamp", Instant.now().toString());
        crumb.put("category", category);
        crumb.put("message", message);
        crumb.put("level", level.wireName());
        if (data != null && !data.isEmpty()) {
            try {
                crumb.put("data", Json.copyObject(data));
            } catch (IllegalArgumentException ignored) {
                crumb.remove("data");
            }
        }
        entries.addLast(crumb);
        while (entries.size() > MAX) {
            entries.removeFirst();
        }
    }

    synchronized String drain() {
        List<Map<String, Object>> drained = new ArrayList<>(entries);
        entries.clear();
        return drained.isEmpty() ? "" : Json.write(drained);
    }
}
