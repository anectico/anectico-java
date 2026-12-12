# Anectico Java SDK

Product analytics, customer identity, errors, feature flags and OpenTelemetry traces, logs and
metrics for JVM servers on Java 17 and newer. Android applications use the
[Android SDK](https://anectico.com/docs/instrument/android).

## Install

Maven:

```xml
<dependency>
  <groupId>com.anectico</groupId>
  <artifactId>anectico</artifactId>
  <version>1.0.0</version>
</dependency>
```

Gradle:

```kotlin
implementation("com.anectico:anectico:1.0.0")
```

Documentation: [Java guide](https://anectico.com/docs/instrument/java) and
[Java SDK API](https://anectico.com/docs/reference/java-sdk).

## Usage

```java
AnecticoClient client = Anectico.configure(AnecticoOptions.builder()
    .apiKey(System.getenv("ANECTICO_INGEST_KEY"))
    .captureApiKey(System.getenv("ANECTICO_CAPTURE_API_KEY"))
    .serviceName("orders-api")
    .build());

try (Scope scope = Scope.open(user.id())) {
    client.capture("order_placed", Map.of("total", 129.0));
}
```

The stable API is in `com.anectico` and `com.anectico.opentelemetry`. `com.anectico.experimental`
may change in any minor release, and `com.anectico.internal` is not API.
