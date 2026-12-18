package com.agent.training.lab.core.evaluation;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.agent.training.lab.core.evaluation.MeetingNotesEvaluationStore.Claim;

/** 只接受服务端产生的作答。阅卷策略变更或材料损坏时禁止改用新策略或重跑学生图。 */
final class GradingCheckpoints {
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;

    GradingCheckpoints(JdbcTemplate jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    String policy(Claim claim, Object config, String instructions) {
        try {
            // 包括发布时锁定的模型、资料版本和题库。Map 的迭代顺序不属于评分策略。
            return digest(mapper.writer().with(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
                    .writeValueAsString(List.of("grading-v1", claim.kind(), claim.caseIndex(), config, instructions)));
        } catch (JsonProcessingException invalid) {
            throw new IllegalStateException("无法核验评分策略", invalid);
        }
    }

    void insert(Claim claim, UUID version, String policy, GradingWork work) {
        if (!work.needsJudge()) throw new IllegalArgumentException("只能保存待评分的作答");
        try {
            String material = mapper.writeValueAsString(work);
            // 主键冲突必须回滚交接事务，不能覆盖已有作答。
            jdbc.update("""
                    INSERT INTO lab_evaluation_answer(submitted_run_id, case_index, task_version_id, policy_hash, input_hash, material)
                    VALUES (?, ?, ?, ?, ?, ?)
                    """, claim.id(), claim.caseIndex(), version, policy, digest(material), material);
        } catch (JsonProcessingException invalid) {
            throw new IllegalStateException("无法保存评分输入", invalid);
        }
    }

    Optional<GradingWork> read(Claim claim, UUID version, String policy) {
        return jdbc.query("""
                SELECT task_version_id, policy_hash, input_hash, material FROM lab_evaluation_answer
                 WHERE submitted_run_id=? AND case_index=?
                """, (row, index) -> {
            String material = row.getString("material");
            if (!version.equals(row.getObject("task_version_id", UUID.class))
                    || !policy.equals(row.getString("policy_hash"))
                    || !digest(material).equals(row.getString("input_hash"))) {
                throw new IllegalStateException("原作答与评分版本不匹配");
            }
            try {
                var work = mapper.readValue(material, GradingWork.class);
                if (!work.needsJudge()) throw new IllegalStateException("原作答状态无效");
                return work;
            } catch (JsonProcessingException invalid) {
                throw new IllegalStateException("无法读取评分输入", invalid);
            }
        }, claim.id(), claim.caseIndex()).stream().findFirst();
    }

    private static String digest(String input) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(input.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException(unavailable);
        }
    }
}
