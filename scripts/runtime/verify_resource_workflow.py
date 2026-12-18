"""打包后验收真实 S3、pgvector、附件重放和重排协议。仅操作本轮合成数据。"""
import argparse
from contextlib import ExitStack
import json
from tempfile import TemporaryDirectory
from uuid import UUID, uuid4

import httpx

from release_classroom_platform import ROOT, classroom_platform, database_sql, snapshot_packages
from resource_storage_fixture import CORPUS, QUESTION, s3_instance, wait_for
from verify_independent_workflow import assert_independent, edge, local_services, node, run, run_twice, verify_browser
from verify_training_task_config import register_student, require, verify


def private_copy(client, student, platform, sql, bucket, dataset, document):
    query = f"SELECT object_key FROM knowledge_document_archive WHERE document_id='{UUID(document)}' AND original_content IS NULL"
    wait_for(lambda: sql(query), "原件未迁移到私有桶")
    key = sql(query)
    require(key.startswith("knowledge/") and key.endswith(sql(
        f"SELECT sha256 FROM knowledge_document_archive WHERE document_id='{UUID(document)}'")), "原件键与摘要不一致")
    require(httpx.get(bucket.endpoint + "/" + bucket.bucket + "/" + key, timeout=8, trust_env=False).status_code == 403,
            "原件允许匿名访问")
    path = f"/knowledge/archive/datasets/{dataset}/documents/{document}/original"
    download = client.get(path, headers=student)
    require(download.status_code == 200 and download.content == CORPUS[0].encode(), "对象存储原件无法授权回读")
    denied = client.get(path, headers=platform.teacher_headers)
    require(denied.status_code == 403 and CORPUS[0] not in denied.text, "私有资料被其他账号读取")


def verify_search(client, call, student, params, platform, sql, bucket, events):
    owner = {"userId": params["userId"]}
    embedding = call("GET", "/models/catalog/text-embedding", student)["defaultModel"]
    rerank = call("GET", "/models/catalog/rerank", student)["defaultModel"]
    base = "/knowledge/student/datasets"
    settings = {"indexingTechnique": "high_quality", "embeddingModelId": embedding["id"]}
    row = call("POST", base, student, params=owner, json={"name": "新生自助服务", "settings": settings})
    dataset = str(UUID(row["datasetId"]))
    path = f"{base}/{dataset}/documents"
    documents = []
    for n, text in enumerate(CORPUS):
        uploaded = call("POST", path + "/upload", student, params=owner,
                        files={"file": (f"card-{n}.md", text, "text/markdown")})
        documents.append(uploaded["documentId"])

    def ready():
        uploads = call("GET", path + "/uploads", student, params=owner)
        require(all(r["syncStatus"] != "FAILED" for r in uploads), "合成资料索引失败")
        return len(uploads) == len(documents) and all(r["syncStatus"] == "READY" for r in uploads)

    wait_for(ready, "等待全文和向量索引超时")
    private_copy(client, student, platform, sql, bucket, dataset, documents[0])
    where = f" FROM knowledge_native_segment WHERE dataset_id='{dataset}'"
    require(sql("SELECT count(*)" + where + " AND lexemes IS NOT NULL AND vector_dims(embedding_vec)=1024") == "3",
            "检索投影不完整")
    require(sql("SELECT count(*) FROM pg_indexes WHERE indexname IN ('idx_knowledge_segment_hnsw','idx_knowledge_segment_lexemes')") == "2",
            "未创建两种索引")
    before = len(events)
    # 模拟安装向量扩展前已入库的历史段。后台须使用原 BYTEA 自愈，无模型开销。
    sql("UPDATE knowledge_native_segment SET lexemes=NULL,embedding_vec=NULL" + where[where.index(" WHERE"):])
    wait_for(lambda: sql("SELECT count(*)" + where + " AND lexemes IS NOT NULL AND embedding_vec IS NOT NULL") == "3",
             "历史分段无法恢复投影")
    require(len(events) == before, "补建索引发生了额外模型调用")
    segments = [call("GET", f"{path}/{doc}/content", student)["segments"]["items"][0]["id"] for doc in documents]
    ranks = {}
    for label, method, model in (("text", "full_text_search", False), ("vector", "semantic_search", False),
                                 ("hybrid", "hybrid_search", False), ("ranked", "hybrid_search", True)):
        options = {"top_k": 3, "search_method": method, "reranking_enable": model}
        if model:
            options["reranking_model"] = {"id": rerank["id"], "provider": rerank["provider"], "model": rerank["model"]}
        graph = {"flowVersion": "training.flow/1", "nodes": [
            node("s", "start", variables=[{"type": "paragraph", "variable": "q"}]),
            node("k", "knowledge-retrieval", dataset_id=dataset,
                 query_variable_selector=["s", "q"], retrieval=options),
            node("z", "end", outputs=[{"variable": "items", "value_selector": ["k", "result"]}])],
            "edges": [edge("s", "k"), edge("k", "z")]}
        expected = [] if label == "text" else ["/v1/embeddings"]
        if model:
            expected.append("/v1/rerank")
        _, result = run_twice(client, student, {**params, "requestId": str(uuid4()), "graph": graph, "inputs": {"q": QUESTION}},
                              events=events, expected=expected)
        hits = result["outputs"]["items"]
        ranking = [CORPUS.index(hit["content"]) for hit in hits]
        for hit, n in zip(hits, ranking):
            require(hit["metadata"] == {"dataset_id": dataset, "document_id": documents[n], "segment_id": segments[n]},
                    "重排后证据指向错误")
        require(len(set(ranking)) == len(ranking), "重复返回同一个证据")
        ranks[label] = ranking
    require(ranks["text"] == [1, 0] and ranks["vector"] == [2, 0, 1], f"两路排序不符 {ranks}")
    require(ranks["hybrid"] == [1, 0, 2] and ranks["ranked"] == [0, 1, 2], f"融合或重排不符 {ranks}")
    return {"orders": ranks, "documentCount": 3, "referenceIds": True, "privateRead": True, "repairedWithoutEmbedding": True,
            "extension": sql("SELECT extversion FROM pg_extension WHERE extname='vector'"), "dimension": 1024}


