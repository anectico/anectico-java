package com.anectico;

import com.anectico.experimental.ContextAssembly;
import com.anectico.experimental.ContextCompaction;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanContext;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.context.Context;
import io.opentelemetry.context.ContextKey;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

public final class AgentRun {
    static final ContextKey<AgentRun> KEY = ContextKey.named("anectico.agent_run");
    private static final Pattern REASON = Pattern.compile("^[a-z][a-z0-9_]{0,63}$");
    private static final Pattern TARGET = Pattern.compile("^[A-Za-z0-9._:/-]{1,128}$");
    private static final Pattern CODE = Pattern.compile("^[A-Za-z0-9._:/-]{1,64}$");

    private final @Nullable Span span;
    private final io.opentelemetry.context.@Nullable Scope attached;
    private final @Nullable Thread owner;
    private final Set<String> modelSpans = ConcurrentHashMap.newKeySet();
    private final Object lock = new Object();
    private boolean ended;

    AgentRun(@Nullable Span span) {
        this.span = span;
        if (span == null) {
            this.attached = null;
            this.owner = null;
        } else {
            this.attached = Context.current().with(span).with(KEY, this).makeCurrent();
            this.owner = Thread.currentThread();
        }
    }

    static @Nullable AgentRun current(@Nullable Context context) {
        return context == null ? null : context.get(KEY);
    }

    void track(Span model, Object operation) {
        SpanContext context = model.getSpanContext();
        if (operation instanceof String && ContextAttributes.MODEL_OPERATIONS.contains(operation) && context.isValid()) {
            modelSpans.add(context.getTraceId() + ":" + context.getSpanId());
        }
    }

    public void recordHandoff(String target) {
        recordHandoff(target, null);
    }

    public void recordHandoff(String target, @Nullable String reason) {
        synchronized (lock) {
            requireOpen();
            String trimmedTarget = target == null ? "" : target.strip();
            if (!TARGET.matcher(trimmedTarget).matches()) {
                throw new IllegalArgumentException("invalid agent handoff target");
            }
            String trimmedReason = reason == null ? "" : reason.strip().toLowerCase(Locale.ROOT);
            if (!trimmedReason.isEmpty() && !REASON.matcher(trimmedReason).matches()) {
                throw new IllegalArgumentException("invalid agent handoff reason code");
            }
            if (span == null) {
                return;
            }
            span.setAttribute(GenAi.HANDOFF_TARGET, trimmedTarget);
            if (!trimmedReason.isEmpty()) {
                span.setAttribute(GenAi.HANDOFF_REASON, trimmedReason);
            }
        }
    }

    public void recordGuardrail(GuardrailDecision guardrail) {
        List<String[]> attributes = guardrailAttributes(guardrail);
        synchronized (lock) {
            requireOpen();
            if (span == null) {
                return;
            }
            for (String[] pair : attributes) {
                span.setAttribute(pair[0], pair[1]);
            }
        }
    }

    private static List<String[]> guardrailAttributes(GuardrailDecision guardrail) {
        String name = guardrail.name() == null ? "" : guardrail.name().strip();
        if (!TARGET.matcher(name).matches()) {
            throw new IllegalArgumentException("invalid guardrail name");
        }
        List<String[]> attributes = new ArrayList<>();
        attributes.add(new String[] {GenAi.GUARDRAIL_NAME, name});
        optional(attributes, GenAi.GUARDRAIL_RESULT, guardrail.result(), CODE, "result");
        optional(attributes, GenAi.GUARDRAIL_FINDING_CLASS, guardrail.findingClass(), CODE, "finding class");
        optional(attributes, GenAi.POLICY_ID, guardrail.policyId(), TARGET, "policy id");
        optional(attributes, GenAi.POLICY_VERSION, guardrail.policyVersion(), CODE, "policy version");
        if (guardrail.decision() != null) {
            attributes.add(new String[] {GenAi.POLICY_DECISION, guardrail.decision().wireName()});
        }
        return attributes;
    }

    private static void optional(List<String[]> attributes, String key, @Nullable String raw, Pattern pattern,
                                 String label) {
        String value = raw == null ? "" : raw.strip();
        if (value.isEmpty()) {
            return;
        }
        if (!pattern.matcher(value).matches()) {
            throw new IllegalArgumentException("invalid guardrail " + label);
        }
        attributes.add(new String[] {key, value});
    }

    void recordContextAssembly(ContextAssembly value) {
        addContextEvent(ContextAttributes.ASSEMBLY_EVENT, ContextAttributes.assembly(value));
    }

    void recordContextCompaction(ContextCompaction value) {
        addContextEvent(ContextAttributes.COMPACTION_EVENT, ContextAttributes.compaction(value));
    }

    void recordContextCache(ContextCache value) {
        addContextEvent(ContextAttributes.CACHE_EVENT, ContextAttributes.cache(value));
    }

    private void addContextEvent(String name, Attributes attributes) {
        synchronized (lock) {
            requireOpen();
            if (span == null) {
                return;
            }
            activeModelSpan().addEvent(name, attributes);
        }
    }

    private Span activeModelSpan() {
        Span current = Span.current();
        if (!current.isRecording() || (span != null && current.getSpanContext().equals(span.getSpanContext()))) {
            throw new IllegalStateException("context event requires an active model span");
        }
        if (span != null) {
            SpanContext run = span.getSpanContext();
            SpanContext model = current.getSpanContext();
            if (run.isValid() && model.isValid() && !run.getTraceId().equals(model.getTraceId())) {
                throw new IllegalStateException("context event requires an active model span in this run");
            }
        }
        SpanContext model = current.getSpanContext();
        if (!model.isValid() || !modelSpans.contains(model.getTraceId() + ":" + model.getSpanId())) {
            throw new IllegalStateException("context event requires an active model span tracked by the SDK");
        }
        return current;
    }

    private void requireOpen() {
        if (ended) {
            throw new IllegalStateException("agent run already ended");
        }
    }

    public void end() {
        end(AgentRunTerminalStatus.COMPLETED, null);
    }

    public void end(AgentRunTerminalStatus status) {
        end(status, null);
    }

    public void end(AgentRunTerminalStatus status, @Nullable String terminalReason) {
        synchronized (lock) {
            if (ended) {
                return;
            }
            if (status == null) {
                throw new IllegalArgumentException("invalid agent-run terminal status");
            }
            String reason = (terminalReason == null || terminalReason.isEmpty() ? status.defaultReason() : terminalReason)
                .strip().toLowerCase(Locale.ROOT);
            if (!REASON.matcher(reason).matches()) {
                throw new IllegalArgumentException("invalid agent-run terminal reason code");
            }
            ended = true;
            if (span == null) {
                return;
            }
            span.setAttribute(GenAi.RUN_STATUS, status.wireName());
            span.setAttribute(GenAi.RUN_TERMINAL_REASON, reason);
            if (status == AgentRunTerminalStatus.COMPLETED) {
                span.setStatus(StatusCode.OK);
            } else if (status == AgentRunTerminalStatus.FAILED || status == AgentRunTerminalStatus.TIMED_OUT) {
                span.setStatus(StatusCode.ERROR, status.wireName());
            }
            span.end();
            if (attached != null && Thread.currentThread() == owner) {
                attached.close();
            }
        }
    }

    public boolean isEnded() {
        synchronized (lock) {
            return ended;
        }
    }
}
