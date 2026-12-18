package com.agent.training.lab.core.trial;

import com.agent.training.common.exception.BusinessException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

import static com.agent.training.lab.core.trial.KnowledgeTrial.Execution;

/** 单条语句只处理本地状态。检索、推理及跨服务鉴权均不持有数据库事务。 */
@Repository
@RequiredArgsConstructor
class KnowledgeTrialStore {
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    record Claim(UUID owner, UUID runId, UUID token, String log) {}

    boolean savedRetrieval(UUID owner, KnowledgeTrial.Experiment experiment, UUID dataset) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM student_workflow
                    WHERE user_id=? AND task_id=? AND task_version_id=?
                      AND mode='experiment' AND exam_id IS NULL AND deleted=0
                      AND graph_data @> jsonb_build_object('nodes', jsonb_build_array(jsonb_build_object('data',
                          jsonb_build_object('type','knowledge-retrieval','dataset_id',CAST(? AS text)))))
                )
                """, Boolean.class, owner, experiment.taskId(), experiment.versionId(), dataset.toString()));
    }

    Optional<Execution> find(UUID owner, UUID runId, String expectedHash) {
        return jdbc.query("""
                SELECT request_hash, status, expires_at > clock_timestamp() AS valid, execution
                FROM lab_knowledge_trial WHERE owner_id=? AND run_id=?
                """, (rs, row) -> {
            if (!rs.getBoolean("valid")) throw new BusinessException(409, "试验记录已过期，请重新开始");
            if (expectedHash != null && !expectedHash.equals(rs.getString("request_hash"))) {
                throw new BusinessException(409, "试验参数或资源版本已变化，请新建试验");
            }
            if (!"DONE".equals(rs.getString("status"))) {
                throw new BusinessException(409, "试验正在运行或结果未确认，请勿重复提交");
            }
            try {
                return json.readValue(rs.getString("execution"), Execution.class);
            } catch (JsonProcessingException invalid) {
                throw new BusinessException(409, "试验记录无法读取，请重新开始");
            }
        }, owner, runId).stream().findFirst();
    }

    Claim reserve(UUID owner, UUID runId, String hash) {
        jdbc.update("""
                UPDATE lab_knowledge_trial SET status='UNKNOWN', node_log=NULL
                WHERE owner_id=? AND status='RUNNING' AND claim_until<=clock_timestamp()
                """, owner);
        UUID token = UUID.randomUUID();
        int count = jdbc.update("""
                INSERT INTO lab_knowledge_trial(owner_id,run_id,request_hash,claim_token,status,node_log)
                VALUES (?,?,?,?,'RUNNING','{}') ON CONFLICT DO NOTHING
                """, owner, runId, hash, token);
        if (count == 0) throw new BusinessException(409, "已有试验正在运行或请求已提交");
        return new Claim(owner, runId, token, "{}");
    }

    /** 仅显式恢复同一请求，绝不在未找到记录时创建试验或抢走有效租约。 */
    Claim resume(UUID owner, UUID runId, String hash) {
        var token = UUID.randomUUID();
        return jdbc.query("""
                UPDATE lab_knowledge_trial SET claim_token=?,claim_until=clock_timestamp()+interval '2 minutes'
                 WHERE owner_id=? AND run_id=? AND request_hash=? AND status='RUNNING' AND node_log IS NOT NULL
                       AND claim_until<=clock_timestamp() AND expires_at>clock_timestamp()
                RETURNING node_log
                """, (row, index) -> new Claim(owner, runId, token, row.getString(1)), token, owner, runId, hash)
                .stream().findFirst().orElseThrow(() -> new BusinessException(409, "暂无可恢复的试验，请先查询结果"));
    }

    TrialNodeJournal journal(Claim claim) {
        try {
            return new TrialNodeJournal(json.readValue(claim.log(), new TypeReference<>() {}), snapshot -> {
                String payload = json.valueToTree(snapshot).toString();
                if (jdbc.update("""
                        UPDATE lab_knowledge_trial SET node_log=?
                         WHERE owner_id=? AND run_id=? AND claim_token=? AND status='RUNNING'
                           AND claim_until>clock_timestamp() AND expires_at>clock_timestamp()
                        """, payload, claim.owner(), claim.runId(), claim.token()) != 1) {
                    throw new BusinessException(409, "试验已过期，节点结果已丢弃");
                }
            });
        } catch (JsonProcessingException invalid) {
            throw new BusinessException(409, "试验检查点不可用");
        }
    }

    void complete(Claim claim, Execution execution) {
        String payload;
        try {
            payload = json.writeValueAsString(execution);
        } catch (JsonProcessingException invalid) {
            throw new BusinessException(500, "试验记录保存失败");
        }
        int count = jdbc.update("""
                UPDATE lab_knowledge_trial SET status='DONE', execution=?, node_log=NULL, expires_at=clock_timestamp()+interval '30 minutes'
                WHERE owner_id=? AND run_id=? AND claim_token=? AND status='RUNNING' AND claim_until>clock_timestamp()
                    AND expires_at>clock_timestamp()
                """, payload, claim.owner(), claim.runId(), claim.token());
        if (count != 1) throw new BusinessException(409, "试验执行已过期，迟到结果已丢弃");
    }

    void abandon(Claim claim) {
        jdbc.update("""
                UPDATE lab_knowledge_trial SET status='UNKNOWN', node_log=NULL
                WHERE owner_id=? AND run_id=? AND claim_token=? AND status='RUNNING'
                """, claim.owner(), claim.runId(), claim.token());
    }

    void expire() {
        jdbc.update("""
                UPDATE lab_knowledge_trial SET status='EXPIRED', execution=NULL, node_log=NULL
                WHERE status<>'EXPIRED' AND expires_at<=CURRENT_TIMESTAMP
                """);
        jdbc.update("DELETE FROM lab_knowledge_trial WHERE expires_at<=CURRENT_TIMESTAMP-interval '1 day'");
    }
}
