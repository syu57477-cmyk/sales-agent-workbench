package sales_agent.agent;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import sales_agent.dto.AgentChatRequest;
import sales_agent.dto.AgentChatResponse;

@Service
@ConditionalOnProperty(name = "spring.ai.model.chat", havingValue = "none")
public class DisabledCustomerAgentService implements CustomerAgentService {

    @Override
    public AgentChatResponse chat(AgentChatRequest request) {
        throw new AgentServiceUnavailableException("Customer agent is disabled");
    }
}
