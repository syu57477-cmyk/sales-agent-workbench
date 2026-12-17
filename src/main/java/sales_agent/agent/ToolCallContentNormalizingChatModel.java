package sales_agent.agent;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import reactor.core.publisher.Flux;

import java.util.List;

public final class ToolCallContentNormalizingChatModel implements ChatModel {

    private final ChatModel delegate;

    public ToolCallContentNormalizingChatModel(ChatModel delegate) {
        this.delegate = delegate;
    }

    @Override
    public ChatResponse call(Prompt prompt) {
        return normalize(delegate.call(prompt));
    }

    @Override
    public Flux<ChatResponse> stream(Prompt prompt) {
        return delegate.stream(prompt).map(ToolCallContentNormalizingChatModel::normalize);
    }

    @Override
    public ChatOptions getOptions() {
        return delegate.getOptions();
    }

    private static ChatResponse normalize(ChatResponse response) {
        if (response == null || !response.hasToolCalls()) {
            return response;
        }
        boolean changed = false;
        List<Generation> generations = new java.util.ArrayList<>(response.getResults().size());
        for (Generation generation : response.getResults()) {
            AssistantMessage output = generation.getOutput();
            if (output != null && output.hasToolCalls() && output.getText() == null) {
                AssistantMessage normalized = AssistantMessage.builder()
                        .content("")
                        .properties(output.getMetadata())
                        .toolCalls(output.getToolCalls())
                        .media(output.getMedia())
                        .build();
                generations.add(new Generation(normalized, generation.getMetadata()));
                changed = true;
            } else {
                generations.add(generation);
            }
        }
        return changed ? new ChatResponse(generations, response.getMetadata()) : response;
    }
}
