-- Lab 持有答题与成绩。只在首次访问时从 Task 的不可变试卷复制运行所需信息。
CREATE TABLE IF NOT EXISTS lab_exam (
    id UUID PRIMARY KEY, owner_id UUID NOT NULL, title TEXT NOT NULL,
    starts_at TIMESTAMPTZ NOT NULL, ends_at TIMESTAMPTZ NOT NULL, freeze_at TIMESTAMPTZ,
    finalized_at TIMESTAMPTZ, board_version BIGINT NOT NULL DEFAULT 0, indexed_version BIGINT NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS ix_exam_pending_index ON lab_exam(id) WHERE indexed_version<board_version;
CREATE TABLE IF NOT EXISTS lab_exam_question (
    exam_id UUID NOT NULL REFERENCES lab_exam(id), task_id UUID NOT NULL, version_id UUID NOT NULL,
    title TEXT NOT NULL, ordinal INTEGER NOT NULL, max_points INTEGER NOT NULL CHECK (max_points BETWEEN 1 AND 1000),
    PRIMARY KEY(exam_id, task_id)
);
CREATE TABLE IF NOT EXISTS lab_exam_candidate (
    exam_id UUID NOT NULL REFERENCES lab_exam(id), student_id UUID NOT NULL, seat INTEGER NOT NULL,
    entered_at TIMESTAMPTZ, score INTEGER NOT NULL DEFAULT 0, graded INTEGER NOT NULL DEFAULT 0,
    public_score INTEGER NOT NULL DEFAULT 0, public_graded INTEGER NOT NULL DEFAULT 0,
    PRIMARY KEY(exam_id,student_id), UNIQUE(exam_id,seat)
);
CREATE INDEX IF NOT EXISTS ix_exam_score ON lab_exam_candidate(exam_id,score DESC,seat DESC) INCLUDE(graded) WHERE graded>0;
CREATE INDEX IF NOT EXISTS ix_exam_public_score ON lab_exam_candidate(exam_id,public_score DESC,seat DESC) INCLUDE(public_graded) WHERE public_graded>0;
CREATE TABLE IF NOT EXISTS lab_exam_answer (
    submitted_run_id UUID PRIMARY KEY REFERENCES lab_workflow_submission(submitted_run_id),
    exam_id UUID NOT NULL, student_id UUID NOT NULL, task_id UUID NOT NULL, points INTEGER,
    UNIQUE(exam_id,student_id,task_id),
    FOREIGN KEY(exam_id,student_id) REFERENCES lab_exam_candidate(exam_id,student_id),
    FOREIGN KEY(exam_id,task_id) REFERENCES lab_exam_question(exam_id,task_id)
);
CREATE INDEX IF NOT EXISTS ix_exam_ungraded ON lab_exam_answer(exam_id) WHERE points IS NULL;
CREATE TABLE IF NOT EXISTS lab_exam_score_event (
    exam_id UUID NOT NULL REFERENCES lab_exam(id), version BIGINT NOT NULL, seat INTEGER NOT NULL,
    score INTEGER NOT NULL, graded INTEGER NOT NULL, created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    PRIMARY KEY(exam_id,version)
);

ALTER TABLE student_workflow ADD COLUMN IF NOT EXISTS exam_id UUID REFERENCES lab_exam(id);
DROP INDEX IF EXISTS idx_student_workflow_user_task_mode;
CREATE UNIQUE INDEX IF NOT EXISTS ix_student_progress_scope ON student_workflow(user_id,task_id,mode,exam_id)
    NULLS NOT DISTINCT WHERE deleted=0;
ALTER TABLE lab_workflow_run ADD COLUMN IF NOT EXISTS exam_id UUID REFERENCES lab_exam(id);
ALTER TABLE lab_workflow_run DROP CONSTRAINT IF EXISTS lab_workflow_run_user_id_task_id_mode_request_id_key;
CREATE UNIQUE INDEX IF NOT EXISTS ix_lab_scoped_request ON lab_workflow_run(user_id,task_id,mode,request_id,exam_id) NULLS NOT DISTINCT;

-- 交卷成功后，先到达的保存或重置也不能覆盖正式答卷的进度。
CREATE OR REPLACE FUNCTION lab_lock_submitted_exam_progress() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.exam_id IS NOT NULL AND OLD.submitted_run_id IS NOT NULL AND
       ROW(NEW.graph_data,NEW.status,NEW.completed_steps,NEW.current_step_index,NEW.submitted_run_id,NEW.deleted)
       IS DISTINCT FROM ROW(OLD.graph_data,OLD.status,OLD.completed_steps,OLD.current_step_index,OLD.submitted_run_id,OLD.deleted)
    THEN RAISE EXCEPTION '此题已正式交卷'; END IF;
    RETURN NEW;
END;
$$;
CREATE OR REPLACE TRIGGER lab_lock_submitted_exam_progress BEFORE UPDATE ON student_workflow
    FOR EACH ROW EXECUTE FUNCTION lab_lock_submitted_exam_progress();

CREATE OR REPLACE FUNCTION lab_bind_exam_run() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    SELECT exam_id INTO NEW.exam_id FROM student_workflow WHERE id=NEW.progress_id;
    RETURN NEW;
END;
$$;
CREATE OR REPLACE TRIGGER lab_bind_exam_run BEFORE INSERT ON lab_workflow_run
    FOR EACH ROW EXECUTE FUNCTION lab_bind_exam_run();

-- 正式交卷与现有交卷凭据同一事务。数据库再次校时，覆盖请求与截止/最终发布并发的情况。
CREATE OR REPLACE FUNCTION lab_bind_exam_answer() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    attempt lab_workflow_run%ROWTYPE;
    paper lab_exam%ROWTYPE;
BEGIN
    SELECT * INTO STRICT attempt FROM lab_workflow_run WHERE id=NEW.submitted_run_id;
    IF attempt.exam_id IS NULL THEN RETURN NEW; END IF;
    SELECT * INTO STRICT paper FROM lab_exam WHERE id=attempt.exam_id FOR SHARE;
    IF clock_timestamp() < paper.starts_at OR clock_timestamp() >= paper.ends_at OR paper.finalized_at IS NOT NULL
       OR attempt.status <> 'SUCCEEDED' OR attempt.mode <> 'standard' OR NOT EXISTS (
           SELECT 1 FROM lab_exam_question WHERE exam_id=paper.id AND task_id=attempt.task_id AND version_id=attempt.task_version_id)
    THEN RAISE EXCEPTION '考试已截止或交卷版本不匹配'; END IF;
    INSERT INTO lab_exam_answer(submitted_run_id,exam_id,student_id,task_id)
        VALUES(attempt.id,paper.id,attempt.user_id,attempt.task_id);
    RETURN NEW;
END;
$$;
CREATE OR REPLACE TRIGGER lab_bind_exam_answer AFTER INSERT ON lab_workflow_submission
    FOR EACH ROW EXECUTE FUNCTION lab_bind_exam_answer();

-- 整题已有失败时仍可能有分数待定。考试按用例给部分分，须保留教师复核入口。
CREATE OR REPLACE FUNCTION lab_exam_verdict() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.status IN ('PASSED','FAILED') AND EXISTS
            (SELECT 1 FROM lab_exam_answer WHERE submitted_run_id=NEW.submitted_run_id)
       AND (NEW.total_cases IS NULL OR NEW.total_cases<=0 OR jsonb_array_length(NEW.case_results)<>NEW.total_cases
            OR EXISTS (SELECT 1 FROM jsonb_array_elements(NEW.case_results) c
                       WHERE COALESCE(c->>'status','') NOT IN ('PASSED','FAILED')))
    THEN NEW.status := 'REVIEW_REQUIRED'; END IF;
    RETURN NEW;
END;
$$;
CREATE OR REPLACE TRIGGER lab_exam_verdict BEFORE INSERT OR UPDATE ON lab_workflow_evaluation
    FOR EACH ROW EXECUTE FUNCTION lab_exam_verdict();

-- 自动判定与教师复核共用此结算点。分值以百分之一分保存，重复写入同一终态不会重复加分。
CREATE OR REPLACE FUNCTION lab_exam_settle() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    answer lab_exam_answer%ROWTYPE;
    paper lab_exam%ROWTYPE;
    candidate lab_exam_candidate%ROWTYPE;
    earned INTEGER;
    delta INTEGER;
    newly_graded INTEGER;
    visible_now BOOLEAN;
BEGIN
    IF NEW.status NOT IN ('PASSED','FAILED') THEN RETURN NEW; END IF;
    SELECT * INTO answer FROM lab_exam_answer WHERE submitted_run_id=NEW.submitted_run_id FOR UPDATE;
    IF NOT FOUND THEN RETURN NEW; END IF;
    SELECT round(100::numeric*q.max_points*(SELECT count(*) FROM jsonb_array_elements(NEW.case_results) c
                 WHERE c->>'status'='PASSED')/NEW.total_cases)::integer
      INTO STRICT earned FROM lab_exam_question q WHERE q.exam_id=answer.exam_id AND q.task_id=answer.task_id;
    IF earned IS NOT DISTINCT FROM answer.points THEN RETURN NEW; END IF;
    -- 同场成绩变更在一个很短的本地事务中取得连续序号，消费者可检测缺口并按序重放。
    UPDATE lab_exam SET board_version=board_version+1 WHERE id=answer.exam_id AND finalized_at IS NULL RETURNING * INTO STRICT paper;
    visible_now := paper.freeze_at IS NULL OR clock_timestamp()<paper.freeze_at;
    delta := earned-COALESCE(answer.points,0);
    newly_graded := CASE WHEN answer.points IS NULL THEN 1 ELSE 0 END;
    UPDATE lab_exam_answer SET points=earned WHERE submitted_run_id=answer.submitted_run_id;
    UPDATE lab_exam_candidate SET score=score+delta, graded=graded+newly_graded,
        public_score=CASE WHEN visible_now THEN score+delta ELSE public_score END,
        public_graded=CASE WHEN visible_now THEN graded+newly_graded ELSE public_graded END
        WHERE exam_id=answer.exam_id AND student_id=answer.student_id RETURNING * INTO STRICT candidate;
    INSERT INTO lab_exam_score_event(exam_id,version,seat,score,graded)
        VALUES(answer.exam_id,paper.board_version,candidate.seat,candidate.score,candidate.graded);
    RETURN NEW;
END;
$$;
CREATE OR REPLACE TRIGGER lab_exam_settle AFTER INSERT OR UPDATE OF status,case_results ON lab_workflow_evaluation
    FOR EACH ROW EXECUTE FUNCTION lab_exam_settle();
