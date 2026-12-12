-- 仅接受完整、专用的平台库。未知对象不猜测归属，也不静默删除。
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
      AND NOT EXISTS (SELECT 1 FROM service_table_owner o WHERE o.table_name=c.relname)
      AND NOT EXISTS (SELECT 1 FROM service_retired_table o WHERE o.table_name=c.relname);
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
    -- 只允许已知触发器及标准加密/UUID 扩展。旧库使用 uuid-ossp 生成默认主键。
    IF EXISTS (SELECT 1 FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace
               WHERE n.nspname='public' AND NOT EXISTS (
                   SELECT 1 FROM pg_depend d JOIN pg_extension e ON e.oid=d.refobjid
                   WHERE d.classid='pg_proc'::regclass AND d.objid=p.oid
                     AND d.refclassid='pg_extension'::regclass AND d.deptype='e' AND e.extname IN ('pgcrypto','uuid-ossp'))
               AND (p.proname NOT IN ('lab_advance_graph_revision','task_publication_immutable','update_updated_at_column',
                    'lab_bind_exam_run','lab_bind_exam_answer','lab_exam_verdict','lab_exam_settle','lab_lock_submitted_exam_progress',
                    'lab_stamp_auto_verdict','lab_submission_notice')
                    OR p.prosecdef OR p.pronargs<>0 OR p.prorettype<>'trigger'::regtype)) THEN
        RAISE EXCEPTION 'role_isolation: unclassified or privileged public function';
    END IF;
    IF EXISTS (SELECT 1 FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
               WHERE n.nspname='public' AND c.relkind='S' AND NOT EXISTS (
                   SELECT 1 FROM pg_depend d JOIN pg_class t ON t.oid=d.refobjid
                   WHERE d.classid='pg_class'::regclass AND d.objid=c.oid
                     AND d.refclassid='pg_class'::regclass AND d.deptype IN ('a','i')
                     AND (t.relname IN (SELECT table_name FROM service_table_owner)
                          OR t.relname IN (SELECT table_name FROM service_retired_table)))) THEN
        RAISE EXCEPTION 'role_isolation: sequence without classified owning table';
    END IF;
END $$;
