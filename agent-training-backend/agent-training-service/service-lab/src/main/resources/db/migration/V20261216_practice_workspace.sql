-- 作答草稿独立于受理运行时冻结的 student_workflow。不同题目版本、起点或用户不能互相覆盖。
CREATE TABLE IF NOT EXISTS lab_practice_draft (
    user_id UUID NOT NULL,
    task_id UUID NOT NULL,
    version_id UUID NOT NULL,
    source TEXT NOT NULL CHECK (source IN ('starter','blank','solution')),
    revision BIGINT NOT NULL CHECK (revision > 0),
    graph JSONB NOT NULL CHECK (jsonb_typeof(graph)='object'),
    note TEXT NOT NULL DEFAULT '' CHECK (char_length(note)<=20000),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY(user_id, task_id, version_id, source)
);

-- 取消收藏也保留修订号，另一台设备不能用旧请求把已取消的收藏加回来。
CREATE TABLE IF NOT EXISTS lab_practice_favorite (
    user_id UUID NOT NULL,
    task_id UUID NOT NULL,
    active BOOLEAN NOT NULL,
    revision BIGINT NOT NULL CHECK (revision > 0),
    PRIMARY KEY(user_id, task_id)
);
