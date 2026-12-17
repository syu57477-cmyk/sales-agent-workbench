package sales_agent.controller;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import sales_agent.agent.AgentInvalidResponseException;
import sales_agent.agent.AgentServiceUnavailableException;
import sales_agent.agent.CustomerAgentService;
import sales_agent.dto.AgentChatRequest;
import sales_agent.dto.AgentChatResponse;

@RestController
@RequestMapping("/api/agent/chat")
public class AgentChatController {

    private final CustomerAgentService customerAgentService;

    public AgentChatController(CustomerAgentService customerAgentService) {
        this.customerAgentService = customerAgentService;
    }

    @PostMapping
    public AgentChatResponse chat(@RequestBody AgentChatRequest request) {
        try {
            return customerAgentService.chat(request);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid agent chat request");
        } catch (AgentServiceUnavailableException exception) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Customer agent is unavailable");
        } catch (AgentInvalidResponseException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Customer agent returned an invalid response");
        }
    }
}
