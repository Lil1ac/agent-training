-- 检查有效权限而不只看 ACL 文本：PUBLIC 和列级授权也必须被纳入。
DO $$
DECLARE role_item record; object_item record; privilege text; expected boolean; allowed text[];
BEGIN
    FOR role_item IN SELECT DISTINCT role_name FROM service_table_owner LOOP
        IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname=role_item.role_name) THEN
            RAISE EXCEPTION 'role_isolation: missing runtime role %', role_item.role_name;
        END IF;
        IF has_database_privilege(role_item.role_name, current_database(), 'CREATE')
           OR has_database_privilege(role_item.role_name, current_database(), 'TEMPORARY')
           OR NOT has_database_privilege(role_item.role_name, current_database(), 'CONNECT')
           OR has_schema_privilege(role_item.role_name, 'public', 'CREATE')
           OR NOT has_schema_privilege(role_item.role_name, 'public', 'USAGE') THEN
            RAISE EXCEPTION 'role_isolation: invalid database/schema privileges for %', role_item.role_name;
        END IF;
        -- 预检允许的旧表也要核对。未列入授权清单的表不能给任何运行账号保留表级或列级权限。
        FOR object_item IN SELECT c.relname AS table_name, COALESCE(o.role_name, '') AS role_name,
                                  COALESCE(o.privileges, '') AS privileges
            FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
            LEFT JOIN service_table_owner o ON o.table_name=c.relname
            WHERE n.nspname='public' AND c.relkind='r' LOOP
            allowed := string_to_array(object_item.privileges, ',');
            FOREACH privilege IN ARRAY ARRAY['SELECT','INSERT','UPDATE','DELETE','TRUNCATE','REFERENCES','TRIGGER'] LOOP
                expected := role_item.role_name=object_item.role_name AND privilege=ANY(allowed);
                IF has_table_privilege(role_item.role_name, 'public.' || object_item.table_name, privilege) <> expected
                   OR has_table_privilege(role_item.role_name, 'public.' || object_item.table_name, privilege || ' WITH GRANT OPTION') THEN
                    RAISE EXCEPTION 'role_isolation: invalid % on % for %', privilege, object_item.table_name, role_item.role_name;
                END IF;
                IF privilege IN ('SELECT','INSERT','UPDATE','REFERENCES') THEN
                    IF (NOT expected AND has_any_column_privilege(role_item.role_name, 'public.' || object_item.table_name, privilege))
                       OR has_any_column_privilege(role_item.role_name, 'public.' || object_item.table_name, privilege || ' WITH GRANT OPTION') THEN
                        RAISE EXCEPTION 'role_isolation: unexpected column grant on % for %', object_item.table_name, role_item.role_name;
                    END IF;
                END IF;
            END LOOP;
        END LOOP;
        FOR object_item IN SELECT s.oid, COALESCE(o.role_name, '') AS role_name
            FROM pg_class s JOIN pg_depend d ON d.classid='pg_class'::regclass AND d.objid=s.oid
            JOIN pg_class t ON t.oid=d.refobjid JOIN pg_namespace n ON n.oid=t.relnamespace
            LEFT JOIN service_table_owner o ON o.table_name=t.relname
            WHERE s.relkind='S' AND n.nspname='public'
              AND d.refclassid='pg_class'::regclass AND d.deptype IN ('a','i') LOOP
            FOREACH privilege IN ARRAY ARRAY['SELECT','UPDATE','USAGE'] LOOP
                expected := role_item.role_name=object_item.role_name AND privilege='USAGE';
                IF has_sequence_privilege(role_item.role_name, object_item.oid, privilege) <> expected
                   OR has_sequence_privilege(role_item.role_name, object_item.oid, privilege || ' WITH GRANT OPTION') THEN
                    RAISE EXCEPTION 'role_isolation: invalid sequence privileges for %', role_item.role_name;
                END IF;
            END LOOP;
        END LOOP;
        IF EXISTS (SELECT 1 FROM service_vector_function f CROSS JOIN service_table_owner o
                   WHERE o.table_name='knowledge_native_segment'
                   AND (has_function_privilege(role_item.role_name, f.func, 'EXECUTE') <> (role_item.role_name=o.role_name)
                     OR has_function_privilege(role_item.role_name, f.func, 'EXECUTE WITH GRANT OPTION'))) THEN
            RAISE EXCEPTION 'role_isolation: invalid pgvector function privileges for %', role_item.role_name;
        END IF;
        IF EXISTS (SELECT 1 FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace
                   WHERE n.nspname='public' AND NOT EXISTS (
                       SELECT 1 FROM pg_depend d WHERE d.classid='pg_proc'::regclass AND d.objid=p.oid AND d.deptype='e')
                   AND has_function_privilege(role_item.role_name, p.oid, 'EXECUTE')) THEN
            RAISE EXCEPTION 'role_isolation: public function can bypass service ownership';
        END IF;
    END LOOP;
    IF EXISTS (SELECT 1 FROM pg_default_acl a CROSS JOIN LATERAL aclexplode(a.defaclacl) acl
               WHERE a.defaclobjtype IN ('r','S','f') AND (acl.grantee=0 OR acl.grantee IN (
                   SELECT oid FROM pg_roles WHERE rolname IN (SELECT role_name FROM service_table_owner)))) THEN
        RAISE EXCEPTION 'role_isolation: broad default privileges remain';
    END IF;
END $$;
