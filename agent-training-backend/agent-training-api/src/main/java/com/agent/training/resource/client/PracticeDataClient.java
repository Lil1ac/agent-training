package com.agent.training.resource.client;

import com.agent.training.common.config.FeignInnerConfig;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.List;

/** 只能通过部署时批准的服务查询。调用方无法传地址、凭据或查询语言。 */
@FeignClient(name = "agent-service-resource", contextId = "practiceDataClient", configuration = FeignInnerConfig.class)
public interface PracticeDataClient {
    record Query(String tool, String text) {}
    record Receipt(String tool, String subject, List<String> terms, String text, String weather, String venue,
                   String provider, String observedAt, String targetDate, long revision) {}

    @PostMapping("/internal/practice-data/lookup")
    Receipt lookup(@RequestBody Query input);
}
