package sales_agent.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import sales_agent.dto.CreateKnowledgeDocumentRequest;
import sales_agent.dto.KnowledgeDocumentPageResponse;
import sales_agent.dto.KnowledgeDocumentResponse;
import sales_agent.dto.KnowledgeIndexStatusResponse;
import sales_agent.dto.UpdateKnowledgeDocumentRequest;
import sales_agent.service.KnowledgeDocumentService;

@RestController
@RequestMapping("/api/knowledge/documents")
public class KnowledgeDocumentController {

    private final KnowledgeDocumentService documentService;

    public KnowledgeDocumentController(KnowledgeDocumentService documentService) {
        this.documentService = documentService;
    }

    @PostMapping
    public ResponseEntity<KnowledgeDocumentResponse> create(@RequestBody CreateKnowledgeDocumentRequest request) {
        try {
            return ResponseEntity.status(HttpStatus.CREATED).body(documentService.create(request));
        } catch (IllegalArgumentException exception) {
            throw badRequest(exception);
        }
    }

    @GetMapping("/{id}")
    public KnowledgeDocumentResponse findById(@PathVariable Long id) {
        return documentService.findById(id).orElseThrow(this::notFound);
    }

    @GetMapping
    public KnowledgeDocumentPageResponse findPage(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        try {
            return documentService.findPage(page, size);
        } catch (IllegalArgumentException exception) {
            throw badRequest(exception);
        }
    }

    @PutMapping("/{id}")
    public KnowledgeDocumentResponse update(
            @PathVariable Long id,
            @RequestBody UpdateKnowledgeDocumentRequest request
    ) {
        try {
            return documentService.update(id, request).orElseThrow(this::notFound);
        } catch (IllegalArgumentException exception) {
            throw badRequest(exception);
        }
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        if (!documentService.delete(id)) {
            throw notFound();
        }
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/reindex")
    public KnowledgeIndexStatusResponse reindex(@PathVariable Long id) {
        return documentService.reindex(id).orElseThrow(this::notFound);
    }

    private ResponseStatusException badRequest(IllegalArgumentException exception) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
    }

    private ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Knowledge document not found");
    }
}
