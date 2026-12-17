package sales_agent.rag;

public interface RagAnswerGenerator {

    String generate(String question, String knowledgeContext, int sourceCount);
}
