package com.anectico;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;
import java.util.function.DoubleSupplier;
import java.util.function.LongSupplier;

final class ProductQueue {
    static final String CAPTURE_PATH = "/api/v1/capture";
    static final int MAX_BATCH = 100;
    static final int MAX_REQUEST_BYTES = 1 << 20;
    static final int MAX_QUEUE = 10_000;
    static final int UNREACHABLE_AFTER_FAILURES = 5;
    private static final byte[] PREFIX = "{\"events\": [".getBytes(StandardCharsets.UTF_8);
    private static final byte[] SEPARATOR = ", ".getBytes(StandardCharsets.UTF_8);
    private static final byte[] SUFFIX = "]}".getBytes(StandardCharsets.UTF_8);
    private static final int ENVELOPE = PREFIX.length + SUFFIX.length;
    private static final long MIN_RETRY_NANOS = TimeUnit.SECONDS.toNanos(1);
    private static final long MAX_RETRY_NANOS = TimeUnit.SECONDS.toNanos(60);
    private static final int MAX_RETRY_SHIFT = 6;
    private static final Map<Integer, String> DROP_REASONS = Map.of(
        0, DeliveryErrorReason.QUEUE_OVERFLOW,
        400, DeliveryErrorReason.BAD_REQUEST,
        401, DeliveryErrorReason.UNAUTHORIZED,
        403, DeliveryErrorReason.FORBIDDEN,
        404, DeliveryErrorReason.NOT_FOUND,
        413, DeliveryErrorReason.PAYLOAD_TOO_LARGE,
        422, DeliveryErrorReason.UNPROCESSABLE);

    static final class Event {
        final String name;
        final String messageId;
        final byte[] json;
        boolean retrying;

        Event(String name, String messageId, String json) {
            this.name = name;
            this.messageId = messageId;
            this.json = json.getBytes(StandardCharsets.UTF_8);
        }
    }

    private record Attempt(boolean retryPending, int accepted, List<Integer> retryIndices) {
    }

    private final URI url;
    private final String apiKey;
    private final long flushIntervalNanos;
    private final Duration timeout;
    private final HttpTransport transport;
    private final Consumer<DeliveryError> onDeliveryError;
    private final Consumer<EventOutcome> onEventOutcome;
    private final LongSupplier nanoTime;
    private final Diagnostics log;

    private final Object lock = new Object();
    private final Object wakeMonitor = new Object();
    private final ReentrantLock flushLock = new ReentrantLock();
    private final ReentrantLock stopLock = new ReentrantLock();
    private final Set<Event> pending = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Deque<EventOutcome> outcomes = new ArrayDeque<>();
    private final Deque<DeliveryError> deliveryErrors = new ArrayDeque<>();
    private boolean dispatchingOutcomes;
    private List<Event> buffer = new ArrayList<>();
    private boolean closed;
    private boolean ended;
    private boolean disabled;
    private FlushResult finalResult;
    private long recorded;
    private long delivered;
    private long dropped;
    private long retryAfterUntil;
    private boolean retryArmed;
    private int retryFailures;
    private int transportFailures;
    private final DoubleSupplier jitter = () -> ThreadLocalRandom.current().nextDouble();
    private volatile boolean stopping;
    private boolean wakeRequested;
    private Thread worker;
    private Thread shutdownHook;
    private boolean hookTried;

    ProductQueue(String endpoint, String apiKey, Duration flushInterval, Duration timeout, HttpTransport transport,
                 Consumer<DeliveryError> onDeliveryError, Consumer<EventOutcome> onEventOutcome, LongSupplier nanoTime,
                 Diagnostics log) {
        this.url = URI.create(AnecticoOptions.stripSlash(endpoint) + CAPTURE_PATH);
        this.apiKey = apiKey;
        this.flushIntervalNanos = flushInterval.toNanos();
        this.timeout = timeout;
        this.transport = transport;
        this.onDeliveryError = onDeliveryError;
        this.onEventOutcome = onEventOutcome;
        this.nanoTime = nanoTime;
        this.log = log;
    }

