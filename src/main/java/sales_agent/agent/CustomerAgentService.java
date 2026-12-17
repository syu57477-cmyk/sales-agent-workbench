package sales_agent.agent;

import sales_agent.dto.AgentChatRequest;
import sales_agent.dto.AgentChatResponse;

public interface CustomerAgentService {

    AgentChatResponse chat(AgentChatRequest request);
}
