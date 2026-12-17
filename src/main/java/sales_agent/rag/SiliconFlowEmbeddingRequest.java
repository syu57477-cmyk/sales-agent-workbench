package sales_agent.rag;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

record SiliconFlowEmbeddingRequest(
        String model,
        List<String> input,
        int dimensions,
        @JsonProperty("encoding_format") String encodingFormat
) {
}
