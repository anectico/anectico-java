# Changelog

All notable changes to `com.anectico:anectico`, the Java server SDK, are recorded here. The artifact
follows semantic versioning.

## 1.0.0

First public release.

- One client: `Anectico.configure(AnecticoOptions)` for the process and `new AnecticoClient(...)`
  for tests and multi-tenant servers. The host comes from the key region; `endpoint` (or
  `ANECTICO_INGEST_URL`) replaces it for every path. `AnecticoOptions.builder().build()` reads every
  unset option from the environment, and option getters return `null` for an option that is not
  set.
- Product events: `capture`, `captureRevenue`, `captureVerification`, `identify` and `group` return
  the event's `message_id`. Requests hold at most 100 events and 1 MiB.
- Reliable delivery: refused events drop with a reason, uncertain deliveries retry with their
  original bytes, and `onEventOutcome` reports each event exactly once.
- Capture retries back off exponentially from one second to 60 seconds with jitter, and a server
  `Retry-After` lengthens the wait but never shortens it.
- An unreachable capture endpoint is reported once through `onDeliveryError` after five attempts in
  a row end without an HTTP response. Events stay queued.
- Request-owned identity through `Scope`, carried by the OpenTelemetry context and never written to
  baggage. A call with no person throws `IllegalStateException`.
- Errors and messages with stack frames, breadcrumbs, tags, fingerprints and per-error release and
  environment, with independent error sampling that never drops fatal errors. `Severity` (`DEBUG`,
  `INFO`, `WARNING`, `ERROR`, `FATAL`) is the severity of errors, breadcrumbs and shipped logs;
  `LogLevel` is only the level of the SDK's own diagnostics.
- OpenTelemetry traces, logs and metrics over OTLP/HTTP with the JDK sender, and redacted logs with
  caller location.
- LLM calls and tool calls; `LlmCall.Builder.responseId(String)` links feedback to a model call.
- Agent runs: `runAgent(agent, AgentRunOptions, AgentRunBody<T, E>)` ends the run as completed or,
  for any exception including checked ones, as failed; `startAgentRun` returns an `AgentRun` you end
  with `end([AgentRunTerminalStatus[, reason]])`. Runs record handoffs and guardrail decisions
  (`GuardrailDecision` with a `PolicyDecision`).
- `ContextCache` describes provider prompt-cache evidence with `ContextCacheProvider`,
  `ContextCacheOutcome`, `ttl(Duration)`, `latencySaved(Duration)` and `costSavedUsd(double)`;
  `LlmCall.Builder.contextCache(ContextCache)` records it on the model call's span.
- `com.anectico.experimental` holds the context-event API, outside the compatibility promise:
  `ContextEvents.recordContextAssembly`, `recordContextCompaction` and `recordContextCache`, with
  `ContextAssembly`, `ContextSource` and `ContextCompaction`. They may change in any minor release.
- Remote and local feature flags with exposure events.
- `com.anectico.opentelemetry.AnecticoOpenTelemetry` is the only API that exposes OpenTelemetry
  types. Works with OpenTelemetry Java 1.38 and newer below 2. `com.anectico.internal` is not API.
- Result types `FlushResult`, `Stats`, `EventOutcome` and `DeliveryError` are final classes with
  accessors and no public constructor, so they can gain fields. `EventOutcome.outcome()` is an
  `EventOutcomeKind`; reason and rule strings are open sets.
- `DeliveryErrorReason` holds a `String` constant for every reason `EventOutcome.reason()` and
  `DeliveryError.reason()` can carry (`QUEUE_OVERFLOW`, `UNREACHABLE`, `RETRY_PENDING` and so on).
  The set is open: handle a reason you do not know as a drop with that code.
- Every package is `@NullMarked` with JSpecify 1.0 (`org.jspecify:jspecify`, a compile dependency):
  parameters and return values that accept or return `null` are annotated `@Nullable`, and the rest
  are non-null. `runAgent` and `Scope.wrap(Callable)` accept bodies that return `null`.
- Exceptions are unchecked. `ConfigurationException`, `ClientClosedException` and `FlagsException`
  extend `AnecticoException`, whose constructors are protected; bad call arguments throw
  `IllegalArgumentException`.
- `EventOutcome` carries `field()` and `rule()`: for an event refused as `invalid_event` they name
  the refused part of the event (a path such as `properties.note`, never the value) and the rule it
  broke (`disallowed_characters`, `too_long` and so on, lower case). Both are empty for other
  outcomes. The capture acknowledgement decoder ignores keys it does not know at every level.
- `DecideOptions.inheritsGroups()` says whether a decision uses the open scope's groups. Local
  evaluation ignores groups.
- A failed local-evaluation refresh pauses retries for one second, doubling up to 60 seconds with
  up to half again of random jitter; a successful refresh resets it.
- Flag exposures are deduplicated per person, flag, definition version, evaluation mode, value type
  and value, so a new definition version records the exposure again; the exposure carries
  `$feature_flag_version` when the server sends one.
