package sales_agent.demo;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import sales_agent.dto.CreateCustomerRequest;
import sales_agent.dto.CreateFollowUpRequest;
import sales_agent.dto.CreateKnowledgeDocumentRequest;
import sales_agent.service.CustomerService;
import sales_agent.service.FollowUpService;
import sales_agent.service.KnowledgeDocumentService;

@Component
@Profile("demo")
@Order(30)
class DemoData implements ApplicationRunner {
    private final CustomerService customers;
    private final FollowUpService followUps;
    private final KnowledgeDocumentService documents;

    DemoData(CustomerService customers, FollowUpService followUps, KnowledgeDocumentService documents) {
        this.customers = customers;
        this.followUps = followUps;
        this.documents = documents;
    }

    @Override
    public void run(ApplicationArguments arguments) {
        addCustomer("星桥零售", "xingqiao@example.invalid", "HIGH", "MEETING",
                "客户希望试用门店库存看板，提出先用两家门店验证数据同步。",
                "已确认试用范围，待客户提供验收指标和业务负责人。");
        addCustomer("远帆制造", "yuanfan@example.invalid", "MEDIUM", "PHONE",
                "客户正在对比三家供应商，关注报表权限与实施周期。",
                "已发送功能清单，预算和决策时间待确认。");
        addCustomer("云杉服务", "yunshan@example.invalid", "LOW", "EMAIL",
                "客户索取产品简介，目前以了解市场为主。", "暂无明确采购计划。");

        addDocument("试用申请与验收流程",
                "试用申请：销售先记录客户目标、业务负责人、试用范围和验收指标，再提交申请。"
                + "标准试用期为 14 天。试用开始前安排启动会议并建立验收清单；"
                + "第 7 天复盘进度，第 14 天共同确认结果。延长试用需说明原因并经销售主管批准。");
        addDocument("报价审批与有效期",
                "报价前确认产品版本、席位数量和交付范围。标准报价有效期为 30 天。"
                + "超过标准折扣权限的报价需提交主管审批，审批完成后才可发送正式报价。");
        addDocument("首次沟通与跟进记录",
                "首次沟通建议确认业务痛点、预计采购时间和决策角色。"
                + "会后 24 小时内记录跟进结果、承诺事项和下次沟通时间，并将未决问题列入待确认清单。");
    }

    private void addCustomer(String name, String email, String intention, String channel, String content,
                             String result) {
        long id = customers.create(new CreateCustomerRequest(name, email, null, intention)).id();
        followUps.create(id, new CreateFollowUpRequest(channel, content, result, null)).orElseThrow();
    }

    private void addDocument(String title, String content) {
        var document = documents.create(new CreateKnowledgeDocumentRequest(title, content));
        if (!"READY".equals(document.indexStatus())) {
            throw new IllegalStateException("Could not index demo document: " + document.id());
        }
    }
}
