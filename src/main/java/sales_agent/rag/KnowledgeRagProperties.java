package sales_agent.rag;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
@ConfigurationProperties(prefix = "knowledge.rag")
public class KnowledgeRagProperties {

    private boolean enabled = true;
    private String embeddingBaseUrl = "https://api.siliconflow.cn/v1";
    private String embeddingApiKey;
    private String embeddingModel = "Qwen/Qwen3-Embedding-0.6B";
    private int embeddingDimension = 1024;
    private Duration embeddingTimeout = Duration.ofSeconds(30);
    private int embeddingBatchSize = 16;
    private double minimumScore = 0.35;
    private int candidateMultiplier = 4;
    private int maxContextCodePoints = 8000;
    private String qdrantHost;
    private int qdrantHttpPort = 6333;
    private int qdrantGrpcPort = 6334;
    private String qdrantApiKey;
    private String qdrantCollection = "sales_knowledge_chunks";
    private boolean qdrantUseTls;
    private Duration qdrantTimeout = Duration.ofSeconds(10);

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public String getEmbeddingBaseUrl() { return embeddingBaseUrl; }
    public void setEmbeddingBaseUrl(String embeddingBaseUrl) { this.embeddingBaseUrl = embeddingBaseUrl; }
    public String getEmbeddingApiKey() { return embeddingApiKey; }
    public void setEmbeddingApiKey(String embeddingApiKey) { this.embeddingApiKey = embeddingApiKey; }
    public String getEmbeddingModel() { return embeddingModel; }
    public void setEmbeddingModel(String embeddingModel) { this.embeddingModel = embeddingModel; }
    public int getEmbeddingDimension() { return embeddingDimension; }
    public void setEmbeddingDimension(int embeddingDimension) { this.embeddingDimension = embeddingDimension; }
    public Duration getEmbeddingTimeout() { return embeddingTimeout; }
    public void setEmbeddingTimeout(Duration embeddingTimeout) { this.embeddingTimeout = embeddingTimeout; }
    public int getEmbeddingBatchSize() { return embeddingBatchSize; }
    public void setEmbeddingBatchSize(int embeddingBatchSize) { this.embeddingBatchSize = embeddingBatchSize; }
    public double getMinimumScore() { return minimumScore; }
    public void setMinimumScore(double minimumScore) { this.minimumScore = minimumScore; }
    public int getCandidateMultiplier() { return candidateMultiplier; }
    public void setCandidateMultiplier(int candidateMultiplier) { this.candidateMultiplier = candidateMultiplier; }
    public int getMaxContextCodePoints() { return maxContextCodePoints; }
    public void setMaxContextCodePoints(int maxContextCodePoints) { this.maxContextCodePoints = maxContextCodePoints; }
    public String getQdrantHost() { return qdrantHost; }
    public void setQdrantHost(String qdrantHost) { this.qdrantHost = qdrantHost; }
    public int getQdrantHttpPort() { return qdrantHttpPort; }
    public void setQdrantHttpPort(int qdrantHttpPort) { this.qdrantHttpPort = qdrantHttpPort; }
    public int getQdrantGrpcPort() { return qdrantGrpcPort; }
    public void setQdrantGrpcPort(int qdrantGrpcPort) { this.qdrantGrpcPort = qdrantGrpcPort; }
    public String getQdrantApiKey() { return qdrantApiKey; }
    public void setQdrantApiKey(String qdrantApiKey) { this.qdrantApiKey = qdrantApiKey; }
    public String getQdrantCollection() { return qdrantCollection; }
    public void setQdrantCollection(String qdrantCollection) { this.qdrantCollection = qdrantCollection; }
    public boolean isQdrantUseTls() { return qdrantUseTls; }
    public void setQdrantUseTls(boolean qdrantUseTls) { this.qdrantUseTls = qdrantUseTls; }
    public Duration getQdrantTimeout() { return qdrantTimeout; }
    public void setQdrantTimeout(Duration qdrantTimeout) { this.qdrantTimeout = qdrantTimeout; }
}
