"""在一次性 pgvector 库按升级顺序验证服务权限、索引计划和过滤后的 Top K。"""
import json
import random
import runpy
from uuid import UUID

from release_classroom_platform import BUSINESS_SERVICES
from verify_release_smoke import ROOT, database, database_sql, docker, require, require_local_docker

SERVICES = ROOT / "agent-training-backend/agent-training-service"
MIGRATION = SERVICES / "service-resource/src/main/resources/db/migration/optional/V20261215_pgvector.sql"
K = 10
DATASETS = 4
PER_DATASET = 1024

# 与 NativeIndexStore 保持相同的关联、修订条件和排序形状。每个库四份文档，每份 256 段。
ACTIVE = """
FROM knowledge_native_segment s
JOIN knowledge_sync_job j ON j.dataset_id=s.dataset_id AND j.source_id=s.document_id
    AND j.kind='document' AND j.status='READY' AND NOT j.deleted
    AND j.revision=s.sync_revision
JOIN student_dataset_document d ON d.dataset_id=s.dataset_id AND d.document_id=s.document_id AND d.deleted=0
WHERE s.dataset_id='{dataset}'
"""
COLUMNS = "s.document_id,s.segment_id,s.body,s.model_revision"
ROLE = "BEGIN; SET LOCAL ROLE agent_resource; SET LOCAL hnsw.iterative_scan='strict_order';"


def negative(container, script, expected):
    result = docker("exec", "-i", container, "psql", "-X", "-qAt", "-U", "postgres", "-d", "verification",
                    "-v", "ON_ERROR_STOP=1", "-f", "-", input_bytes=script.encode(), check=False)
    require(result.returncode and expected in result.stderr, "权限校验未按预期拒绝")


def upgrade(container):
    build = runpy.run_path(str(ROOT / "scripts/database/service_roles.py"))["build_sql"]
    apply = build("apply").encode()
    check = build("check")
    # 先收紧默认 ACL，再启用扩展。仅测试首次装库会漏掉服务账号缺少向量函数权限的问题。
    database_sql(container, apply)
    database_sql(container, MIGRATION.read_bytes())
    database_sql(container, MIGRATION.read_bytes())
    database_sql(container, apply)
    database_sql(container, apply)
    database_sql(container, check.encode())
    negative(container, "CREATE FUNCTION public.unclassified() RETURNS integer LANGUAGE SQL "
             "SECURITY DEFINER AS 'SELECT 1';\n" + check, b"public function")
    database_sql(container, b"DROP FUNCTION public.unclassified();")
    negative(container, "REVOKE EXECUTE ON FUNCTION public.vector_in(cstring,oid,integer) FROM agent_resource;\n"
             + check, b"invalid pgvector function privileges")
    database_sql(container, apply)
    database_sql(container, check.encode())


def seed(container):
    # 32 个非零维度补零到 1024 维，只用于检验执行计划和相似度排序，不代表真实文本质量。
    # 单次 Docker 调用有时限。按库分批装载，索引维护成本不计为查询延时。
    for owner in range(DATASETS):
        seed_dataset(container, owner)
    database_sql(container, b"VACUUM ANALYZE knowledge_native_segment; ANALYZE knowledge_sync_job; "
                 b"ANALYZE student_dataset_document;")


def seed_dataset(container, owner):
    sql = f"""
    SELECT setseed({(owner + 1) / (DATASETS + 1)});
    CREATE TEMP TABLE fixtures AS
        SELECT md5('ds'||(n/{PER_DATASET}))::uuid::text ds, md5('doc'||(n/256))::uuid::text doc,
            md5('seg'||n)::uuid segment,n FROM generate_series({owner * PER_DATASET},{(owner + 1) * PER_DATASET - 1}) n;
    INSERT INTO student_dataset_document(user_id,dataset_id,document_id,file_name)
        SELECT DISTINCT ds::uuid,ds,doc,'notes.txt' FROM fixtures;
    INSERT INTO knowledge_sync_job(id,kind,source_id,dataset_id,model_revision,status)
        SELECT DISTINCT doc::uuid,'document',doc,ds,42,'READY' FROM fixtures;
    WITH data AS MATERIALIZED (
        SELECT n, i, (random()*2-1)::real AS value FROM fixtures CROSS JOIN generate_series(1,32) i
    ), sample AS (
        SELECT n, array_agg(value ORDER BY i) || array_fill(0::real,ARRAY[992]) AS v,
               string_agg(float4send(value),''::bytea ORDER BY i) || decode(repeat('00',3968),'hex') AS bytes
        FROM data GROUP BY n
    )
    INSERT INTO knowledge_native_segment(dataset_id,document_id,segment_id,sync_revision,model_revision,
                                         body,embedding,embedding_vec,lexemes)
    SELECT ds,doc,segment,1,42,'lesson '||n,bytes,v::vector,
           setweight(to_tsvector('simple','w'||encode(convert_to('topic'||(n%1024),'utf8'),'hex')),'A')
    FROM fixtures JOIN sample USING(n) ORDER BY n;
    """
    database_sql(container, sql.encode())


