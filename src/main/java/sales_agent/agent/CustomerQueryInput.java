package sales_agent.agent;

import org.springframework.ai.tool.annotation.ToolParam;

public record CustomerQueryInput(
        @ToolParam(description = "Exact customer name to look up", required = true)
        String customerName
) {
}
