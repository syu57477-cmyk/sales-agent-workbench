package sales_agent.ai;

import org.springframework.stereotype.Component;
import sales_agent.dto.CustomerAnalysisResponse;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Set;

@Component
public class CustomerAnalysisResponseParser {

    private static final Set<String> VALID_LEVELS = Set.of("HIGH", "MEDIUM", "LOW");

    private final JsonMapper jsonMapper;

    public CustomerAnalysisResponseParser(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    public CustomerAnalysisResponse parseAndValidate(String rawResponse) {
        final CustomerAnalysisResponse response;
        try {
            response = jsonMapper.readValue(rawResponse, CustomerAnalysisResponse.class);
        } catch (RuntimeException exception) {
            throw new AiInvalidResponseException("AI returned invalid JSON", exception);
        }
        validate(response);
        return response;
    }

    private void validate(CustomerAnalysisResponse response) {
        if (response == null
                || isBlank(response.customerSummary())
                || isBlank(response.recommendedAction())
                || isBlank(response.suggestedMessage())
                || !VALID_LEVELS.contains(response.intentionAssessment())
                || response.riskFlags() == null
                || response.riskFlags().stream().anyMatch(this::isBlank)) {
            throw new AiInvalidResponseException("AI response failed validation");
        }
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
