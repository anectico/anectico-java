package com.anectico;

import com.anectico.experimental.ContextAssembly;
import com.anectico.experimental.ContextCompaction;
import com.anectico.experimental.ContextSource;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.common.AttributesBuilder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

final class ContextAttributes {
    static final String ASSEMBLY_EVENT = "anectico.context.assembly";
    static final String COMPACTION_EVENT = "anectico.context.compaction";
    static final String CACHE_EVENT = "anectico.context.cache";
    static final Set<String> MODEL_OPERATIONS = Set.of(
        "chat", "text_completion", "generate_content", "embeddings", "fetch_response");
    private static final int MAX_SOURCES = 64;
    private static final int MAX_SOURCES_BYTES = 8 * 1024;
    private static final long MAX_UINT16 = (1L << 16) - 1;
    private static final long MAX_UINT32 = (1L << 32) - 1;
    private static final Pattern IDENTIFIER = Pattern.compile("^[A-Za-z0-9._:/-]{1,128}$");
    private static final Pattern CODE = Pattern.compile("^[A-Za-z0-9._:/-]{1,64}$");
    private static final Pattern SHA256 = Pattern.compile("^[A-Fa-f0-9]{64}$");
    private static final Pattern LOWER_SHA256 = Pattern.compile("^[a-f0-9]{64}$");
    private static final Set<String> SOURCE_KINDS = Set.of(
        "system", "developer", "user", "history", "retrieved", "memory", "tool_result", "file", "skill", "summary");
    private static final Set<String> SENSITIVITIES = Set.of(
        "public", "internal", "confidential", "restricted", "unspecified");
    private static final Set<String> VISIBILITIES = Set.of("included", "excluded", "truncated");
    private static final Set<String> OVERFLOWS = Set.of("none", "truncated", "dropped");
    private static final Set<String> TRIGGERS = Set.of("token_threshold", "turn_threshold", "manual", "cache_expiry");
    private static final Set<String> STRATEGIES = Set.of("summarize", "drop_oldest", "drop_tool_results", "dedup");

    private ContextAttributes() {
    }

    private static boolean blank(String value) {
        return value == null || value.isEmpty();
    }

    private static boolean matches(Pattern pattern, String value) {
        return value != null && pattern.matcher(value).matches();
    }

    private static void bounded(long value, long maximum, String label) {
        if (value < 0 || value > maximum) {
            throw new IllegalArgumentException("context " + label + " must be an integer from 0 to " + maximum);
        }
    }

    private static void source(ContextSource source, int index) {
        if (source == null || !SOURCE_KINDS.contains(source.kind())) {
            throw new IllegalArgumentException("invalid context source " + index + " kind");
        }
        if (!matches(IDENTIFIER, source.id())) {
            throw new IllegalArgumentException("invalid context source " + index + " id");
        }
        if (!blank(source.version()) && !matches(CODE, source.version())) {
            throw new IllegalArgumentException("invalid context source " + index + " version");
        }
        if (!blank(source.sha256()) && !matches(SHA256, source.sha256())) {
            throw new IllegalArgumentException("invalid context source " + index + " sha256");
        }
        if (!blank(source.owner()) && !matches(CODE, source.owner())) {
            throw new IllegalArgumentException("invalid context source " + index + " owner");
        }
        if (!SENSITIVITIES.contains(source.sensitivity())) {
            throw new IllegalArgumentException("invalid context source " + index + " sensitivity");
        }
        bounded(source.tokens(), MAX_UINT32, "source " + index + " tokens");
        bounded(source.position(), MAX_UINT16, "source " + index + " position");
        if (!VISIBILITIES.contains(source.visibility())) {
            throw new IllegalArgumentException("invalid context source " + index + " visibility");
        }
        if (!blank(source.reason()) && !matches(CODE, source.reason())) {
            throw new IllegalArgumentException("invalid context source " + index + " reason");
        }
        if (source.kind().equals("memory") && !matches(LOWER_SHA256, source.id())) {
            throw new IllegalArgumentException("context source " + index + " memory id must be a memory item key");
        }
    }

