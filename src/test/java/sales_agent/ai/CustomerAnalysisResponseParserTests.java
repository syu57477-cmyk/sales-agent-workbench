package sales_agent.ai;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import sales_agent.dto.CustomerAnalysisResponse;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CustomerAnalysisResponseParserTests {

    private final CustomerAnalysisResponseParser parser =
            new CustomerAnalysisResponseParser(JsonMapper.builder().build());

    @ParameterizedTest
    @ValueSource(strings = {"HIGH", "MEDIUM", "LOW"})
    void acceptsAllSupportedIntentionLevels(String level) {
        CustomerAnalysisResponse response = parser.parseAndValidate(validJson(level, "[]"));

        assertThat(response.intentionAssessment()).isEqualTo(level);
        assertThat(response.riskFlags()).isEmpty();
    }

    @Test
    void rejectsInvalidJson() {
        assertThatThrownBy(() -> parser.parseAndValidate("not-json"))
                .isInstanceOf(AiInvalidResponseException.class);
    }

    @Test
    void rejectsInvalidIntentionAssessment() {
        assertThatThrownBy(() -> parser.parseAndValidate(validJson("VERY_HIGH", "[]")))
                .isInstanceOf(AiInvalidResponseException.class);
    }

    @Test
    void rejectsMissingRequiredField() {
        assertThatThrownBy(() -> parser.parseAndValidate("""
                {"customerSummary":"Summary","intentionAssessment":"HIGH",
                 "suggestedMessage":"Message","riskFlags":[]}
                """))
                .isInstanceOf(AiInvalidResponseException.class);
    }

    @Test
    void rejectsNullRiskFlags() {
        assertThatThrownBy(() -> parser.parseAndValidate(validJson("HIGH", "null")))
                .isInstanceOf(AiInvalidResponseException.class);
    }

    private String validJson(String level, String riskFlags) {
        return """
                {"customerSummary":"Summary","intentionAssessment":"%s",
                 "recommendedAction":"Action","suggestedMessage":"Message","riskFlags":%s}
                """.formatted(level, riskFlags);
    }
}
