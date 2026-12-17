package sales_agent.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import sales_agent.dto.CreateFollowUpRequest;
import sales_agent.dto.FollowUpPageResponse;
import sales_agent.dto.FollowUpResponse;
import sales_agent.service.FollowUpService;

@RestController
@RequestMapping("/api/customers/{customerId}/follow-ups")
public class FollowUpController {

    private final FollowUpService followUpService;

    public FollowUpController(FollowUpService followUpService) {
        this.followUpService = followUpService;
    }

    @PostMapping
    public ResponseEntity<FollowUpResponse> create(
            @PathVariable Long customerId,
            @RequestBody CreateFollowUpRequest request
    ) {
        try {
            FollowUpResponse response = followUpService.create(customerId, request)
                    .orElseThrow(() -> notFound(customerId));
            return ResponseEntity.status(HttpStatus.CREATED).body(response);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        }
    }

    @GetMapping
    public FollowUpPageResponse findPage(
            @PathVariable Long customerId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        try {
            return followUpService.findPageByCustomerId(customerId, page, size)
                    .orElseThrow(() -> notFound(customerId));
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        }
    }

    private ResponseStatusException notFound(Long customerId) {
        return new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Customer with ID " + customerId + " was not found"
        );
    }
}
