package com.agent.training.resource.knowledge;
import java.time.OffsetDateTime;
import org.springframework.stereotype.Component;
/** 保留原知识库 API 使用的秒级时间戳。 */
@Component
public class KnowledgeEpochMapping {
    public Long epochSeconds(OffsetDateTime value) { return value == null ? null : value.toEpochSecond(); }
}