def large_png():
    # 用未压缩的 RGB 像素覆盖默认 1 MiB Multipart 限制，无填充尾部或私有元数据。
    from io import BytesIO
    from native_document_fixtures import sheet
    out = BytesIO()
    sheet().convert("RGB").save(out, format="PNG", compress_level=0)
    require(1024**2 < out.tell() <= 10 * 1024**2, "测试图片应在 1 至 10 MiB 之间")
    return out.getvalue()


def verify_image(client, call, student, params, sql, jobs):
    from verify_native_extensions import document_library

    dataset, path, upload, ready = document_library(call, student, params, "课堂截图")
    raw = large_png()
    document = upload("course.png", raw)
    ready({document: "READY"})
    wait_for(lambda: sql(f"SELECT count(*) FROM knowledge_document_archive WHERE document_id='{UUID(document)}' "
                         "AND original_content IS NULL AND object_key IS NOT NULL") == "1", "图片未搬运")
    original = client.get(f"/knowledge/archive/datasets/{dataset}/documents/{document}/original", headers=student)
    require(original.status_code == 200 and original.content == raw, "截图回读字节不一致")
    text = call("GET", f"{path}/{document}/content", student)["originalText"]
    require("PLAN2026" in "".join(text.split()) and jobs == ["png"], "截图未按预期识别")
    return {"privateImage": True, "imageBytes": len(raw), "bytesVerified": True, "ocr": True}


