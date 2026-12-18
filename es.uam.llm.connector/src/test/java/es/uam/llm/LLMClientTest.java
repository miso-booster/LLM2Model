package es.uam.llm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.output.TokenUsage;

/** {@link LLMClient} with a mocked {@link ChatModel}: no request leaves the machine. */
@ExtendWith(MockitoExtension.class)
class LLMClientTest {

    @Mock
    private ChatModel model;

    /** Minimal concrete client around the mocked model. */
    private static final class MockedClient extends LLMClient {
        MockedClient(ChatModel model) {
            super(model);
        }
    }

    private static ChatResponse response(String text, TokenUsage usage) {
        return ChatResponse.builder().aiMessage(AiMessage.from(text)).tokenUsage(usage).build();
    }

    @Test
    void sendsThePromptAsOneUserMessage() {
        when(model.chat(any(ChatMessage.class))).thenReturn(response("ok", null));

        new MockedClient(model).generateResponse("Generate a model");

        ArgumentCaptor<ChatMessage> sent = ArgumentCaptor.forClass(ChatMessage.class);
        verify(model, times(1)).chat(sent.capture());
        assertEquals(UserMessage.from("Generate a model"), sent.getValue());
        verifyNoMoreInteractions(model);
    }

    @Test
    void returnsTheResponseText() {
        when(model.chat(any(ChatMessage.class))).thenReturn(response("instances: []", null));

        assertEquals("instances: []", new MockedClient(model).generateResponse("prompt").text());
    }

    @Test
    void reportsTheTokenUsage() {
        when(model.chat(any(ChatMessage.class))).thenReturn(response("text", new TokenUsage(120, 30, 150)));

        LLMResponse response = new MockedClient(model).generateResponse("prompt");

        assertEquals(new LLMResponse("text", 120L, 30L, 150L), response);
    }

    @Test
    void usageNotReportedGivesNullCounts() {
        when(model.chat(any(ChatMessage.class))).thenReturn(response("text", null));

        LLMResponse response = new MockedClient(model).generateResponse("prompt");

        assertEquals("text", response.text());
        assertNull(response.inputTokens());
        assertNull(response.outputTokens());
        assertNull(response.totalTokens());
    }

    @Test
    void partialUsageKeepsTheReportedCounts() {
        when(model.chat(any(ChatMessage.class))).thenReturn(response("text", new TokenUsage(7, null, null)));

        LLMResponse response = new MockedClient(model).generateResponse("prompt");

        assertEquals(7L, response.inputTokens());
        assertNull(response.outputTokens());
        // the client reports what the provider reported: no total is computed
        assertNull(response.totalTokens());
    }

    @Test
    void providerErrorsArePropagated() {
        RuntimeException error = new RuntimeException("HTTP 401 Unauthorized");
        when(model.chat(any(ChatMessage.class))).thenThrow(error);

        RuntimeException thrown = assertThrows(RuntimeException.class, () -> new MockedClient(model).generateResponse("prompt"));
        assertSame(error, thrown);
    }

    @Test
    void everyCallIsAnIndependentRequest() {
        when(model.chat(any(ChatMessage.class))).thenReturn(response("first", null), response("second", null));
        MockedClient client = new MockedClient(model);

        assertEquals("first", client.generateResponse("a").text());
        assertEquals("second", client.generateResponse("b").text());
        verify(model, times(2)).chat(any(ChatMessage.class));
    }
}
