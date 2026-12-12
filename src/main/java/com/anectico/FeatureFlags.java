package com.anectico;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BiPredicate;
import java.util.function.LongSupplier;
import org.jspecify.annotations.Nullable;

public final class FeatureFlags {
    static final int PERSON_CACHE_LIMIT = 1000;
    private static final int BODY_LIMIT = 16 << 20;

    private final String endpoint;
    private final String apiKey;
    private final Duration timeout;
    private final HttpTransport transport;
    private final @Nullable BiPredicate<String, Map<String, Object>> exposure;
    private final FlagsEvaluation evaluation;
    private final String projectId;
    private final LongSupplier nanoTime;
    private final Map<String, Set<String>> exposed = new LinkedHashMap<>(16, 0.75f, true);
    private final Object localLock = new Object();
    private final ReentrantLock refreshLock = new ReentrantLock();
    private @Nullable Map<String, Object> snapshot;
    private long validatedAt;
    private boolean retryArmed;
    private long retryAt;
    private int refreshFailures;

    FeatureFlags(String endpoint, String apiKey, Duration timeout, HttpTransport transport,
                 @Nullable BiPredicate<String, Map<String, Object>> exposure, FlagsEvaluation evaluation,
                 String projectId, LongSupplier nanoTime) {
        this.endpoint = AnecticoOptions.stripSlash(endpoint);
        this.apiKey = apiKey;
        this.timeout = timeout;
        this.transport = transport;
        this.exposure = exposure;
        this.evaluation = evaluation;
        this.projectId = projectId;
        this.nanoTime = nanoTime;
    }

    public Decisions decide(String distinctId) {
        return decide(distinctId, DecideOptions.none());
    }