    boolean disabled() {
        synchronized (lock) {
            return disabled;
        }
    }

    void enqueue(Event event) {
        List<Event> removed;
        boolean wake;
        synchronized (lock) {
            if (closed) {
                throw new ClientClosedException("the client is shut down");
            }
            pending.add(event);
            buffer.add(event);
            recorded++;
            int overflow = Math.max(buffer.size() - MAX_QUEUE, 0);
            removed = new ArrayList<>(buffer.subList(0, overflow));
            if (overflow > 0) {
                buffer.subList(0, overflow).clear();
            }
            wake = buffer.size() >= MAX_BATCH;
            ensureWorker();
        }
        if (!removed.isEmpty()) {
            discardOutcomes(removed, DeliveryErrorReason.QUEUE_OVERFLOW);
            reportDrop(0, removed.size(), null);
            deliverErrors();
        }
        if (wake) {
            wake();
        }
    }

    private void ensureWorker() {
        if (worker != null) {
            return;
        }
        Thread thread = new Thread(this::run, "anectico-analytics");
        thread.setDaemon(true);
        worker = thread;
        thread.start();
        if (shutdownHook == null && !hookTried) {
            hookTried = true;
            shutdownHook = new Thread(this::stopAtExit, "anectico-analytics-shutdown");
            try {
                Runtime.getRuntime().addShutdownHook(shutdownHook);
            } catch (IllegalStateException | SecurityException exception) {
                shutdownHook = null;
            }
        }
    }

    FlushResult flush() {
        return flush(-1);
    }

    FlushResult flush(Duration timeout) {
        return flush(nanoTime.getAsLong() + timeout.toNanos());
    }

    private FlushResult flush(long deadline) {
        FlushResult result;
        long before;
        try {
            result = flushInternal(deadline, false);
            synchronized (lock) {
                before = dropped;
            }
        } finally {
            deliverErrors();
        }
        synchronized (lock) {
            if (ended) {
                return result;
            }
            return new FlushResult(result.accepted(), result.dropped() + (int) (dropped - before), buffer.size());
        }
    }

    private FlushResult flushInternal(long deadline, boolean last) {
        if (deadline < 0) {
            flushLock.lock();
        } else {
            boolean acquired;
            try {
                acquired = flushLock.tryLock(Math.max(deadline - nanoTime.getAsLong(), 0), TimeUnit.NANOSECONDS);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                acquired = false;
            }
            if (!acquired) {
                synchronized (lock) {
                    return new FlushResult(0, 0, buffer.size());
                }
            }
        }
        try {
            return flushLocked(deadline, last);
        } finally {
            flushLock.unlock();
        }
    }

    private FlushResult flushLocked(long deadline, boolean last) {
        List<Event> batch;
        long droppedBefore;
        synchronized (lock) {
            if (ended && finalResult != null) {
                return finalResult;
            }
            if (!last && retryArmed && nanoTime.getAsLong() - retryAfterUntil < 0) {
                return new FlushResult(0, 0, buffer.size());
            }
            batch = buffer;
            buffer = new ArrayList<>();
            droppedBefore = dropped;
        }
        int accepted = 0;
        int index = 0;
        while (index < batch.size()) {
            if (chunkBudgetSpent(deadline)) {
                requeueFront(batch.subList(index, batch.size()));
                break;
            }
            boolean off;
            synchronized (lock) {
                off = disabled;
            }
            if (off) {
                List<Event> rest = batch.subList(index, batch.size());
                discardOutcomes(rest, DeliveryErrorReason.COLLECTION_DISABLED);
                reportDrop(0, rest.size(), DeliveryErrorReason.COLLECTION_DISABLED);
                break;
            }
            int end = index;
            long size = ENVELOPE;
            int limit = Math.min(index + MAX_BATCH, batch.size());
            while (end < limit) {
                long next = size + batch.get(end).json.length;
                if (end > index) {
                    next += SEPARATOR.length;
                    if (next > MAX_REQUEST_BYTES) {
                        break;
                    }
                }
                size = next;
                end++;
            }
            List<Event> chunk = new ArrayList<>(batch.subList(index, end));
            Attempt attempt = send(chunk, sendTimeout(deadline));
            accepted += attempt.accepted();
            if (attempt.retryPending()) {
                List<Event> again = new ArrayList<>();
                for (int position : attempt.retryIndices()) {
                    again.add(chunk.get(position));
                }
                again.addAll(batch.subList(end, batch.size()));
                requeueFront(again);
                break;
            }
            index = end;
        }
        synchronized (lock) {
            return new FlushResult(accepted, (int) (dropped - droppedBefore), buffer.size());
        }
    }

