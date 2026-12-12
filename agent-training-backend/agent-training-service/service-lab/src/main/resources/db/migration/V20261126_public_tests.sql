-- 旧记录默认只对名单成员开放，公开测试开始后可长期参加。
ALTER TABLE lab_exam ADD COLUMN IF NOT EXISTS public_test BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE lab_exam ALTER COLUMN ends_at DROP NOT NULL;

-- 公开测试由 Lab 在首次参加时分配编号。序列按连接缓存，参加操作不锁整场成绩行。
CREATE SEQUENCE IF NOT EXISTS lab_test_participant_seq AS integer CACHE 32 OWNED BY lab_exam_candidate.seat;
ALTER TABLE lab_exam_candidate ALTER COLUMN seat SET DEFAULT nextval('lab_test_participant_seq');

-- 公开测试发布后即可提交，发布时间仅用于目录排序。历史试卷仍使用原有时间边界。
CREATE OR REPLACE FUNCTION lab_bind_exam_answer() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    attempt lab_workflow_run%ROWTYPE;
    paper lab_exam%ROWTYPE;
BEGIN
    SELECT * INTO STRICT attempt FROM lab_workflow_run WHERE id=NEW.submitted_run_id;
    IF attempt.exam_id IS NULL THEN RETURN NEW; END IF;
    SELECT * INTO STRICT paper FROM lab_exam WHERE id=attempt.exam_id FOR SHARE;
    IF (NOT paper.public_test AND (clock_timestamp() < paper.starts_at OR clock_timestamp() >= paper.ends_at))
       OR paper.finalized_at IS NOT NULL
       OR attempt.status <> 'SUCCEEDED' OR attempt.mode <> 'standard' OR NOT EXISTS (
           SELECT 1 FROM lab_exam_question WHERE exam_id=paper.id AND task_id=attempt.task_id AND version_id=attempt.task_version_id)
    THEN RAISE EXCEPTION '该提交已关闭或题目版本不匹配'; END IF;
    INSERT INTO lab_exam_answer(submitted_run_id,exam_id,student_id,task_id)
        VALUES(attempt.id,paper.id,attempt.user_id,attempt.task_id);
    RETURN NEW;
END;
$$;
