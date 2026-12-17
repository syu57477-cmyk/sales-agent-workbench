package sales_agent.controller;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import sales_agent.dto.KnowledgeAskRequest;
import sales_agent.dto.KnowledgeAskResponse;
import sales_agent.service.KnowledgeRagService;

@RestController
@RequestMapping("/api/knowledge/ask")
public class KnowledgeRagController {

    private final KnowledgeRagService service;

    public KnowledgeRagController(KnowledgeRagService service) {
        this.service = service;
    }

    @PostMapping
    public KnowledgeAskResponse ask(@RequestBody KnowledgeAskRequest request) {
        try {
            return service.ask(request);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        }
    }
}