    private boolean chunkBudgetSpent(long deadline) {
        if (deadline >= 0) {
            return nanoTime.getAsLong() - deadline >= 0;
        }
        synchronized (lock) {
            return closed && Thread.currentThread() == worker;
        }
    }

    private Duration sendTimeout(long deadline) {
        if (deadline < 0) {
            return timeout;
        }
        long remaining = deadline - nanoTime.getAsLong();
        return Duration.ofNanos(Math.max(Math.min(timeout.toNanos(), remaining), TimeUnit.MILLISECONDS.toNanos(1)));
    }

    Stats stats() {
        synchronized (lock) {
            return new Stats(recorded, delivered, dropped, recorded - delivered - dropped);
        }
    }

    void optOut() {
        List<Event> events;
        synchronized (lock) {
            disabled = true;
            events = buffer;
            buffer = new ArrayList<>();
        }
        if (!events.isEmpty()) {
            discardOutcomes(events, DeliveryErrorReason.COLLECTION_DISABLED);
            reportDrop(0, events.size(), DeliveryErrorReason.COLLECTION_DISABLED);
        }
        deliverErrors();
    }

    void optIn() {
        synchronized (lock) {
            disabled = false;
            retryArmed = false;
            retryFailures = 0;
        }
    }

    FlushResult shutdown() {
        try {
            return shutdownInternal();
        } finally {
            deliverErrors();
        }
    }

