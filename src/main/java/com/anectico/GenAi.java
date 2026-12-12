package com.anectico;

import java.nio.charset.StandardCharsets;

final class GenAi {
    static final String SYSTEM = "gen_ai.system";
    static final String REQUEST_MODEL = "gen_ai.request.model";
    static final String RESPONSE_MODEL = "gen_ai.response.model";
    static final String RESPONSE_ID = "gen_ai.response.id";
    static final String OPERATION_NAME = "gen_ai.operation.name";
    static final String INPUT_TOKENS = "gen_ai.usage.input_tokens";
    static final String OUTPUT_TOKENS = "gen_ai.usage.output_tokens";
    static final String CACHE_READ_TOKENS = "gen_ai.usage.cache_read.input_tokens";
    static final String CACHE_CREATION_TOKENS = "gen_ai.usage.cache_creation.input_tokens";
    static final String REASONING_TOKENS = "gen_ai.usage.reasoning.output_tokens";
    static final String FINISH_REASONS = "gen_ai.response.finish_reasons";
    static final String TOOL_NAME = "gen_ai.tool.name";
    static final String TOOL_TYPE = "gen_ai.tool.type";
    static final String TOOL_CALL_ID = "gen_ai.tool.call.id";
    static final String AGENT_NAME = "gen_ai.agent.name";
    static final String AGENT_ID = "gen_ai.agent.id";
    static final String AGENT_VERSION = "gen_ai.agent.version";
    static final String CONVERSATION_ID = "gen_ai.conversation.id";
    static final String COST_USD = "anectico.gen_ai.cost_usd";
    static final String STREAM_ABANDONED = "anectico.gen_ai.stream.abandoned";
    static final String RUN_STATUS = "anectico.agent.run.status";
    static final String RUN_TERMINAL_REASON = "anectico.agent.run.terminal_reason";
    static final String HANDOFF_TARGET = "anectico.agent.handoff.target";
    static final String HANDOFF_REASON = "anectico.agent.handoff.reason";
    static final String GUARDRAIL_NAME = "anectico.guardrail.name";
    static final String GUARDRAIL_RESULT = "anectico.guardrail.result";
    static final String GUARDRAIL_FINDING_CLASS = "anectico.guardrail.finding_class";
    static final String POLICY_ID = "anectico.policy.id";
    static final String POLICY_VERSION = "anectico.policy.version";
    static final String POLICY_DECISION = "anectico.policy.decision";
    static final String CONTENT_PROMPT = "gen_ai.content.prompt";
    static final String CONTENT_COMPLETION = "gen_ai.content.completion";
    static final String PROMPT = "gen_ai.prompt";
    static final String COMPLETION = "gen_ai.completion";
    static final String TOOL_CALL_ARGUMENTS = "gen_ai.tool.call.arguments";
    static final String TOOL_CALL_RESULT = "gen_ai.tool.call.result";
    static final String TOOL_CALL_ARGUMENTS_BYTES = "anectico.gen_ai.tool.call.arguments.byte_size";
    static final String TOOL_CALL_RESULT_BYTES = "anectico.gen_ai.tool.call.result.byte_size";
    static final int MAX_TOOL_CONTENT_BYTES = 32768;

    record Bounded(String value, long size) {
    }

    private GenAi() {
    }

    static Bounded bound(String value) {
        byte[] encoded = value.getBytes(StandardCharsets.UTF_8);
        if (encoded.length <= MAX_TOOL_CONTENT_BYTES) {
            return new Bounded(value, encoded.length);
        }
        int cut = MAX_TOOL_CONTENT_BYTES;
        while (cut > 0 && (encoded[cut] & 0xC0) == 0x80) {
            cut--;
        }
        return new Bounded(new String(encoded, 0, cut, StandardCharsets.UTF_8), encoded.length);
    }
}