def query(dataset, vector, exact=False):
    # 在 +0 对照组对本库所有许可候选精确排序。普通组保留 <=> 的索引排序能力。
    return f"""WITH nearest AS MATERIALIZED (
        SELECT {COLUMNS},(s.embedding_vec <=> '{vector}'::varchar::vector){'+0' if exact else ''} AS distance
        {ACTIVE.format(dataset=dataset)}
        AND s.model_revision=42 AND s.embedding_vec IS NOT NULL ORDER BY distance LIMIT {K})
        SELECT * FROM nearest ORDER BY distance,document_id,segment_id"""


def indexes(container, sql, role=ROLE):
    data = database_sql(container, (role + " EXPLAIN (ANALYZE, FORMAT JSON) " + sql + "; COMMIT;").encode())
    nodes = [json.loads(data)[0]["Plan"]]
    names = set()
    while nodes:
        node = nodes.pop()
        nodes.extend(node.get("Plans", []))
        if node.get("Actual Loops") and "Index Name" in node:
            names.add(node["Index Name"])
    return sorted(names)


def verify(container, *, exercise_hnsw=False):
    import hashlib

    # 小库常按主键精确排序。第二组仅在本事务抬高显式排序成本，验证近似索引可用，绝不修改线上配置。
    role = ROLE + (" SET LOCAL jit=off; SET LOCAL enable_sort=off;" if exercise_hnsw else "")
    rng = random.Random(416)
    lexical, nearest, exact = set(), set(), set()
    matches = 0
    trials = 0
    for owner in range(DATASETS):
        dataset = str(UUID(hashlib.md5(f"ds{owner}".encode(), usedforsecurity=False).hexdigest()))
        term = "w" + "topic7".encode().hex()
        lex = f"""SELECT {COLUMNS}, ts_rank_cd(s.lexemes,to_tsquery('simple','{term}'),32) AS score
                  {ACTIVE.format(dataset=dataset)} AND s.lexemes @@ to_tsquery('simple','{term}')
                  ORDER BY score DESC,s.document_id,s.segment_id LIMIT {K}"""
        if not exercise_hnsw:
            lexical.update(indexes(container, lex))
            found = database_sql(container, (ROLE + lex + "; COMMIT;").encode()).splitlines()
            require(len(found) == 1 and found[0].split("|")[2] == f"lesson {owner * PER_DATASET + 7}",
                    "全文过滤后命中其他知识库")
        statements = []
        for iteration in range(4):
            vector = json.dumps([round(rng.uniform(-1, 1), 7) for _ in range(32)] + [0]*992)
            for control in (False, True):
                sql = query(dataset, vector, control)
                if iteration == 0:
                    (exact if control else nearest).update(indexes(container, sql, role))
                statements.append(sql + ";")
        hits = database_sql(container, (role + "\n".join(statements) + " COMMIT;").encode()).splitlines()
        require(len(hits) == 8*K, "过滤后召回不足")
        for offset in range(0, len(hits), 2*K):
            group = [int(row.split("|")[2].split()[1]) for row in hits[offset:offset+2*K]]
            require(all(item // PER_DATASET == owner for item in group), "向量检索跨知识库")
            require(len(set(group[:K])) == len(set(group[K:])) == K, "出现重复分段")
            matches += len(set(group[:K]) & set(group[K:]))
            trials += 1
    require("idx_knowledge_segment_hnsw" not in exact, "精确对照组使用了近似索引")
    plans = {"vector": sorted(nearest), "exact": sorted(exact)}
    if exercise_hnsw:
        require("idx_knowledge_segment_hnsw" in nearest, "诊断查询未覆盖 HNSW 路径")
    else:
        plans["text"] = sorted(lexical)
    return {"sharedHits": matches, "recallAtK": matches / (K * trials), "crossDatasetHits": 0,
            "queryCount": trials, "k": K, "plans": plans}


def main():
    require_local_docker()
    schema = b"\n".join((SERVICES / f"service-{service}/src/main/resources/schema.sql").read_bytes()
                        for service in BUSINESS_SERVICES)
    with database(schema, vector=True) as (container, _):
        upgrade(container)
        seed(container)
        normal = verify(container)
        forced = verify(container, exercise_hnsw=True)
    print(json.dumps({"passed": True, "synthetic": True, "upgradeAndPrivileges": True, "datasets": DATASETS,
                      "segments": PER_DATASET * DATASETS, "default": normal, "hnswDiagnostic": forced}, indent=2))


if __name__ == "__main__":
    main()
