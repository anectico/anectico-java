package com.anectico;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

interface HttpTransport {
    ExecutorService READER = Executors.newCachedThreadPool(task -> {
        Thread thread = new Thread(task, "anectico-http");
        thread.setDaemon(true);
        return thread;
    });

    Response send(Request request) throws IOException;

    record Request(String method, URI uri, Map<String, String> headers, byte[] body, Duration timeout, int maxBody) {
    }

    record Response(int status, Map<String, List<String>> headers, byte[] body) {
        String header(String name) {
            List<String> values = headers.get(name.toLowerCase(Locale.ROOT));
            return values == null || values.isEmpty() ? null : values.get(0);
        }
    }

    static HttpTransport jdk(Duration connectTimeout) {
        HttpClient client = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NEVER)
            .connectTimeout(connectTimeout)
            .build();
        return request -> {
            java.net.http.HttpRequest.Builder builder = java.net.http.HttpRequest.newBuilder(request.uri())
                .timeout(request.timeout());
            request.headers().forEach(builder::header);
            if (request.body() == null) {
                builder.method(request.method(), java.net.http.HttpRequest.BodyPublishers.noBody());
            } else {
                builder.method(request.method(), java.net.http.HttpRequest.BodyPublishers.ofByteArray(request.body()));
            }
            AtomicReference<InputStream> open = new AtomicReference<>();
            CompletableFuture<Response> exchange = client
                .sendAsync(builder.build(), HttpResponse.BodyHandlers.ofInputStream())
                .thenApplyAsync(response -> {
                    open.set(response.body());
                    Map<String, List<String>> headers = new TreeMap<>();
                    response.headers().map().forEach((name, values) ->
                        headers.put(name.toLowerCase(Locale.ROOT), values));
                    try (InputStream stream = response.body()) {
                        return new Response(response.statusCode(), headers, readBounded(stream, request.maxBody() + 1));
                    } catch (IOException exception) {
                        return new Response(response.statusCode(), headers, new byte[0]);
                    }
                }, READER);
            try {
                return exchange.get(request.timeout().toNanos(), TimeUnit.NANOSECONDS);
            } catch (InterruptedException exception) {
                abandon(exchange, open);
                Thread.currentThread().interrupt();
                throw new IOException("request interrupted", exception);
            } catch (ExecutionException exception) {
                throw new IOException("request failed", exception.getCause());
            } catch (TimeoutException exception) {
                abandon(exchange, open);
                throw new IOException("request timed out", exception);
            }
        };
    }

    private static void abandon(CompletableFuture<Response> exchange, AtomicReference<InputStream> open) {
        exchange.cancel(true);
        InputStream stream = open.get();
        if (stream != null) {
            try {
                stream.close();
            } catch (IOException ignored) {
                Thread.onSpinWait();
            }
        }
    }

    private static byte[] readBounded(InputStream stream, int limit) throws IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        while (out.size() < limit) {
            int read = stream.read(buffer, 0, Math.min(buffer.length, limit - out.size()));
            if (read < 0) {
                break;
            }
            out.write(buffer, 0, read);
        }
        return out.toByteArray();
    }
}
