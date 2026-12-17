package sales_agent.controller;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import sales_agent.ai.AiInvalidResponseException;
import sales_agent.ai.AiServiceUnavailableException;
import sales_agent.dto.CustomerAnalysisResponse;
import sales_agent.service.CustomerAnalysisService;

@RestController
@RequestMapping("/api/customers/{customerId}/ai-analysis")
public class CustomerAnalysisController {

    private final CustomerAnalysisService customerAnalysisService;

    public CustomerAnalysisController(CustomerAnalysisService customerAnalysisService) {
        this.customerAnalysisService = customerAnalysisService;
    }

    @PostMapping
    public CustomerAnalysisResponse analyze(@PathVariable Long customerId) {
        try {
            return customerAnalysisService.analyze(customerId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Customer not found"));
        } catch (AiServiceUnavailableException exception) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "AI service unavailable");
        } catch (AiInvalidResponseException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "AI returned an invalid response");
        }
    }
}
