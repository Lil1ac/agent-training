DO $$
DECLARE item record; runtime_roles text; recipients text; creator record; scope text; kind text;
BEGIN
    SELECT string_agg(quote_ident(role_name), ', ' ORDER BY role_name) INTO runtime_roles
    FROM (SELECT DISTINCT role_name FROM service_table_owner) roles;
    recipients := 'PUBLIC, ' || runtime_roles;
    FOR item IN SELECT DISTINCT role_name FROM service_table_owner LOOP
        IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname=item.role_name) THEN
            -- 密码由独立的 \password 操作设置；没有密码时不开放登录。
            EXECUTE format('CREATE ROLE %I NOLOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOINHERIT NOREPLICATION NOBYPASSRLS', item.role_name);
        END IF;
    END LOOP;
    EXECUTE format('REVOKE CREATE, TEMPORARY ON DATABASE %I FROM PUBLIC', current_database());
    EXECUTE format('REVOKE ALL ON DATABASE %I FROM %s', current_database(), runtime_roles);
    EXECUTE format('GRANT CONNECT ON DATABASE %I TO %s', current_database(), runtime_roles);
    REVOKE CREATE ON SCHEMA public FROM PUBLIC;
    EXECUTE 'REVOKE ALL ON SCHEMA public FROM ' || runtime_roles;
    EXECUTE 'GRANT USAGE ON SCHEMA public TO ' || runtime_roles;
    EXECUTE 'REVOKE ALL ON ALL TABLES IN SCHEMA public FROM ' || recipients;
    EXECUTE 'REVOKE ALL ON ALL SEQUENCES IN SCHEMA public FROM ' || recipients;
    -- 表级 REVOKE 不会清掉历史列级授权，必须一并撤销。
    FOR item IN SELECT c.oid::regclass relation, string_agg(quote_ident(a.attname), ', ') columns
                FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
                JOIN pg_attribute a ON a.attrelid=c.oid AND a.attnum>0 AND NOT a.attisdropped
                WHERE n.nspname='public' AND c.relkind='r' GROUP BY c.oid LOOP
        EXECUTE format('REVOKE ALL (%s) ON TABLE %s FROM %s', item.columns, item.relation, recipients);
    END LOOP;
    FOR item IN SELECT * FROM service_table_owner LOOP
        EXECUTE format('GRANT %s ON TABLE public.%I TO %I', item.privileges, item.table_name, item.role_name);
    END LOOP;
    FOR item IN SELECT s.oid::regclass sequence, o.role_name
                FROM pg_class s JOIN pg_depend d ON d.classid='pg_class'::regclass AND d.objid=s.oid
                JOIN pg_class t ON t.oid=d.refobjid JOIN pg_namespace n ON n.oid=t.relnamespace
                JOIN service_table_owner o ON o.table_name=t.relname
                WHERE s.relkind='S' AND n.nspname='public'
                  AND d.refclassid='pg_class'::regclass AND d.deptype IN ('a','i') LOOP
        -- nextval/currval 只需 USAGE；不给 setval 所需的 UPDATE 权限。
        EXECUTE format('GRANT USAGE ON SEQUENCE %s TO %I', item.sequence, item.role_name);
    END LOOP;
    FOR item IN SELECT p.oid::regprocedure signature FROM pg_proc p
                JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname='public'
                AND NOT EXISTS (SELECT 1 FROM pg_depend d WHERE d.classid='pg_proc'::regclass
                                AND d.objid=p.oid AND d.deptype='e') LOOP
        EXECUTE format('REVOKE ALL ON FUNCTION %s FROM %s', item.signature, recipients);
    END LOOP;
    -- 已隔离的旧库默认没有函数执行权。显式处理 varchar 输入、维度校验和余弦距离。
    FOR item IN SELECT f.func::regprocedure signature, o.role_name
                FROM service_vector_function f CROSS JOIN service_table_owner o
                WHERE o.table_name='knowledge_native_segment' LOOP
        EXECUTE format('REVOKE ALL ON FUNCTION %s FROM %s', item.signature, recipients);
        EXECUTE format('GRANT EXECUTE ON FUNCTION %s TO %I', item.signature, item.role_name);
    END LOOP;
    -- 清除全局和 public 的宽泛默认授权。未来新增表必须先进入归属清单再授权。
    -- 覆盖当前维护者、既有对象所有者及已有默认 ACL 的创建者。
    FOR creator IN SELECT DISTINCT r.rolname FROM pg_roles r WHERE r.oid IN (
        SELECT relowner FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='public'
        UNION SELECT proowner FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname='public'
        UNION SELECT defaclrole FROM pg_default_acl
        UNION SELECT oid FROM pg_roles WHERE rolname=current_user
    ) LOOP
        FOREACH scope IN ARRAY ARRAY['', ' IN SCHEMA public'] LOOP
            FOREACH kind IN ARRAY ARRAY['TABLES','SEQUENCES','FUNCTIONS'] LOOP
                EXECUTE format('ALTER DEFAULT PRIVILEGES FOR ROLE %I%s REVOKE ALL ON %s FROM %s',
                               creator.rolname, scope, kind, recipients);
            END LOOP;
        END LOOP;
    END LOOP;
END $$;