    static String assemblySha256(List<ContextSource> sources) {
        List<ContextSource> ordered = new ArrayList<>(sources);
        ordered.sort(Comparator.comparingLong(ContextSource::position));
        StringBuilder preimage = new StringBuilder();
        for (ContextSource source : ordered) {
            preimage.append(source.position()).append('\t').append(source.id()).append('\t')
                .append(source.visibility()).append('\n');
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(preimage.toString().getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte item : digest) {
                hex.append(String.format("%02x", item));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    static Attributes assembly(ContextAssembly value) {
        bounded(value.budgetTokens(), MAX_UINT32, "assembly budget tokens");
        bounded(value.reservedOutputTokens(), MAX_UINT32, "assembly reserved output tokens");
        bounded(value.assembledTokens(), MAX_UINT32, "assembly assembled tokens");
        if (!OVERFLOWS.contains(value.overflow())) {
            throw new IllegalArgumentException("invalid context assembly overflow");
        }
        if (value.sources().size() > MAX_SOURCES) {
            throw new IllegalArgumentException("context assembly has more than " + MAX_SOURCES + " sources");
        }
        for (int index = 0; index < value.sources().size(); index++) {
            source(value.sources().get(index), index);
        }
        String digest = assemblySha256(value.sources());
        if (!blank(value.assemblySha256()) && !value.assemblySha256().equals(digest)) {
            throw new IllegalArgumentException("context assembly sha256 does not match sources");
        }
        List<Map<String, Object>> encoded = new ArrayList<>();
        for (ContextSource source : value.sources()) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("kind", source.kind());
            entry.put("id", source.id());
            putOptional(entry, "version", source.version());
            putOptional(entry, "sha256", source.sha256());
            putOptional(entry, "owner", source.owner());
            entry.put("sensitivity", source.sensitivity());
            entry.put("tokens", source.tokens());
            entry.put("position", source.position());
            entry.put("visibility", source.visibility());
            putOptional(entry, "reason", source.reason());
            encoded.add(entry);
        }
        String sources = Json.write(encoded);
        if (sources.getBytes(StandardCharsets.UTF_8).length > MAX_SOURCES_BYTES) {
            throw new IllegalArgumentException("context sources JSON exceeds " + MAX_SOURCES_BYTES + " bytes");
        }
        return Attributes.builder()
            .put("anectico.context.budget_tokens", value.budgetTokens())
            .put("anectico.context.reserved_output_tokens", value.reservedOutputTokens())
            .put("anectico.context.assembled_tokens", value.assembledTokens())
            .put("anectico.context.overflow", value.overflow())
            .put("anectico.context.assembly_sha256", digest)
            .put("anectico.context.sources", sources)
            .build();
    }

    private static void putOptional(Map<String, Object> entry, String key, String value) {
        if (!blank(value)) {
            entry.put(key, value);
        }
    }

    static Attributes compaction(ContextCompaction value) {
        if (!TRIGGERS.contains(value.trigger())) {
            throw new IllegalArgumentException("invalid context compaction trigger");
        }
        if (!STRATEGIES.contains(value.strategy())) {
            throw new IllegalArgumentException("invalid context compaction strategy");
        }
        bounded(value.thresholdTokens(), MAX_UINT32, "compaction threshold tokens");
        bounded(value.retainedOverlapTokens(), MAX_UINT32, "compaction retained overlap tokens");
        bounded(value.beforeTokens(), MAX_UINT32, "compaction before tokens");
        bounded(value.afterTokens(), MAX_UINT32, "compaction after tokens");
        if (value.afterTokens() > value.beforeTokens()) {
            throw new IllegalArgumentException("context compaction after tokens cannot exceed before tokens");
        }
        if (!blank(value.summarizerModel()) && !matches(IDENTIFIER, value.summarizerModel())) {
            throw new IllegalArgumentException("invalid context compaction summarizer model");
        }
        if (!blank(value.summarizerVersion()) && !matches(CODE, value.summarizerVersion())) {
            throw new IllegalArgumentException("invalid context compaction summarizer version");
        }
        if (!matches(SHA256, value.beforeSha256()) || !matches(SHA256, value.afterSha256())) {
            throw new IllegalArgumentException("invalid context compaction sha256");
        }
        if (value.removedSourceIds().size() > MAX_SOURCES) {
            throw new IllegalArgumentException("context compaction has more than " + MAX_SOURCES + " removed source ids");
        }
        for (int index = 0; index < value.removedSourceIds().size(); index++) {
            if (!matches(IDENTIFIER, value.removedSourceIds().get(index))) {
                throw new IllegalArgumentException("invalid context compaction removed source id " + index);
            }
        }
        String removed = Json.write(value.removedSourceIds());
        if (removed.getBytes(StandardCharsets.UTF_8).length > MAX_SOURCES_BYTES) {
            throw new IllegalArgumentException("removed context source ids JSON exceeds " + MAX_SOURCES_BYTES + " bytes");
        }
        AttributesBuilder builder = Attributes.builder()
            .put("anectico.context.compaction.trigger", value.trigger())
            .put("anectico.context.compaction.strategy", value.strategy())
            .put("anectico.context.compaction.threshold_tokens", value.thresholdTokens())
            .put("anectico.context.compaction.retained_overlap_tokens", value.retainedOverlapTokens())
            .put("anectico.context.compaction.before_tokens", value.beforeTokens())
            .put("anectico.context.compaction.after_tokens", value.afterTokens())
            .put("anectico.context.compaction.before_sha256", value.beforeSha256())
            .put("anectico.context.compaction.after_sha256", value.afterSha256())
            .put("anectico.context.compaction.removed_source_ids", removed);
        if (!blank(value.summarizerModel())) {
            builder.put("anectico.context.compaction.summarizer_model", value.summarizerModel());
        }
        if (!blank(value.summarizerVersion())) {
            builder.put("anectico.context.compaction.summarizer_version", value.summarizerVersion());
        }
        return builder.build();
    }

    static Attributes cache(ContextCache value) {
        if (value.provider() == null) {
            throw new IllegalArgumentException("invalid context cache provider");
        }
        if (!blank(value.keySha256()) && !matches(SHA256, value.keySha256())) {
            throw new IllegalArgumentException("invalid context cache key sha256");
        }
        if (!blank(value.configVersion()) && !matches(CODE, value.configVersion())) {
            throw new IllegalArgumentException("invalid context cache config version");
        }
        if (value.outcome() == null) {
            throw new IllegalArgumentException("invalid context cache outcome");
        }
        Long latencyMs = null;
        if (value.latencySaved() != null) {
            if (value.latencySaved().isNegative()) {
                throw new IllegalArgumentException("invalid context cache latency saved");
            }
            latencyMs = value.latencySaved().toMillis();
        }
        Long ttlSeconds = null;
        if (value.ttl() != null) {
            if (value.ttl().isNegative()) {
                throw new IllegalArgumentException("invalid context cache ttl");
            }
            ttlSeconds = value.ttl().getSeconds();
            bounded(ttlSeconds, MAX_UINT32, "cache ttl seconds");
        }
        if (value.reusedTokens() != null) {
            bounded(value.reusedTokens(), MAX_UINT32, "cache reused tokens");
        }
        if (latencyMs != null) {
            bounded(latencyMs, MAX_UINT32, "cache latency saved ms");
        }
        Long costSavedNanos = null;
        if (value.costSavedUsd() != null) {
            double usd = value.costSavedUsd();
            if (!Double.isFinite(usd) || usd < 0 || usd * 1_000_000_000d >= Long.MAX_VALUE) {
                throw new IllegalArgumentException("invalid context cache cost saved");
            }
            costSavedNanos = Math.round(usd * 1_000_000_000d);
        }
        AttributesBuilder builder = Attributes.builder()
            .put("anectico.context.cache.provider", value.provider().wireName())
            .put("anectico.context.cache.outcome", value.outcome().wireName());
        if (!blank(value.keySha256())) {
            builder.put("anectico.context.cache.key_sha256", value.keySha256());
        }
        if (!blank(value.configVersion())) {
            builder.put("anectico.context.cache.config_version", value.configVersion());
        }
        if (ttlSeconds != null) {
            builder.put("anectico.context.cache.ttl_seconds", ttlSeconds);
        }
        if (value.reusedTokens() != null) {
            builder.put("anectico.context.cache.reused_tokens", value.reusedTokens());
        }
        if (latencyMs != null) {
            builder.put("anectico.context.cache.latency_saved_ms", latencyMs);
        }
        if (costSavedNanos != null) {
            builder.put("anectico.context.cache.cost_saved_nanos", costSavedNanos);
        }
        return builder.build();
    }
}
