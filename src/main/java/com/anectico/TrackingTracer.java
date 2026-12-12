package com.anectico;

import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanBuilder;
import io.opentelemetry.api.trace.SpanContext;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.context.Context;
import java.util.concurrent.TimeUnit;

final class TrackingTracer implements Tracer {
    private final Tracer delegate;

    TrackingTracer(Tracer delegate) {
        this.delegate = delegate;
    }

    @Override
    public SpanBuilder spanBuilder(String spanName) {
        return new Builder(delegate.spanBuilder(spanName));
    }

    private static final class Builder implements SpanBuilder {
        private final SpanBuilder delegate;
        private Context parent;
        private boolean noParent;
        private Object operation;

        Builder(SpanBuilder delegate) {
            this.delegate = delegate;
        }

        @Override
        public SpanBuilder setParent(Context context) {
            this.parent = context;
            this.noParent = false;
            delegate.setParent(context);
            return this;
        }

        @Override
        public SpanBuilder setNoParent() {
            this.noParent = true;
            this.parent = null;
            delegate.setNoParent();
            return this;
        }

        @Override
        public SpanBuilder addLink(SpanContext spanContext) {
            delegate.addLink(spanContext);
            return this;
        }

        @Override
        public SpanBuilder addLink(SpanContext spanContext, Attributes attributes) {
            delegate.addLink(spanContext, attributes);
            return this;
        }

        @Override
        public SpanBuilder setAttribute(String key, String value) {
            if (GenAi.OPERATION_NAME.equals(key)) {
                operation = value;
            }
            delegate.setAttribute(key, value);
            return this;
        }

        @Override
        public SpanBuilder setAttribute(String key, long value) {
            if (GenAi.OPERATION_NAME.equals(key)) {
                operation = value;
            }
            delegate.setAttribute(key, value);
            return this;
        }

        @Override
        public SpanBuilder setAttribute(String key, double value) {
            if (GenAi.OPERATION_NAME.equals(key)) {
                operation = value;
            }
            delegate.setAttribute(key, value);
            return this;
        }

        @Override
        public SpanBuilder setAttribute(String key, boolean value) {
            if (GenAi.OPERATION_NAME.equals(key)) {
                operation = value;
            }
            delegate.setAttribute(key, value);
            return this;
        }

        @Override
        public <T> SpanBuilder setAttribute(AttributeKey<T> key, T value) {
            if (key != null && GenAi.OPERATION_NAME.equals(key.getKey())) {
                operation = value;
            }
            delegate.setAttribute(key, value);
            return this;
        }

        @Override
        public SpanBuilder setSpanKind(SpanKind spanKind) {
            delegate.setSpanKind(spanKind);
            return this;
        }

        @Override
        public SpanBuilder setStartTimestamp(long startTimestamp, TimeUnit unit) {
            delegate.setStartTimestamp(startTimestamp, unit);
            return this;
        }

        @Override
        public Span startSpan() {
            Span span = delegate.startSpan();
            Context context = noParent ? null : parent != null ? parent : Context.current();
            AgentRun run = AgentRun.current(context);
            if (run != null) {
                run.track(span, operation);
            }
            return span;
        }
    }
}
