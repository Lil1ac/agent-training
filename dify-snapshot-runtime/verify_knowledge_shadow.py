"""Verify real knowledge-node results before and after enabling dataset aliases."""

import argparse
import json
import os
import re
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from urllib.request import Request, urlopen
from uuid import uuid4


def query(base_url, token, dataset_ids, reranker, text):
    start = {"id": "start", "data": {"type": "start", "title": "Input", "variables": [
        {"variable": "text", "label": "Text", "type": "text-input", "required": True, "max_length": 200},
    ]}}
    knowledge = {"id": "lookup", "data": {
        "type": "knowledge-retrieval", "title": "Knowledge", "query_variable_selector": ["start", "text"],
        "dataset_ids": dataset_ids, "retrieval_mode": "multiple",
        "multiple_retrieval_config": {"top_k": 4, "reranking_enable": True, "reranking_mode": "reranking_model",
                                      "reranking_model": {"provider": reranker[0], "model": reranker[1]}},
    }}
    end = {"id": "end", "data": {"type": "end", "title": "Result", "outputs": [
        {"variable": "result", "value_selector": ["lookup", "result"], "value_type": "array[object]"},
    ]}}
    edges = [
        {"id": f"{source}-{target}", "source": source, "target": target, "sourceHandle": "source"}
        for source, target in (("start", "lookup"), ("lookup", "end"))
    ]
    body = {"mode": "workflow", "run_id": str(uuid4()), "task_id": str(uuid4()), "user": str(uuid4()),
            "graph": {"nodes": [start, knowledge, end], "edges": edges}, "inputs": {"text": text}}
    request = Request(base_url.rstrip("/") + "/internal/agent-training/v1/engine/runs/stream",
                      headers={"Authorization": f"Bearer {token}", "Content-Type": "application/json"},
                      data=json.dumps(body).encode("utf-8"), method="POST")
    with urlopen(request, timeout=50) as response:
        for line in response:
            if not line.startswith(b"data:"):
                continue
            event = json.loads(line[5:])
            if event.get("event") == "workflow_finished":
                data = event["data"]
                if data.get("status") != "succeeded":
                    raise RuntimeError("Knowledge workflow failed: " + str(data.get("error"))[:240])
                return data["outputs"]["result"]
    raise RuntimeError("Knowledge workflow did not send a terminal result")


def verify_case(args, token, aliases, case):
    source = case["source"]
    configured = case.get("datasets", [source])
    alias = aliases[source]
    if args.active:
        dataset_ids, reranker = configured, alias["old_reranker"]
        expected = source
        source_documents = set(alias["documents"].values())
        source_segments = set(alias["segments"].values())
    else:
        dataset_ids = [aliases[item]["index_id"] for item in configured]
        rerankers = {tuple(aliases[item]["new_reranker"]) for item in configured}
        reranker = alias["mixed_reranker"] if len(rerankers) > 1 else alias["new_reranker"]
        expected = alias["index_id"]
        source_documents, source_segments = set(alias["documents"]), set(alias["segments"])
    results = query(args.url, token, dataset_ids, reranker, case["query"])
    if not 1 <= len(results) <= 4:
        raise AssertionError(f"{case['label']}: unexpected result count {len(results)}")
    matching = []
    for rank, item in enumerate(results, 1):
        meta = item["metadata"]
        if meta["dataset_id"] not in dataset_ids:
            raise AssertionError(f"{case['label']}: result outside the configured datasets")
        if meta["dataset_id"] == expected:
            if meta["document_id"] not in source_documents or meta["segment_id"] not in source_segments:
                raise AssertionError(f"{case['label']}: wrong document or segment identity")
            if args.active and meta["dataset_name"] != alias["source_name"]:
                raise AssertionError(f"{case['label']}: original dataset name was not preserved")
            matching.append((rank, meta["segment_position"], item["content"]))
    combined = "\n".join(content for _, _, content in matching)
    if not all(re.search(pattern, combined, re.IGNORECASE) for pattern in case["required"]):
        raise AssertionError(f"{case['label']}: expected evidence missing in top four")
    expected_positions = set(case.get("evidence_positions", []))
    if expected_positions and not expected_positions.intersection(position for _, position, _ in matching):
        raise AssertionError(f"{case['label']}: labeled source segment missing in top four")
    first_relevant = next((rank for rank, _, content in matching
                           if any(re.search(pattern, content, re.IGNORECASE) for pattern in case["required"])), None)
    if case.get("first_dataset") and results[0]["metadata"]["dataset_id"] != expected:
        raise AssertionError(f"{case['label']}: first result came from the wrong dataset")
    return case["label"], first_relevant, len(results)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--url", default="http://127.0.0.1:5001")
    parser.add_argument("--manifest", required=True, type=Path)
    parser.add_argument("--cases", required=True, type=Path)
    parser.add_argument("--active", action="store_true", help="use original dataset and reranker IDs")
    args = parser.parse_args()
    token = os.environ["AGENT_TRAINING_SNAPSHOT_TOKEN"]
    aliases = json.loads(args.manifest.read_text(encoding="utf-8-sig"))["aliases"]
    cases = json.loads(args.cases.read_text(encoding="utf-8-sig"))
    if not cases:
        raise ValueError("At least one evaluation query is required")

    def attempt(case):
        try:
            return verify_case(args, token, aliases, case), None
        except (AssertionError, RuntimeError) as ex:
            return None, str(ex)

    with ThreadPoolExecutor(max_workers=2) as executor:
        results = list(executor.map(attempt, cases))
    successes = 0
    for result, failure in results:
        if failure:
            print("FAILED " + failure)
        else:
            label, rank, hits = result
            print(f"{label}: relevant rank={rank}, returned={hits}")
            successes += 1
    print(f"verified={successes}/{len(cases)}")
    if successes != len(cases):
        raise SystemExit(1)


if __name__ == "__main__":
    main()
