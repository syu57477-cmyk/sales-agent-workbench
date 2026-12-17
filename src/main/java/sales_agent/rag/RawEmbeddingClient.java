package sales_agent.rag;

import java.util.List;

public interface RawEmbeddingClient {

    List<float[]> embed(List<String> texts);
}
