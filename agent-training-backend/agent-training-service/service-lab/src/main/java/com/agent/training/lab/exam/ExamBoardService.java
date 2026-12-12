package com.agent.training.lab.exam;

import com.agent.training.common.auth.RequestIdentity;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.*;

@Service
public class ExamBoardService {
    public enum Mode {
        DATABASE,
        TOP_CACHE,
        ZSET
    }

    /** 分数统一为百分之一分。座号是本场化名，也是平分时稳定的分页顺序。 */
    public record Row(int seat, int score, int graded, long rank) {}

    public record Board(List<Row> top, Row mine, boolean frozen, boolean finalized) {}

    private static final TypeReference<List<Row>> ROWS = new TypeReference<>() {};
    private final JdbcTemplate db;
    private final StringRedisTemplate redis;
    private final ObjectMapper json;
    private final ExamRankIndex index;
    private final ExamRuntime exams;
    private final Mode mode;
    private final Counter cacheHits, fallbacks;

    public ExamBoardService(
            JdbcTemplate db,
            StringRedisTemplate redis,
            ObjectMapper json,
            ExamRankIndex index,
            ExamRuntime exams,
            MeterRegistry metrics,
            @Value("${exam.board.mode:DATABASE}") Mode mode) {
        this.exams = exams;
        this.db = db;
        this.redis = redis;
        this.json = json;
        this.index = index;
        this.mode = mode;
        this.cacheHits =
                metrics.counter("exam.board.cache.reads", "mode", mode.name(), "result", "hit");
        this.fallbacks =
                metrics.counter(
                        "exam.board.cache.reads", "mode", mode.name(), "result", "fallback");
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Board read(UUID id, RequestIdentity who) {
        // 名单、版本号和回源读使用同一快照，成绩结算时也不会拼出两个版本的榜首和个人名次。
        ExamRuntime.Access access = exams.localAccess(id, who);
        if (access == null) return null;
        if (!access.publicTest() && !access.teacher() && java.time.OffsetDateTime.now().isBefore(access.startsAt()))
            throw ExamRuntime.denied();
        boolean frozen = access.frozen(), finalized = access.finalizedAt() != null;
        // 封榜/终榜始终来自权威视图。教师可独立查看仍在变化的实时成绩。
        if (frozen || finalized || mode == Mode.DATABASE)
            return database(access, frozen, finalized);
        if (mode == Mode.ZSET) {
            try {
                Board cached = index.read(access.id(), access.version(), access.seat());
                if (cached != null) {
                    cacheHits.increment();
                    return cached;
                }
            } catch (DataAccessException unavailable) {
                /* Redis 故障时仍可核对成绩。 */
            }
            index.schedule(access.id());
            fallbacks.increment();
            return database(access, false, false);
        }
        String key = "exam:{" + access.id() + "}:top:" + access.version();
        List<Row> top = null;
        try {
            String value = redis.opsForValue().get(key);
            if (value != null) {
                top = json.readValue(value, ROWS);
                cacheHits.increment();
            }
        } catch (DataAccessException | java.io.IOException unavailable) {
            /* 回源数据库。 */
        }
        if (top == null) {
            top = top(access.id(), false);
            fallbacks.increment();
            try {
                redis.opsForValue().set(key, json.writeValueAsString(top), Duration.ofSeconds(1));
            } catch (DataAccessException | java.io.IOException unavailable) {
                /* 数据库结果仍然有效。 */
            }
        }
        return new Board(top, mine(access.id(), access.seat(), false), false, false);
    }

    private Board database(ExamRuntime.Access a, boolean frozen, boolean finalized) {
        return new Board(top(a.id(), frozen), mine(a.id(), a.seat(), frozen), frozen, finalized);
    }

    private List<Row> top(UUID exam, boolean frozen) {
        String score = frozen ? "public_score" : "score",
                graded = frozen ? "public_graded" : "graded";
        // 先通过索引取前 50 行，再只在这 50 行内计算并列名次，边界并列名次仍正确。
        String sql =
                "SELECT seat,points,done,rank() OVER(ORDER BY points DESC) FROM (SELECT seat,"
                        + score
                        + " AS points,"
                        + graded
                        + " AS done FROM lab_exam_candidate WHERE exam_id=? AND "
                        + graded
                        + ">0 ORDER BY "
                        + score
                        + " DESC,seat DESC LIMIT 50) t ORDER BY points DESC,seat DESC";
        return db.query(
                sql, (r, n) -> new Row(r.getInt(1), r.getInt(2), r.getInt(3), r.getLong(4)), exam);
    }

    private Row mine(UUID exam, Integer seat, boolean frozen) {
        if (seat == null) return null;
        String score = frozen ? "public_score" : "score",
                graded = frozen ? "public_graded" : "graded";
        String sql =
                "SELECT c.seat,c."
                        + score
                        + ",c."
                        + graded
                        + ",1+(SELECT count(*) FROM lab_exam_candidate x WHERE x.exam_id=c.exam_id"
                        + " AND x."
                        + graded
                        + ">0 AND x."
                        + score
                        + ">c."
                        + score
                        + ") FROM lab_exam_candidate c WHERE c.exam_id=? AND c.seat=? AND c."
                        + graded
                        + ">0";
        return db
                .query(
                        sql,
                        (r, n) -> new Row(r.getInt(1), r.getInt(2), r.getInt(3), r.getLong(4)),
                        exam,
                        seat)
                .stream()
                .findFirst()
                .orElse(null);
    }
}
