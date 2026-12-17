package sales_agent.controller;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import sales_agent.dto.KnowledgeSemanticSearchResponse;
import sales_agent.service.KnowledgeSemanticSearchService;

@RestController
@RequestMapping("/api/knowledge/semantic-search")
public class KnowledgeSemanticSearchController {

    private final KnowledgeSemanticSearchService service;

    public KnowledgeSemanticSearchController(KnowledgeSemanticSearchService service) {
        this.service = service;
    }

    @GetMapping
    public KnowledgeSemanticSearchResponse search(
            @RequestParam String query,
            @RequestParam(defaultValue = "5") int limit
    ) {
        try {
            return service.search(query, limit);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        }
    }
}
