"""Smoke test for a disposable, App-free Dify workspace."""

import argparse
import json
import os
from concurrent.futures import ThreadPoolExecutor
from copy import deepcopy
from threading import Barrier
from uuid import uuid4

import httpx


def verify(client, provider=None, model=None, code_sandbox=False, dataset_id=None, plugins=False, http_url=None):
    route = "/internal/agent-training/v1/engine/runs/stream"
    # 基础图原样回显输入，冒烟测试无需加载教学模板或模型。
    graph = {
        "nodes": [
            {"id": "start", "data": {"type": "start", "title": "Start", "variables": [
                {"variable": "text", "label": "Text", "type": "text-input", "required": True, "max_length": 200},
            ]}},
            {"id": "end", "data": {"type": "end", "title": "End", "outputs": [
                {"variable": "result", "value_selector": ["start", "text"], "value_type": "string"},
            ]}},
        ],
        "edges": [
            {"id": "start-end", "source": "start", "sourceHandle": "source", "target": "end",
             "targetHandle": "target", "data": {"sourceType": "start", "targetType": "end"}},
        ],
    }
    task_id = str(uuid4())

    def run(source, text, mode="workflow", **overrides):
        run_id = str(uuid4())
        with client.stream("POST", route, json={
            "mode": mode, "run_id": run_id, "task_id": task_id, "user": str(uuid4()),
            "graph": source, "inputs": {} if text is None else {"text": text}, **overrides,
        }) as response:
            response.raise_for_status()
            events = [json.loads(line[5:]) for line in response.iter_lines() if line.startswith("data:")]
        return run_id, events

    def output(run_id, events):
        final = next((event["data"] for event in events if event["event"] == "workflow_finished"), None)
        assert final and final["workflow_id"] == run_id and final["status"] == "succeeded", events
        return final["outputs"]

    def with_node(node_type, data, output_name):
        source = deepcopy(graph)
        source["nodes"].insert(1, {"id": "middle", "data": {"type": node_type, "title": "Middle", **data}})
        source["nodes"][2]["data"]["outputs"][0]["value_selector"] = ["middle", output_name]
        edge = source["edges"][0]
        source["edges"] = [
            {**edge, "id": "start-middle", "target": "middle"},
            {**edge, "id": "middle-end", "source": "middle"},
        ]
        return source

    rendezvous = Barrier(2)

    def variant(name):
        source = deepcopy(graph)
        source["nodes"][1]["data"]["outputs"][0]["variable"] = name
        rendezvous.wait(timeout=10)
        run_id, events = run(source, name + "-input")
        assert output(run_id, events) == {name: name + "-input"}, events
        return run_id

    with ThreadPoolExecutor(max_workers=2) as executor:
        first, second = executor.map(variant, ("alpha", "beta"))
    assert first != second
    print("Concurrent graphs from two users had independent outputs and run IDs")

    _, missing_input = run(graph, None)
    assert missing_input[0]["code"] == "invalid_snapshot", missing_input
    with_default = deepcopy(graph)
    with_default["nodes"][0]["data"]["variables"][0].update(required=False, default="fallback")
    assert output(*run(with_default, None)) == {"result": "fallback"}
    print("Dify start-node required fields and defaults were preserved")

    branch = with_node("if-else", {"cases": [{
        "case_id": "true", "logical_operator": "and",
        "conditions": [{"variable_selector": ["start", "text"], "comparison_operator": "is", "value": "yes"}],
    }]}, "unused")
    end = branch["nodes"][2]
    end["data"]["outputs"][0]["value_selector"] = ["start", "text"]
    alternate = deepcopy(end)
    alternate["id"] = "alternate"
    branch["nodes"].append(alternate)
    branch["edges"][1]["sourceHandle"] = "true"
    branch["edges"].append({**branch["edges"][1], "id": "middle-alternate",
                            "target": "alternate", "sourceHandle": "false"})
    for text, selected in (("yes", "end"), ("no", "alternate")):
        run_id, events = run(branch, text)
        assert output(run_id, events) == {"result": text}
        started = [event["data"]["node_id"] for event in events if event["event"] == "node_started"]
        assert started == ["start", "middle", selected], events
    print("Dify condition node selected the correct branch")

    assert client.post(route, json={}, headers={"Authorization": "Bearer invalid"}).status_code == 401
    print("Private endpoint rejected invalid credentials")

    student_id = str(uuid4())
    chat = with_node("assigner", {"version": "2", "items": [{
        "variable_selector": ["conversation", "turns"],
        "input_type": "constant", "operation": "+=", "value": 1,
    }]}, "unused")
    chat["nodes"][0]["data"]["variables"] = []
    chat["nodes"][2]["data"] = {
        "type": "answer", "title": "Answer", "answer": "{{#sys.query#}}:{{#conversation.turns#}}",
    }
    conversation_variables = [{"id": str(uuid4()), "name": "turns", "value_type": "integer", "value": 0}]
    first_id, first = run(chat, None, "advanced-chat", user=student_id, query="hello",
                          conversation_variables=conversation_variables)
    assert output(first_id, first)["answer"] == "hello:1"
    reply = next(event for event in first if event["event"] == "message_end")
    followup = {
        "conversation_id": reply["conversation_id"], "parent_message_id": reply["message_id"],
        "conversation_variables": conversation_variables,
    }
    assert output(*run(chat, None, "advanced-chat", user=student_id, query="again", **followup))["answer"] == "again:2"
    for identity in ({"user": str(uuid4())}, {"user": student_id, "task_id": str(uuid4())}):
        _, denied = run(chat, None, "advanced-chat", query="denied", **followup, **identity)
        assert denied[0]["code"] == "conversation_not_found", denied
    print("Native Chatflow resumed its state across requests and isolated users and tasks")

    upload = client.post("/internal/agent-training/v1/engine/files",
                         data={"user": student_id, "task_id": task_id, "mode": "workflow"},
                         files={"file": ("proof.txt", b"engine file proof", "text/plain")})
    upload.raise_for_status()
    document = with_node("document-extractor", {
        "variable_selector": ["start", "document"], "is_array_file": False,
    }, "text")
    document["nodes"][0]["data"]["variables"] = [{
        "variable": "document", "label": "Document", "type": "file", "required": True,
        "allowed_file_types": ["document"], "allowed_file_upload_methods": ["local_file"],
    }]
    file_inputs = {"document": {"type": "document", "transfer_method": "local_file",
                                "upload_file_id": upload.json()["id"]}}
    assert output(*run(document, None, user=student_id, inputs=file_inputs)) == {"result": "engine file proof"}
    _, denied = run(document, None, inputs=file_inputs)
    assert denied[0]["code"] == "file_not_found", denied
    print("Uploaded document reached the native extractor and was scoped to its owner")

    if http_url:
        request_graph = with_node("http-request", {
            "method": "get", "url": http_url, "authorization": {"type": "no-auth"},
            "headers": "", "params": "",
        }, "status_code")
        assert output(*run(request_graph, "http"))["result"] == 200
        print("Native HTTP node completed a request")

    if dataset_id:
        retrieval = with_node("knowledge-retrieval", {
            "query_variable_selector": ["start", "text"],
            "dataset_ids": [dataset_id],
            "retrieval_mode": "multiple",
            "multiple_retrieval_config": {"top_k": 2, "reranking_enable": False},
        }, "result")
        hits = output(*run(retrieval, "Orchid"))["result"]
        assert any("cabinet seven" in item["content"] for item in hits), hits
        print("Native knowledge node returned an indexed document segment")

    if plugins:
        tool_provider = "langgenius/json_process/json_process"
        tool = with_node("tool", {
            "provider_type": "builtin", "provider_id": tool_provider, "provider_name": tool_provider,
            "tool_name": "parse", "tool_label": "JSON parse", "tool_configurations": {}, "tool_node_version": "2",
            "tool_parameters": {
                "content": {"type": "constant", "value": '{"answer":"native tool result"}'},
                "json_filter": {"type": "constant", "value": "$.answer"},
            },
        }, "text")
        assert "native tool result" in output(*run(tool, "tool"))["result"]
        print("Native tool node returned output from the installed JSON plugin")

    if code_sandbox:
        code = with_node("code", {
            "code_language": "python3",
            "code": "def main(text: str) -> dict:\n    return {'answer': text.upper()}\n",
            "variables": [{"variable": "text", "value_selector": ["start", "text"]}],
            "outputs": {"answer": {"type": "string"}},
        }, "answer")
        assert output(*run(code, "sandbox")) == {"result": "SANDBOX"}
        print("Dify code node ran against the configured sandbox")

        slow = deepcopy(code)
        slow["nodes"][1]["data"]["code"] = (
            "import time\ndef main(text: str) -> dict:\n    time.sleep(4)\n    return {'answer': text}\n"
        )
        run_id = str(uuid4())
        with client.stream("POST", route, json={
            "run_id": run_id, "task_id": task_id, "user": student_id,
            "mode": "workflow", "graph": slow, "inputs": {"text": "stop"},
        }) as response:
            response.raise_for_status()
            events = (json.loads(line[5:]) for line in response.iter_lines() if line.startswith("data:"))
            started = next(events)
            assert started["event"] == "workflow_started", started
            engine_route = "/internal/agent-training/v1/engine"
            preflight = f"{engine_route}/users/{student_id}/running"
            assert client.get(preflight).json()["running"] is True
            _, concurrent = run(graph, "duplicate", user=student_id)
            assert concurrent[0]["code"] == "workflow_running", concurrent
            stop_url = f"{engine_route}/runs/{started['task_id']}/stop"
            assert client.post(stop_url, json={"user": str(uuid4()), "task_id": task_id}).status_code == 404
            accepted = client.post(stop_url, json={"user": student_id, "task_id": task_id})
            assert accepted.status_code == 202 and accepted.json()["accepted"] is True
            final = next(event for event in events if event["event"] == "workflow_finished")
            assert final["data"]["status"] == "stopped", final
            list(events)
        assert client.get(preflight).json()["running"] is False
        print("Student preflight, concurrent-run exclusion and explicit native stop passed")

    if provider and model:
        llm = with_node("llm", {
            "model": {"provider": provider, "name": model, "mode": "chat", "completion_params": {"temperature": 0}},
            "prompt_template": [{"role": "user", "text": "{{#start.text#}}"}],
            "context": {"enabled": False, "variable_selector": []},
            "vision": {"enabled": False},
        }, "text")
        run_id, events = run(llm, "Reply with one short sentence saying hello.")
        result = output(run_id, events)["result"]
        assert isinstance(result, str) and result.strip(), events
        model_event = next(event["data"] for event in events if event["event"] == "node_finished"
                           and event["data"]["node_id"] == "middle")
        assert model_event["node_type"] == "llm" and model_event["outputs"]["text"] == result, model_event
        print("Dify LLM node returned text from the configured model")

        memory = deepcopy(llm)
        memory["nodes"][0]["data"]["variables"] = []
        memory["nodes"][1]["data"]["prompt_template"] = [{"role": "user", "text": "{{#sys.query#}}"}]
        memory["nodes"][1]["data"]["memory"] = {"window": {"enabled": True, "size": 4}}
        memory["nodes"][2]["data"] = {"type": "answer", "title": "Answer", "answer": "{{#middle.text#}}"}
        previous = "Remember the phrase winter orchid."
        run_id, initial = run(memory, None, "advanced-chat", user=student_id, query=previous)
        output(run_id, initial)
        previous_reply = next(event for event in initial if event["event"] == "message_end")
        run_id, recalled = run(
            memory, None, "advanced-chat", user=student_id, query="What was my phrase?",
            conversation_id=previous_reply["conversation_id"], parent_message_id=previous_reply["message_id"],
        )
        output(run_id, recalled)
        node = next(event["data"] for event in recalled if event["event"] == "node_finished"
                    and event["data"]["node_id"] == "middle")
        assert previous in json.dumps(node["process_data"]["prompts"]), node
        print("Native Chatflow LLM prompts included the previous turn")

        if plugins:
            parameters = {
                "instruction": "Give a short direct answer using the format Final Answer: hello.",
                "query": "Say hello.",
                "model": {"provider": provider, "model": model, "model_type": "llm", "mode": "chat",
                          "completion_params": {"temperature": 0}, "type": "model-selector"},
                "tools": [{
                    "provider_name": "langgenius/json_process/json_process", "type": "builtin",
                    "tool_name": "parse", "tool_label": "JSON parse", "enabled": True,
                    "settings": {}, "parameters": {},
                }],
                "maximum_iterations": 1,
            }
            agent = with_node("agent", {
                "agent_strategy_provider_name": "langgenius/agent/agent",
                "agent_strategy_name": "ReAct", "agent_strategy_label": "ReAct", "tool_node_version": "2",
                "agent_parameters": {key: {"type": "constant", "value": value} for key, value in parameters.items()},
            }, "text")
            assert output(*run(agent, "agent"))["result"].strip()
            print("Native Agent node completed with the installed strategy and real model")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--url", required=True)
    parser.add_argument("--code-sandbox", action="store_true")
    parser.add_argument("--llm-provider")
    parser.add_argument("--llm-model")
    parser.add_argument("--dataset-id")
    parser.add_argument("--plugins", action="store_true")
    parser.add_argument("--http-url")
    arguments = parser.parse_args()
    if bool(arguments.llm_provider) != bool(arguments.llm_model):
        parser.error("--llm-provider and --llm-model must be supplied together")
    with httpx.Client(
        base_url=arguments.url, headers={"Authorization": "Bearer " + os.environ["DIFY_SNAPSHOT_RUNTIME_TOKEN"]},
        trust_env=False, timeout=120,
    ) as client:
        verify(client, arguments.llm_provider, arguments.llm_model, arguments.code_sandbox,
               arguments.dataset_id, arguments.plugins, arguments.http_url)