def verify_attachments(client, call, teacher, student, params, sql, events, jobs):
    from verify_independent_workflow import await_audit, publish_example
    file = "附件中的课堂练习"
    start = len(events)
    upload = call("POST", "/lab/experiment/run/upload-file", student, data=params,
                  files={"file": ("attached.txt", file, "text/plain")})
    ref = str(UUID(upload["id"]))
    condition = f" FROM workflow_attachment WHERE id='{ref}'"
    wait_for(lambda: sql("SELECT count(*)" + condition + " AND object_key IS NOT NULL AND original_content IS NULL") == "1",
             "附件未写入对象存储")
    graph = {"flowVersion": "training.flow/1", "nodes": [
        node("s", "start", variables=[{"type": "file", "variable": "material", "label": "材料", "required": True}]),
        node("z", "end", outputs=[{"variable": "answer", "value_selector": ["s", "material"]}])],
        "edges": [edge("s", "z")]}
    request = {**params, "requestId": str(uuid4()), "graph": graph, "inputs": {"material": {"attachmentId": ref}}}
    other_id, other = register_student(call)

    def reject(headers, owner, task=params["taskId"]):
        res = client.post("/lab/experiment/execute", headers=headers, json={
            **request, "userId": owner, "taskId": task, "requestId": str(uuid4())})
        require(file not in res.text and (res.status_code == 403 or res.status_code == 200 and res.json().get("error")),
                "越权或已过期附件未被拒绝")

    reject(other, other_id)
    other_task = publish_example(call, teacher, "attachment-workflow.json")
    reject(student, params["userId"], other_task["taskId"])
    if jobs is not None:
        image = call("POST", "/lab/experiment/run/upload-file", student, data=params,
                     files={"file": ("attach.png", large_png(), "image/png")})
        _, result = run_twice(client, student, {**request, "requestId": str(uuid4()),
                              "inputs": {"material": {"attachmentId": image["id"]}}}, events=jobs, expected=[])
        require("PLAN2026" in "".join(result["outputs"]["answer"].split()) and jobs == ["png", "png"],
                "附件解析或重放产生重复 OCR")
    first = run(client, student, request)
    require(first[1]["outputs"] == {"answer": file}, "运行没有使用附件正文")
    await_audit(call, student, params, first[0])
    key = sql("SELECT object_key" + condition)
    sql(f"UPDATE workflow_attachment SET expires_at=now()-interval '1 second' WHERE id='{ref}'")
    wait_for(lambda: sql("SELECT count(*)" + condition) == "0", "过期附件正文未回收")
    wait_for(lambda: sql(f"SELECT count(*) FROM workflow_attachment_cleanup WHERE id='{ref}'") == "0",
             "对象删除任务未确认")
    require(key.startswith("input/") and run(client, student, request) == first, "过期后原运行单不可重放")
    reject(student, params["userId"])
    require(start == len(events), "原件重放产生额外模型请求")
    return {"crossTaskDenied": True, "crossAccountDenied": True, "expiredDenied": True, "replayAfterExpiry": True}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--browser", action="store_true")
    parser.add_argument("--documents", help="使用本机固定的文档解析镜像 ID 验证图片")
    args = parser.parse_args()
    cache = ROOT / ".cache"
    cache.mkdir(exist_ok=True)
    with ExitStack() as stack:
        path = stack.enter_context(TemporaryDirectory(prefix="resource-jars-", dir=cache))
        jars, hashes = snapshot_packages(ROOT / "agent-training-backend", ROOT / path)
        assert_independent(jars)
        bucket = stack.enter_context(s3_instance())
        url, events = stack.enter_context(local_services())
        runner, jobs = {}, None
        if args.documents:
            import re
            from verify_native_extensions import runner_server
            require(re.fullmatch(r"sha256:[0-9a-f]{64}", args.documents), "文档解析需要固定镜像 ID")
            runner, jobs = stack.enter_context(runner_server(args.documents))
        platform = stack.enter_context(classroom_platform(
            jars, model_url=url, embedding_model="ecnu-embedding-small", storage=bucket, **runner))

        def sql(statement):
            return database_sql(platform.database, statement.encode())

        def extra(client, call, teacher, student, params):
            print("隔离任务：验证检索和原件", flush=True)
            search = verify_search(client, call, student, params, platform, sql, bucket, events)
            print("隔离任务：验证附件和重放", flush=True)
            if jobs is not None:
                search.update(verify_image(client, call, student, params, sql, jobs))
            upload = verify_attachments(client, call, teacher, student, params, sql, events, jobs)
            if jobs is not None:
                upload["imageOCR"] = True
            if args.browser:
                identity = call("POST", "/users/login", json=platform.teacher_credentials)
                upload.update(verify_browser(platform.gateway_url, teacher, student, identity["userId"],
                                             params["userId"], events, attachments=True))
            return {"search": search, "attachment": upload}

        with httpx.Client(base_url=platform.gateway_url + "/agent/api", timeout=65, trust_env=False) as client:
            result = verify(client, teacher_headers=platform.teacher_headers, check_grading=True,
                            extra=extra)
    print(json.dumps({"passed": True, "classroom": result, "requests": events, "jarSha256": hashes,
                      "models": "synthetic", "storage": "SeaweedFS S3"}, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