    public Decisions decide(String distinctId, @Nullable DecideOptions options) {
        Ids.text(distinctId, "distinctId");
        DecideOptions effective = options == null ? DecideOptions.none() : options;
        Map<String, String> groups = effective.groups();
        if (effective.inheritsGroups()) {
            ScopeState scope = ScopeState.current();
            groups = scope == null || !distinctId.equals(scope.distinctId()) ? Map.of() : scope.groups();
        }
        Map<String, Object> properties = Json.copyObject(effective.personProperties());
        if (evaluation == FlagsEvaluation.LOCAL) {
            return decideLocal(distinctId, properties);
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("distinct_id", distinctId);
        payload.put("person_properties", properties);
        Map<String, String> cleaned = new LinkedHashMap<>();
        groups.forEach((key, value) -> {
            if (key != null && !key.isEmpty() && value != null && !value.isEmpty()) {
                cleaned.put(key, value);
            }
        });
        if (!cleaned.isEmpty()) {
            payload.put("groups", cleaned);
        }
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Content-Type", "application/json");
        headers.put("X-API-Key", apiKey);
        headers.putAll(Version.HEADERS);
        HttpTransport.Response response = fetch("decide", new HttpTransport.Request("POST",
            URI.create(endpoint + "/api/v1/decide"), headers, Json.write(payload).getBytes(StandardCharsets.UTF_8),
            timeout, BODY_LIMIT));
        if (response.status() != 200) {
            throw new FlagsException("decide: unexpected status " + response.status());
        }
        Object body = parseBody("decide", response.body());
        if (!(body instanceof Map)) {
            throw new FlagsException("decide: response must be an object");
        }
        Map<?, ?> decision = (Map<?, ?>) body;
        Object flags = decision.get("feature_flags");
        Object payloads = decision.get("feature_flag_payloads");
        flags = flags == null ? Map.of() : flags;
        payloads = payloads == null ? Map.of() : payloads;
        if (!(flags instanceof Map) || !(payloads instanceof Map)) {
            throw new FlagsException("decide: invalid flags or payloads");
        }
        Map<String, Object> values = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : ((Map<?, ?>) flags).entrySet()) {
            Object value = entry.getValue();
            if (!(value instanceof Boolean) && !(value instanceof String)) {
                throw new FlagsException("decide: invalid flags or payloads");
            }
            values.put((String) entry.getKey(), value);
        }
        Map<String, Object> payloadValues = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : ((Map<?, ?>) payloads).entrySet()) {
            payloadValues.put((String) entry.getKey(), entry.getValue());
        }
        boolean errors = Boolean.TRUE.equals(decision.get("errors_while_computing_flags"));
        return decisions(distinctId, values, payloadValues, errors, Map.of(), "remote",
            versions(decision.get("feature_flag_versions")));
    }

    private static Map<String, String> versions(Object raw) {
        Map<String, String> versions = new LinkedHashMap<>();
        if (raw instanceof Map) {
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) raw).entrySet()) {
                if (entry.getKey() instanceof String && entry.getValue() instanceof String
                    && !((String) entry.getValue()).isEmpty()) {
                    versions.put((String) entry.getKey(), (String) entry.getValue());
                }
            }
        }
        return versions;
    }

    private Decisions decisions(String distinctId, Map<String, Object> values, Map<String, Object> payloads,
                                boolean errors, Map<String, Object> extra, String mode, Map<String, String> versions) {
        return new Decisions(distinctId, errors, values, payloads,
            (key, value) -> emit(distinctId, key, value, extra, mode, versions.get(key)));
    }

    private HttpTransport.Response fetch(String label, HttpTransport.Request request) {
        try {
            return transport.send(request);
        } catch (IOException exception) {
            throw new FlagsException(label + ": request failed (" + exception.getClass().getSimpleName() + ")",
                exception);
        }
    }

    private static Object parseBody(String label, byte[] raw) {
        if (raw.length > BODY_LIMIT) {
            throw new FlagsException(label + ": response exceeds 16 MiB");
        }
        try {
            return Json.parse(raw);
        } catch (IllegalArgumentException exception) {
            throw new FlagsException(label + ": response is not valid JSON", exception);
        }
    }

    private void emit(String distinctId, String key, Object response, Map<String, Object> extra, String mode,
                      String version) {
        if (exposure == null) {
            return;
        }
        String dedup = key + "\u0000" + (version == null ? "" : version) + "\u0000" + mode + "\u0000"
            + response.getClass().getSimpleName() + "\u0000" + response;
        Set<String> seen;
        synchronized (exposed) {
            seen = exposed.computeIfAbsent(distinctId, ignored -> new HashSet<>());
            while (exposed.size() > PERSON_CACHE_LIMIT) {
                String eldest = exposed.keySet().iterator().next();
                exposed.remove(eldest);
            }
            if (!seen.add(dedup)) {
                return;
            }
        }
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("$feature_flag", key);
        properties.put("$feature_flag_response", response);
        properties.putAll(extra);
        if (version != null) {
            properties.put("$feature_flag_version", version);
        }
        boolean queued;
        try {
            queued = exposure.test(distinctId, properties);
        } catch (RuntimeException exception) {
            queued = false;
        }
        if (!queued) {
            synchronized (exposed) {
                seen.remove(dedup);
            }
        }
    }

    private Decisions decideLocal(String distinctId, Map<String, Object> properties) {
        boolean hadSnapshot;
        synchronized (localLock) {
            hadSnapshot = snapshot != null;
        }
        if (refreshDue()) {
            try {
                refresh();
            } catch (FlagsException exception) {
                if (!hadSnapshot) {
                    throw exception;
                }
            }
        }
        Map<String, Object> current;
        long validated;
        synchronized (localLock) {
            current = snapshot;
            validated = validatedAt;
        }
        if (current == null) {
            throw new FlagsException("local evaluation: snapshot unavailable");
        }
        String version = (String) current.get("snapshot_version");
        long maxAge = (Long) current.get("max_age_seconds");
        if (nanoTime.getAsLong() - validated > TimeUnit.SECONDS.toNanos(maxAge)) {
            throw new FlagsException("local evaluation: snapshot is stale");
        }
        Map<String, Object> values = new LinkedHashMap<>();
        Map<String, Object> payloads = new LinkedHashMap<>();
        boolean errors = false;
        for (Object raw : (List<?>) current.get("flags")) {
            Map<?, ?> flag = (Map<?, ?>) raw;
            LocalEvaluation.Result result = LocalEvaluation.evaluate(flag, distinctId, properties);
            if (result.error() != null) {
                errors = true;
                continue;
            }
            if (result.value() == null) {
                continue;
            }
            values.put((String) flag.get("key"), result.value());
            if (result.payload() != null) {
                payloads.put((String) flag.get("key"), result.payload());
            }
        }
        Map<String, Object> extra = new LinkedHashMap<>();
        extra.put("$feature_flag_evaluation", "local");
        extra.put("$feature_flag_snapshot_version", version);
        return decisions(distinctId, values, payloads, errors, extra, "local",
            versions(current.get("feature_flag_versions")));
    }

    private boolean refreshDue() {
        synchronized (localLock) {
            if (snapshot == null) {
                return true;
            }
            long maxAge = (Long) snapshot.get("max_age_seconds");
            return nanoTime.getAsLong() - validatedAt >= TimeUnit.SECONDS.toNanos(maxAge) / 2;
        }
    }

    private void refresh() {
        refreshLock.lock();
        try {
            if (!refreshDue()) {
                return;
            }
            if (retryArmed && nanoTime.getAsLong() - retryAt < 0) {
                throw new FlagsException("local evaluation: refresh retry back-off");
            }
            try {
                refreshSerialized();
            } catch (FlagsException exception) {
                refreshFailures++;
                retryArmed = true;
                retryAt = nanoTime.getAsLong()
                    + ProductQueue.retryDelayNanos(refreshFailures, 0, ThreadLocalRandom.current().nextDouble());
                throw exception;
            }
            retryArmed = false;
            refreshFailures = 0;
        } finally {
            refreshLock.unlock();
        }
    }

    private void refreshSerialized() {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Accept", "application/json");
        headers.put("X-API-Key", apiKey);
        headers.putAll(Version.HEADERS);
        Map<String, Object> cached;
        synchronized (localLock) {
            cached = snapshot;
        }
        if (cached != null) {
            headers.put("If-None-Match", LocalEvaluation.quoteEtag((String) cached.get("etag")));
        }
        URI uri = URI.create(endpoint + "/api/v1/flags/local-evaluation?project_id="
            + URLEncoder.encode(projectId, StandardCharsets.UTF_8));
        HttpTransport.Response response = fetch("local evaluation",
            new HttpTransport.Request("GET", uri, headers, null, timeout, BODY_LIMIT));
        if (response.status() == 304) {
            synchronized (localLock) {
                if (snapshot == null || !snapshot.get("etag").equals(LocalEvaluation.strongEtag(response.header("ETag")))) {
                    throw new FlagsException("local evaluation: invalid 304 validator");
                }
                validatedAt = nanoTime.getAsLong();
            }
            return;
        }
        if (response.status() != 200) {
            throw new FlagsException("local evaluation: unexpected status " + response.status());
        }
        String length = response.header("Content-Length");
        if (length != null) {
            long declared;
            try {
                declared = Long.parseLong(length.strip());
            } catch (NumberFormatException exception) {
                throw new FlagsException("local evaluation: invalid snapshot Content-Length");
            }
            if (declared < 0 || declared > BODY_LIMIT) {
                throw new FlagsException("local evaluation: snapshot exceeds 16 MiB");
            }
        }
        if (response.body().length > BODY_LIMIT) {
            throw new FlagsException("local evaluation: snapshot exceeds 16 MiB");
        }
        Object candidate;
        try {
            candidate = Json.parse(response.body());
        } catch (IllegalArgumentException exception) {
            throw new FlagsException("local evaluation: snapshot must contain one valid JSON document", exception);
        }
        Map<String, Object> validated = LocalEvaluation.validateSnapshot(candidate, projectId);
        if (!validated.get("etag").equals(LocalEvaluation.strongEtag(response.header("ETag")))) {
            throw new FlagsException("local evaluation: response ETag does not match snapshot");
        }
        synchronized (localLock) {
            snapshot = validated;
            validatedAt = nanoTime.getAsLong();
        }
    }
}
