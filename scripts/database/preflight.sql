-- 仅接受完整、专用的平台库。未知对象不猜测归属，也不静默删除。
-- 已启用 pgvector 时，只给分段表所属服务三种运算。用扩展成员身份和完整签名约束授权范围。
CREATE TEMP TABLE service_vector_function (func oid PRIMARY KEY) ON COMMIT DROP;
DO $$
DECLARE problem text;
BEGIN
    IF NOT (SELECT rolsuper FROM pg_roles WHERE rolname = current_user)
       OR current_database() IN ('postgres','template0','template1') THEN
        RAISE EXCEPTION 'role_isolation: use a maintenance superuser on the dedicated platform database';
    END IF;
    IF EXISTS (SELECT 1 FROM pg_namespace WHERE nspname NOT IN ('public','information_schema')
               AND nspname !~ '^pg_') THEN
        RAISE EXCEPTION 'role_isolation: unexpected application schema; review its ownership first';
    END IF;
    SELECT string_agg(table_name, ', ' ORDER BY table_name) INTO problem
    FROM service_table_owner o WHERE NOT EXISTS (
        SELECT 1 FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
        WHERE n.nspname='public' AND c.relname=o.table_name AND c.relkind='r');
    IF problem IS NOT NULL THEN
        RAISE EXCEPTION 'role_isolation: missing tables; finish schema migrations first: %', problem;
    END IF;
    SELECT string_agg(c.relname, ', ' ORDER BY c.relname) INTO problem
    FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
    WHERE n.nspname='public' AND c.relkind IN ('r','p','v','m','f')
      -- 旧版模型配额已迁至 Redis。仅允许原来的普通表留档，授权清单不再给它们分配运行账号。
      AND NOT (c.relkind='r' AND c.relname IN ('model_quota_call','model_quota_hour'))
      AND NOT EXISTS (SELECT 1 FROM service_table_owner o WHERE o.table_name=c.relname);
    IF problem IS NOT NULL THEN
        RAISE EXCEPTION 'role_isolation: unclassified relations: %', problem;
    END IF;
    -- 不允许既有高权角色/角色成员被悄悄复用，也不接管任何对象的所有者。
    IF EXISTS (SELECT 1 FROM pg_roles r WHERE r.rolname IN (SELECT role_name FROM service_table_owner)
               AND (r.rolsuper OR r.rolcreatedb OR r.rolcreaterole OR r.rolreplication OR r.rolbypassrls
                    OR r.rolinherit
                    OR EXISTS (SELECT 1 FROM pg_auth_members m WHERE m.member=r.oid)
                    OR EXISTS (SELECT 1 FROM pg_shdepend d WHERE d.refclassid='pg_authid'::regclass
                               AND d.refobjid=r.oid AND d.deptype='o'))) THEN
        RAISE EXCEPTION 'role_isolation: existing runtime role has elevated attributes, membership or ownership';
    END IF;
    -- 扩展归属由 pg_depend 确认，不按函数名或前缀放行。
    -- pgvector 成员还必须由扩展所有者持有并以调用者权限执行。
    IF EXISTS (SELECT 1 FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace
               WHERE n.nspname='public' AND NOT EXISTS (
                   SELECT 1 FROM pg_depend d JOIN pg_extension e ON e.oid=d.refobjid
                   WHERE d.classid='pg_proc'::regclass AND d.objid=p.oid
                     AND d.refclassid='pg_extension'::regclass AND d.deptype='e'
                     AND (e.extname IN ('pgcrypto','uuid-ossp')
                          OR (e.extname='vector' AND NOT p.prosecdef AND p.proowner=e.extowner)))
               AND (p.proname NOT IN ('lab_advance_graph_revision','task_publication_immutable','update_updated_at_column',
                    'lab_bind_exam_run','lab_bind_exam_answer','lab_exam_verdict','lab_exam_settle','lab_lock_submitted_exam_progress',
                    'lab_stamp_auto_verdict','lab_submission_notice')
                    OR p.prosecdef OR p.pronargs<>0 OR p.prorettype<>'trigger'::regtype)) THEN
        RAISE EXCEPTION 'role_isolation: unclassified or privileged public function';
    END IF;
    IF EXISTS (SELECT 1 FROM pg_attribute WHERE attrelid='public.knowledge_native_segment'::regclass
               AND attname='embedding_vec' AND NOT attisdropped) THEN
        INSERT INTO service_vector_function
        SELECT p.oid FROM pg_proc p
        JOIN pg_depend d ON d.classid='pg_proc'::regclass AND d.objid=p.oid AND d.deptype='e'
        JOIN pg_extension e ON d.refclassid='pg_extension'::regclass AND d.refobjid=e.oid
        WHERE e.extname='vector' AND NOT p.prosecdef AND p.proowner=e.extowner
          AND p.oid IN (to_regprocedure('public.vector_in(cstring,oid,integer)'),
                        to_regprocedure('public.vector(public.vector,integer,boolean)'),
                        to_regprocedure('public.cosine_distance(public.vector,public.vector)'));
        IF (SELECT count(*) FROM service_vector_function)<>3 THEN
            RAISE EXCEPTION 'role_isolation: pgvector functions missing or incompatible';
        END IF;
    END IF;
    IF EXISTS (SELECT 1 FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
               WHERE n.nspname='public' AND c.relkind='S' AND NOT EXISTS (
                   SELECT 1 FROM pg_depend d JOIN pg_class t ON t.oid=d.refobjid
                   WHERE d.classid='pg_class'::regclass AND d.objid=c.oid
                     AND d.refclassid='pg_class'::regclass AND d.deptype IN ('a','i')
          AND t.relname IN (SELECT table_name FROM service_table_owner))) THEN
        RAISE EXCEPTION 'role_isolation: sequence without classified owning table';
    END IF;
END $$;
