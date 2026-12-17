package sales_agent.demo;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import sales_agent.agent.AgentServiceUnavailableException;
import sales_agent.agent.CustomerAgentService;
import sales_agent.agent.CustomerQueryCustomer;
import sales_agent.agent.CustomerQueryInput;
import sales_agent.agent.CustomerQueryTool;
import sales_agent.agent.CustomerQueryUnavailableException;
import sales_agent.ai.AiAnalysisClient;
import sales_agent.ai.AiAnalysisResult;
import sales_agent.ai.AiUsage;
import sales_agent.ai.FollowUpAnalysisData;
import sales_agent.dto.AgentChatResponse;
import sales_agent.dto.CustomerAnalysisResponse;

import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Configuration(proxyBeanMethods = false)
@Profile("demo")
class DemoAiConfiguration {
    private static final Pattern CUSTOMER_COMMAND = Pattern.compile(
            "(?:查客户|查询客户)\\s*[:：]?\\s*(.+)");

    @Bean
    @Primary
    AiAnalysisClient demoAnalysisClient() {
        return data -> {
            boolean hasFollowUps = !data.followUps().isEmpty();
            String level = intention(data.intentionLevel());
            String summary = "已登记意向为" + level + "，纳入分析的最近跟进记录有 "
                    + data.followUps().size() + " 条。";
            String assessment = hasFollowUps
                    ? "记录显示为" + level + "，建议结合最新沟通结果复核。"
                    : "目前只有录入的" + level + "，需要首次沟通补充依据。";
            String action = hasFollowUps ? "约定下一次沟通，确认决策人、时间安排和验收条件。"
                    : "安排首次沟通，记录使用场景、采购时间和主要联系人。";
            String message = hasFollowUps ? "您好，我想和您确认下一步安排。方便约个时间对齐负责人和验收条件吗？"
                    : "您好，方便约 15 分钟聊聊贵司当前的需求和计划吗？";
            List<String> risks = hasFollowUps ? List.of("预算与决策流程需人工复核")
                    : List.of("暂无跟进记录");
            if (hasFollowUps) {
                FollowUpAnalysisData latest = data.followUps().getFirst();
                String evidence = latest.result() == null || latest.result().isBlank()
                        ? latest.content() : latest.result();
                int evidenceLength = evidence.codePointCount(0, evidence.length());
                summary += " 最近跟进：" + (evidenceLength <= 120 ? evidence
                        : evidence.substring(0, evidence.offsetByCodePoints(0, 120)) + "…");
                if (latest.nextFollowUpAt() != null) {
                    action = "按已登记的时间 " + latest.nextFollowUpAt().toString().replace('T', ' ')
                            + " 跟进，确认决策人、时间安排和验收条件。";
                }
            }
            return new AiAnalysisResult(
                    new CustomerAnalysisResponse(summary, assessment, action, message, risks),
                    AiUsage.unknown());
        };
    }

    @Bean
    @Primary
    CustomerAgentService demoCustomerAgent(CustomerQueryTool tool) {
        return request -> {
            if (request == null || request.message() == null || request.message().isBlank()
                    || request.message().codePointCount(0, request.message().length()) > 1_000) {
                throw new IllegalArgumentException("Invalid demo customer query");
            }
            var match = CUSTOMER_COMMAND.matcher(request.message().strip());
            if (!match.matches()) {
                return new AgentChatResponse("演示支持按客户全名查询。请输入「查客户 星桥零售」。", false, null);
            }
            String name = match.group(1).strip();
            try {
                var result = tool.queryCustomer(new CustomerQueryInput(name));
                String answer = switch (result.status()) {
                    case FOUND -> formatCustomer(result.customers().getFirst());
                    case NOT_FOUND -> "客户库中没有找到「" + name + "」。请核对客户全名。";
                    case INVALID_ARGUMENT -> "请提供不超过 100 个字符的客户全名。";
                    case AMBIGUOUS -> "找到多条同名记录，请核对客户编号。\n"
                            + result.customers().stream().map(DemoAiConfiguration::formatCustomer)
                            .collect(Collectors.joining("\n\n"));
                };
                var references = result.customers().stream()
                        .map(customer -> new AgentChatResponse.CustomerReference(customer.customerId(), customer.name()))
                        .toList();
                return new AgentChatResponse(answer, true, CustomerQueryTool.TOOL_NAME, references);
            } catch (CustomerQueryUnavailableException exception) {
                throw new AgentServiceUnavailableException("Demo customer query failed", exception);
            }
        };
    }

    private static String formatCustomer(CustomerQueryCustomer customer) {
        String heading = customer.name() + "（编号 " + customer.customerId() + "） · "
                + intention(customer.intentionLevel());
        if (customer.lastFollowUpAt() == null) {
            return heading + "\n最近跟进：暂无记录。";
        }
        return heading + "\n最近跟进：" + customer.lastFollowUpAt().withNano(0).toString().replace('T', ' ')
                + "\n" + customer.lastFollowUpSummary();
    }

    private static String intention(String value) {
        return switch (value) {
            case "HIGH" -> "高意向";
            case "MEDIUM" -> "中意向";
            case "LOW" -> "低意向";
            default -> "未标注意向";
        };
    }
}
