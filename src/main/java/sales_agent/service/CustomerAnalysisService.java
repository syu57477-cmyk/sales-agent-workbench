package sales_agent.service;

import org.springframework.stereotype.Service;
import sales_agent.ai.AiAnalysisClient;
import sales_agent.ai.AiAnalysisResult;
import sales_agent.ai.CustomerAnalysisData;
import sales_agent.ai.FollowUpAnalysisData;
import sales_agent.dto.CustomerAnalysisResponse;
import sales_agent.entity.CustomerEntity;
import sales_agent.mapper.CustomerMapper;
import sales_agent.mapper.FollowUpMapper;

import java.util.Optional;

@Service
public class CustomerAnalysisService {

    private static final int MAX_FOLLOW_UPS = 20;

    private final CustomerMapper customerMapper;
    private final FollowUpMapper followUpMapper;
    private final AiAnalysisClient aiAnalysisClient;

    public CustomerAnalysisService(
            CustomerMapper customerMapper,
            FollowUpMapper followUpMapper,
            AiAnalysisClient aiAnalysisClient
    ) {
        this.customerMapper = customerMapper;
        this.followUpMapper = followUpMapper;
        this.aiAnalysisClient = aiAnalysisClient;
    }

    public Optional<CustomerAnalysisResponse> analyze(Long customerId) {
        Optional<CustomerEntity> customer = customerMapper.findById(customerId);
        if (customer.isEmpty()) {
            return Optional.empty();
        }

        var followUps = followUpMapper.findPageByCustomerId(customerId, 0, MAX_FOLLOW_UPS).stream()
                .map(followUp -> new FollowUpAnalysisData(
                        followUp.getChannel(),
                        followUp.getContent(),
                        followUp.getResult(),
                        followUp.getNextFollowUpAt(),
                        followUp.getCreatedAt()
                ))
                .toList();
        CustomerAnalysisData data = new CustomerAnalysisData(
                customerId,
                customer.orElseThrow().getIntentionLevel(),
                followUps
        );
        AiAnalysisResult result = aiAnalysisClient.analyze(data);
        return Optional.of(result.response());
    }
}
