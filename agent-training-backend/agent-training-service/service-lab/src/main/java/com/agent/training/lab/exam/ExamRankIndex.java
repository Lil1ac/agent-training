package com.agent.training.lab.exam;

import com.agent.training.lab.exam.ExamBoardService.*;

import jakarta.annotation.PreDestroy;

import org.slf4j.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
public class ExamRankIndex {
    private static final Logger LOG = LoggerFactory.getLogger(ExamRankIndex.class);
    private final JdbcTemplate db;
    private final StringRedisTemplate redis;
    private final Mode mode;
    private final Set<UUID> pending = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean active = new AtomicBoolean();
    private final ExecutorService worker =
            Executors.newSingleThreadExecutor(
                    job -> {
                        Thread thread = new Thread(job, "exam-rank-sync");
                        thread.setDaemon(true);
                        return thread;
                    });
    private static final String CHECK =
            """
            local v=redis.call('GET',KEYS[1])
            if v and (redis.call('ZCARD',KEYS[2])~=redis.call('HLEN',KEYS[3]) or
                      (tonumber(v)>0 and redis.call('ZCARD',KEYS[2])==0)) then v=false end
            """;
    private static final DefaultRedisScript<Long> APPLY =
            new DefaultRedisScript<>(
                    CHECK
                            + """
            if not v then redis.call('DEL',unpack(KEYS)); v='0' end
            for i=1,#ARGV,4 do
                local seq=tonumber(ARGV[i])
                if seq>tonumber(v)+1 then return tonumber(v) end
                if seq==tonumber(v)+1 then
                    redis.call('ZADD',KEYS[2],ARGV[i+2],ARGV[i+1])
                    redis.call('HSET',KEYS[3],ARGV[i+1],ARGV[i+3])
                    v=ARGV[i]
                end
            end
            redis.call('SET',KEYS[1],v)
            -- 成绩事实可重放，最后一次索引写入七天后释放闲置榜单。
            for _,key in ipairs(KEYS) do redis.call('EXPIRE',key,604800) end
            return tonumber(v)
            """,
                    Long.class);

    @SuppressWarnings("rawtypes")
    private static final DefaultRedisScript<List> READ =
            new DefaultRedisScript<>(
                    CHECK
                            + """
            if not v or tonumber(v)<tonumber(ARGV[1]) then return {} end
            local out={'ok'}
            local mine=redis.call('ZSCORE',KEYS[2],ARGV[2])
            if mine then
                table.insert(out,mine); table.insert(out,redis.call('HGET',KEYS[3],ARGV[2]))
                table.insert(out,tostring(1+redis.call('ZCOUNT',KEYS[2],'('..mine,'+inf')))
            else table.insert(out,''); table.insert(out,''); table.insert(out,'') end
            local rows=redis.call('ZREVRANGE',KEYS[2],0,49,'WITHSCORES')
            for i=1,#rows,2 do
                table.insert(out,rows[i]); table.insert(out,rows[i+1])
                table.insert(out,redis.call('HGET',KEYS[3],rows[i]))
            end
            return out
            """,
                    List.class);

    public ExamRankIndex(
            JdbcTemplate db,
            StringRedisTemplate redis,
            @Value("${exam.board.mode:DATABASE}") Mode mode) {
        this.db = db;
        this.redis = redis;
        this.mode = mode;
    }

    private static List<String> keys(UUID exam) {
        // 十位编号覆盖正整数范围。新命名空间可从已有事件重建，避免新旧编码混排。
        String prefix = "exam:{" + exam + "}:rank2:";
        return List.of(prefix + "version", prefix + "scores", prefix + "graded");
    }

    public void schedule(UUID exam) {
        pending.add(exam);
    }

    @Scheduled(fixedDelayString = "${exam.board.sync-ms:100}")
    public void sync() {
        if (mode != Mode.ZSET || !active.compareAndSet(false, true)) return;
        // Redis 超时不能占用 Lab 用于判题、运行调度和审计的定时线程。
        worker.execute(
                () -> {
                    try {
                        syncPending();
                    } catch (DataAccessException ex) {
                        LOG.debug("考试索引暂时不可用", ex);
                    } finally {
                        active.set(false);
                    }
                });
    }

    @PreDestroy
    void close() {
        worker.shutdownNow();
    }

    private void syncPending() {
        pending.addAll(
                db.queryForList(
                        "SELECT id FROM lab_exam WHERE indexed_version<board_version AND"
                            + " finalized_at IS NULL ORDER BY id LIMIT 64",
                        UUID.class));
        for (UUID exam : List.copyOf(pending)) {
            pending.remove(exam);
            try {
                replay(exam);
            } catch (DataAccessException ex) {
                pending.add(exam);
                LOG.debug("考试索引同步暂缓 exam={}", exam, ex);
                break;
            }
        }
    }

    private record Change(long version, int seat, int score, int graded) {}

    private String member(int seat) {
        return String.format(Locale.ROOT, "%010d", seat);
    }

    private void replay(UUID exam) {
        List<String> keys = keys(exam);
        String previous = redis.opsForValue().get(keys.get(0));
        long version = previous == null ? 0 : Long.parseLong(previous);
        List<Change> chunk =
                db.query(
                        """
                SELECT version,seat,score,graded FROM lab_exam_score_event WHERE exam_id=? AND version>? ORDER BY version LIMIT 256
                """,
                        (r, n) -> new Change(r.getLong(1), r.getInt(2), r.getInt(3), r.getInt(4)),
                        exam,
                        version);
        List<String> args = new ArrayList<>(chunk.size() * 4);
        for (Change c : chunk) {
            args.add(Long.toString(c.version));
            args.add(member(c.seat));
            args.add(Integer.toString(c.score));
            args.add(Integer.toString(c.graded));
        }
        Long applied = redis.execute(APPLY, keys, args.toArray());
        if (applied != null && applied > 0)
            db.update(
                    "UPDATE lab_exam SET indexed_version=? WHERE id=? AND indexed_version<?",
                    applied,
                    exam,
                    applied);
        if (chunk.size() == 256 || applied == null || applied < version) schedule(exam);
    }

    @SuppressWarnings("unchecked")
    public Board read(UUID exam, long version, Integer seat) {
        List<String> values =
                redis.execute(
                        READ, keys(exam), Long.toString(version), seat == null ? "" : member(seat));
        if (values == null || values.isEmpty()) return null;
        Row mine =
                values.get(1).isEmpty()
                        ? null
                        : new Row(
                                seat,
                                Integer.parseInt(values.get(1)),
                                Integer.parseInt(values.get(2)),
                                Long.parseLong(values.get(3)));
        List<Row> top = new ArrayList<>();
        int previous = -1, rank = 0;
        for (int i = 4; i < values.size(); i += 3) {
            int score = Integer.parseInt(values.get(i + 1));
            if (previous != score) {
                rank = top.size() + 1;
                previous = score;
            }
            top.add(
                    new Row(
                            Integer.parseInt(values.get(i)),
                            score,
                            Integer.parseInt(values.get(i + 2)),
                            rank));
        }
        return new Board(top, mine, false, false);
    }
}
