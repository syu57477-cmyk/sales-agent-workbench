package sales_agent.ai;

public record AiUsage(long inputTokens, long outputTokens, long totalTokens) {

    public static AiUsage unknown() {
        return new AiUsage(0, 0, 0);
    }
}
