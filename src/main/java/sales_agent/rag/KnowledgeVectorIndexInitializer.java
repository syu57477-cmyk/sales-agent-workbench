package sales_agent.rag;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Component
@Order(20)
@ConditionalOnProperty(name = "knowledge.rag.enabled", havingValue = "true", matchIfMissing = true)
public class KnowledgeVectorIndexInitializer implements ApplicationRunner {

    private static final Logger LOGGER = LoggerFactory.getLogger(KnowledgeVectorIndexInitializer.class);

    private final KnowledgeVectorIndex vectorIndex;

    public KnowledgeVectorIndexInitializer(KnowledgeVectorIndex vectorIndex) {
        this.vectorIndex = vectorIndex;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            vectorIndex.initialize();
        } catch (ExternalServiceUnavailableException exception) {
            LOGGER.warn("Knowledge vector index is unavailable at startup: errorType={}",
                    exception.getClass().getSimpleName());
        }
    }
}
