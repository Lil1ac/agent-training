package com.agent.training.lab.pool.mapper;

import com.agent.training.lab.pool.dto.PoolAuditRecord;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.UUID;

@Mapper
public interface WorkflowAppPoolAuditMapper {
    int insertAudit(@Param("appId") String appId,
                    @Param("appMode") String appMode,
                    @Param("action") String action,
                    @Param("operatorUserId") UUID operatorUserId,
                    @Param("reason") String reason,
                    @Param("beforeStatus") String beforeStatus,
                    @Param("afterStatus") String afterStatus);

    List<PoolAuditRecord> listRecent(@Param("limit") int limit);
}
