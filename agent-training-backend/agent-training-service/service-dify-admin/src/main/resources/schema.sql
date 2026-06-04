-- gen_random_uuid 用于数据库默认主键；业务代码也会主动生成 UUID，避免扩展缺失时插入失败。
CREATE EXTENSION IF NOT EXISTS pgcrypto;

-- 学生 Dataset 归属表：记录平台用户与 Dify dataset 的映射，避免学生看到或操作他人资料集。
CREATE TABLE IF NOT EXISTS student_dataset (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL,
    dataset_id VARCHAR(255) NOT NULL,
    dataset_name VARCHAR(255) NOT NULL,
    description TEXT,
    source_task_id UUID,
    visibility VARCHAR(32) NOT NULL DEFAULT 'PRIVATE',
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    deleted INTEGER DEFAULT 0
);

CREATE UNIQUE INDEX IF NOT EXISTS idx_student_dataset_dataset_id ON student_dataset(dataset_id) WHERE deleted = 0;
CREATE INDEX IF NOT EXISTS idx_student_dataset_user_task ON student_dataset(user_id, source_task_id) WHERE deleted = 0;
CREATE INDEX IF NOT EXISTS idx_student_dataset_visibility ON student_dataset(visibility) WHERE deleted = 0;

-- 学生 Dataset 文档上传记录：保存 Dify document 与 batch，供索引状态轮询和教师回看。
CREATE TABLE IF NOT EXISTS student_dataset_document (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL,
    dataset_id VARCHAR(255) NOT NULL,
    document_id VARCHAR(255),
    batch VARCHAR(255),
    file_name VARCHAR(512) NOT NULL,
    indexing_status VARCHAR(64),
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    deleted INTEGER DEFAULT 0
);

CREATE INDEX IF NOT EXISTS idx_student_dataset_document_dataset ON student_dataset_document(dataset_id) WHERE deleted = 0;
CREATE INDEX IF NOT EXISTS idx_student_dataset_document_user_batch ON student_dataset_document(user_id, dataset_id, batch) WHERE deleted = 0;