    private FlushResult shutdownInternal() {
        synchronized (lock) {
            if (ended && finalResult != null) {
                return finalResult;
            }
        }
        long budget = timeout.toNanos() + TimeUnit.SECONDS.toNanos(1);
        long deadline = nanoTime.getAsLong() + budget;
        boolean acquired;
        try {
            acquired = stopLock.tryLock(budget, TimeUnit.NANOSECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            acquired = false;
        }
        if (!acquired) {
            synchronized (lock) {
                return finalResult != null ? finalResult : new FlushResult(0, 0, buffer.size());
            }
        }
        try {
            Thread running;
            synchronized (lock) {
                if (ended && finalResult != null) {
                    return finalResult;
                }
                closed = true;
                running = worker;
            }
            stopping = true;
            wake();
            if (running != null && running != Thread.currentThread()) {
                try {
                    running.join(Math.max(TimeUnit.NANOSECONDS.toMillis(deadline - nanoTime.getAsLong()), 1));
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                }
            }
            FlushResult result;
            try {
                result = flushInternal(deadline, true);
            } finally {
                retireOutcomes();
                removeShutdownHook();
            }
            synchronized (lock) {
                finalResult = result;
            }
            return result;
        } finally {
            stopLock.unlock();
        }
    }

    private void removeShutdownHook() {
        Thread hook;
        synchronized (lock) {
            hook = shutdownHook;
            shutdownHook = null;
        }
        if (hook != null && hook != Thread.currentThread()) {
            try {
                Runtime.getRuntime().removeShutdownHook(hook);
            } catch (IllegalStateException | SecurityException ignored) {
                log.debug(() -> "anectico: the JVM is already shutting down");
            }
        }
    }

    private void stopAtExit() {
        try {
            shutdown();
        } catch (RuntimeException ignored) {
            log.debug(() -> "anectico: shutdown at exit failed");
        }
    }

    private void wake() {
        synchronized (wakeMonitor) {
            wakeRequested = true;
            wakeMonitor.notifyAll();
        }
    }

    private void run() {
        try {
            loop();
        } finally {
            synchronized (lock) {
                if (worker == Thread.currentThread() && !closed) {
                    worker = null;
                }
            }
        }
    }

    private void loop() {
        while (!stopping) {
            synchronized (wakeMonitor) {
                long waitUntil = System.nanoTime() + flushIntervalNanos;
                while (!wakeRequested && !stopping) {
                    long remaining = waitUntil - System.nanoTime();
                    if (remaining <= 0) {
                        break;
                    }
                    try {
                        TimeUnit.NANOSECONDS.timedWait(wakeMonitor, remaining);
                    } catch (InterruptedException exception) {
                        if (stopping) {
                            return;
                        }
                    }
                }
                wakeRequested = false;
            }
            if (stopping) {
                return;
            }
            try {
                FlushResult result = flush();
                if (result.pending() > 0) {
                    log.debug(() -> "anectico: " + result.pending() + " events await retry");
                }
            } catch (VirtualMachineError error) {
                throw error;
            } catch (Throwable throwable) {
                log.warn("anectico: background flush failed (" + throwable.getClass().getSimpleName() + ")");
            }
        }
    }

    private Attempt send(List<Event> batch, Duration sendTimeout) {
        byte[] body = body(batch);
        if (body.length > MAX_REQUEST_BYTES) {
            for (Event event : batch) {
                eventOutcome(event, EventOutcomeKind.DROPPED, DeliveryErrorReason.PAYLOAD_TOO_LARGE, 0);
            }
            reportDrop(0, batch.size(), DeliveryErrorReason.PAYLOAD_TOO_LARGE);
            return new Attempt(false, 0, List.of());
        }
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Content-Type", "application/json");
        headers.put("X-API-Key", apiKey);
        headers.putAll(Version.HEADERS);
        HttpTransport.Response response;
        CaptureReceipt receipt;
        long hint = -1;
        try {
            response = transport.send(new HttpTransport.Request("POST", url, headers, body, sendTimeout,
                CaptureReceipt.MAX_RECEIPT_BYTES));
        } catch (Exception exception) {
            noteTransportFailure(exception);
            return retryAll(batch, hint, exception);
        }
        synchronized (lock) {
            transportFailures = 0;
        }
        try {
            hint = retryAfterNanos(response.header("Retry-After"));
            String encoding = response.header("Transfer-Encoding");
            String length = response.header("Content-Length");
            if ((encoding == null || !encoding.equalsIgnoreCase("chunked")) && length != null
                && Long.parseLong(length.strip()) != response.body().length) {
                throw new IllegalArgumentException("incomplete capture HTTP body");
            }
            receipt = CaptureReceipt.decode(response.body(), response.status(), batch);
        } catch (Exception exception) {
            return retryAll(batch, hint, exception);
        }
        synchronized (lock) {
            delivered += receipt.delivered;
        }
        for (CaptureReceipt.Item item : receipt.items) {
            eventOutcome(
                batch.get(item.index()), item.outcome(), item.reason(), response.status(), item.field(), item.rule());
        }
        List<Event> retry = new ArrayList<>();
        for (int index : receipt.retryIndices) {
            retry.add(batch.get(index));
        }
        markRetry(retry);
        if (!receipt.rejected.isEmpty()) {
            String reason = receipt.rejected.get(0);
            for (String item : receipt.rejected) {
                if (!item.equals(reason)) {
                    reason = DeliveryErrorReason.MIXED_REJECTION;
                    break;
                }
            }
            reportDrop(response.status(), receipt.rejected.size(), reason);
        }
        if (!receipt.retryIndices.isEmpty()) {
            armRetry(hint);
            return new Attempt(true, receipt.delivered, receipt.retryIndices);
        }
        synchronized (lock) {
            retryArmed = false;
            retryFailures = 0;
        }
        return new Attempt(false, receipt.delivered, List.of());
    }

    private Attempt retryAll(List<Event> batch, long hint, Exception exception) {
        markRetry(batch);
        armRetry(hint);
        log.debug(() -> "anectico: capture request or acknowledgement failed; " + batch.size()
            + " events remain queued (" + exception.getClass().getSimpleName() + ")");
        List<Integer> all = new ArrayList<>();
        for (int index = 0; index < batch.size(); index++) {
            all.add(index);
        }
        return new Attempt(true, 0, all);
    }

    private void noteTransportFailure(Exception exception) {
        int failures;
        synchronized (lock) {
            failures = ++transportFailures;
        }
        if (failures != UNREACHABLE_AFTER_FAILURES) {
            return;
        }
        Throwable cause = exception.getCause();
        String detail = exception.getClass().getSimpleName() + ": " + exception.getMessage()
            + (cause != null ? "; " + cause : "");
        log.warn("anectico: capture endpoint unreachable after " + failures
            + " consecutive transport failures; events stay queued (last error: " + detail + ")");
        if (onDeliveryError == null) {
            return;
        }
        synchronized (lock) {
            deliveryErrors.addLast(new DeliveryError(0, 0, DeliveryErrorReason.UNREACHABLE));
        }
    }

    static byte[] body(List<Event> batch) {
        int size = ENVELOPE;
        for (int index = 0; index < batch.size(); index++) {
            size += batch.get(index).json.length + (index > 0 ? SEPARATOR.length : 0);
        }
        byte[] body = new byte[size];
        int offset = 0;
        System.arraycopy(PREFIX, 0, body, offset, PREFIX.length);
        offset += PREFIX.length;
        for (int index = 0; index < batch.size(); index++) {
            if (index > 0) {
                System.arraycopy(SEPARATOR, 0, body, offset, SEPARATOR.length);
                offset += SEPARATOR.length;
            }
            byte[] json = batch.get(index).json;
            System.arraycopy(json, 0, body, offset, json.length);
            offset += json.length;
        }
        System.arraycopy(SUFFIX, 0, body, offset, SUFFIX.length);
        return body;
    }

    static long retryAfterNanos(String value) {
        if (value == null || value.isBlank()) {
            return -1;
        }
        String text = value.strip();
        try {
            double seconds = Double.parseDouble(text);
            if (Double.isFinite(seconds) && seconds > 0) {
                return Math.min((long) (seconds * 1e9), MAX_RETRY_NANOS);
            }
            return -1;
        } catch (NumberFormatException ignored) {
            try {
                ZonedDateTime when = ZonedDateTime.parse(text, DateTimeFormatter.RFC_1123_DATE_TIME);
                long delta = Duration.between(ZonedDateTime.now(when.getZone()), when).toNanos();
                return delta > 0 ? Math.min(delta, MAX_RETRY_NANOS) : -1;
            } catch (DateTimeParseException | ArithmeticException exception) {
                return -1;
            }
        }
    }

    static long retryDelayNanos(int failures, long hintNanos, double random) {
        int shift = Math.min(Math.max(failures - 1, 0), MAX_RETRY_SHIFT);
        long delay = Math.min(MIN_RETRY_NANOS << shift, MAX_RETRY_NANOS);
        if (hintNanos > 0) {
            delay = Math.max(delay, Math.min(hintNanos, MAX_RETRY_NANOS));
        }
        return delay + (long) (random * delay / 2);
    }

    private void armRetry(long hintNanos) {
        synchronized (lock) {
            retryFailures++;
            long until = nanoTime.getAsLong() + retryDelayNanos(retryFailures, hintNanos, jitter.getAsDouble());
            if (!retryArmed || until - retryAfterUntil > 0) {
                retryAfterUntil = until;
            }
            retryArmed = true;
        }
    }

    private void requeueFront(List<Event> events) {
        if (events.isEmpty()) {
            return;
        }
        boolean off;
        List<Event> removed = List.of();
        synchronized (lock) {
            off = disabled;
            if (!off) {
                List<Event> merged = new ArrayList<>(events);
                merged.addAll(buffer);
                buffer = merged;
                int overflow = Math.max(buffer.size() - MAX_QUEUE, 0);
                if (overflow > 0) {
                    removed = new ArrayList<>(buffer.subList(0, overflow));
                    buffer.subList(0, overflow).clear();
                }
            }
        }
        if (off) {
            List<Event> copy = new ArrayList<>(events);
            discardOutcomes(copy, DeliveryErrorReason.COLLECTION_DISABLED);
            reportDrop(0, copy.size(), DeliveryErrorReason.COLLECTION_DISABLED);
            return;
        }
        if (!removed.isEmpty()) {
            discardOutcomes(removed, DeliveryErrorReason.QUEUE_OVERFLOW);
            reportDrop(0, removed.size(), null);
        }
    }

    private void reportDrop(int status, int count, String reason) {
        synchronized (lock) {
            dropped += count;
        }
        String code = reason != null ? reason : DROP_REASONS.getOrDefault(status, DeliveryErrorReason.REJECTED);
        String events = count + (count == 1 ? " event" : " events");
        if (status == 0) {
            log.warn("anectico: local discard (" + code + "); dropped " + events + " permanently");
        } else {
            log.warn("anectico: capture returned HTTP " + status + " (" + code + "); dropped " + events
                + " permanently");
        }
        if (onDeliveryError == null) {
            return;
        }
        synchronized (lock) {
            deliveryErrors.addLast(new DeliveryError(status, count, code));
        }
    }

    private void deliverErrors() {
        if (onDeliveryError == null) {
            return;
        }
        while (true) {
            DeliveryError error;
            synchronized (lock) {
                error = deliveryErrors.pollFirst();
            }
            if (error == null) {
                return;
            }
            try {
                onDeliveryError.accept(error);
            } catch (VirtualMachineError fatal) {
                throw fatal;
            } catch (Throwable throwable) {
                log.debug(() -> "anectico: onDeliveryError handler raised");
            }
        }
    }

    private void eventOutcome(Event event, EventOutcomeKind outcome, String reason, int status) {
        eventOutcome(event, outcome, reason, status, "", "");
    }

    private void eventOutcome(Event event, EventOutcomeKind outcome, String reason, int status, String field, String rule) {
        boolean start;
        synchronized (lock) {
            if (!pending.remove(event) || onEventOutcome == null) {
                return;
            }
            outcomes.addLast(new EventOutcome(event.messageId, event.name, outcome, reason, status, field, rule));
            start = !dispatchingOutcomes;
            dispatchingOutcomes = true;
        }
        if (start) {
            Thread thread = new Thread(this::dispatchOutcomes, "anectico-outcomes");
            thread.setDaemon(true);
            thread.start();
        }
    }

    private void dispatchOutcomes() {
        while (true) {
            EventOutcome outcome;
            synchronized (lock) {
                outcome = outcomes.pollFirst();
                if (outcome == null) {
                    dispatchingOutcomes = false;
                    return;
                }
            }
            try {
                onEventOutcome.accept(outcome);
            } catch (VirtualMachineError fatal) {
                throw fatal;
            } catch (Throwable throwable) {
                log.debug(() -> "anectico: onEventOutcome handler raised");
            }
        }
    }

    private void markRetry(List<Event> events) {
        synchronized (lock) {
            for (Event event : events) {
                if (pending.contains(event)) {
                    event.retrying = true;
                }
            }
        }
    }

    private void discardOutcomes(List<Event> events, String reason) {
        for (Event event : events) {
            boolean retrying;
            synchronized (lock) {
                retrying = pending.contains(event) && event.retrying;
            }
            if (retrying && DeliveryErrorReason.COLLECTION_DISABLED.equals(reason)) {
                eventOutcome(event, EventOutcomeKind.UNKNOWN, DeliveryErrorReason.RETRY_PENDING, 0);
            } else {
                eventOutcome(event, EventOutcomeKind.DROPPED, reason, 0);
            }
        }
    }

    private void retireOutcomes() {
        List<Event> events;
        synchronized (lock) {
            events = new ArrayList<>(pending);
            buffer = new ArrayList<>();
            ended = true;
        }
        for (Event event : events) {
            boolean retrying;
            synchronized (lock) {
                retrying = event.retrying;
            }
            eventOutcome(event, EventOutcomeKind.UNKNOWN,
                retrying ? DeliveryErrorReason.RETRY_PENDING : DeliveryErrorReason.UNCERTAIN, 0);
        }
    }
}
