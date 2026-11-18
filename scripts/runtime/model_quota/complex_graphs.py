"""实际交给 Dify 的小图。每次真实调用带探针，便于对照节点执行和供应商日志。"""
from copy import deepcopy


def scenario(base, name):
    start, template, end = base["nodes"]
    nodes = [start, end]
    edges = []
    end["data"]["outputs"] = [{"variable": "result", "value_selector": ["start", "probe_id"]}]

    def node(key, kind, **settings):
        item = {"id": key, "type": kind, "data": {"type": kind, "title": key, **settings}}
        nodes.append(item)
        return item

    def model(key):
        item = deepcopy(template)
        item["id"] = key
        item["data"]["prompt_template"][0]["text"] += ":" + key
        nodes.append(item)
        return item

    def edge(source, target, handle="source"):
        edges.append({"id": source + "-" + target, "source": source, "target": target,
                      "sourceHandle": handle, "targetHandle": "target"})

    if name in {"sequence", "cancel-active"}:
        previous = "start"
        for key in ("first", "second", "third", "fourth"):
            model(key)
            edge(previous, key)
            previous = key
        edge(previous, "end")
    elif name == "parallel":
        for key in ("left", "mid", "right"):
            model(key)
            edge("start", key)
            edge(key, "end")
    elif name in {"branch", "skip"}:
        node("choose", "if-else", cases=[{"case_id": "true", "logical_operator": "and", "conditions": [
            {"variable_selector": ["start", "probe_id"], "comparison_operator": "is", "value": "branch-0"}]}])
        edge("start", "choose")
        for case, key in (("true", "yes"), ("false", "no")):
            if name == "skip" and case == "false":
                edge("choose", "end", case)
                continue
            model(key)
            edge("choose", key, case)
            edge(key, "end")
    elif name == "loop":
        node("repeat", "loop", loop_count=3, break_conditions=[], logical_operator="and", start_node_id="entry")
        for child in (node("entry", "loop-start"), model("body")):
            child.update(parentId="repeat")
            child["data"].update(loop_id="repeat", isInLoop=True)
        edge("start", "repeat")
        edge("entry", "body")
        edge("repeat", "end")
    elif name in {"retry", "callback"}:
        item = model(name)
        if name == "retry":
            item["data"]["retry_config"] = {"retry_enabled": True, "max_retries": 1, "retry_interval": 100}
        edge("start", name)
        edge(name, "end")
    else:
        raise ValueError(name)
    return {"nodes": nodes, "edges": edges}
