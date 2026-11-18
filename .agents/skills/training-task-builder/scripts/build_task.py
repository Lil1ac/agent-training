"""把普通线性 Dify 工作流和教学配方转换成平台任务配置。"""

import argparse
from copy import deepcopy
import json
from pathlib import Path
import re
import sys


NODE_TYPES = {"start", "template-transform", "llm", "end"}
NODE_LABELS = {"template-transform": "模板转换", "llm": "LLM", "end": "结束"}
WORKFLOW_METADATA = ("features", "environment_variables", "conversation_variables")
# 用学生属性面板实际写入的字段。结构化映射可核对，开放式模板和提示词按已配置校验。
EDITABLE_FIELDS = {
    "template-transform": {
        "data.variables": ("变量映射", [], True),
        "data.template": ("模板内容", "", False),
    },
    "llm": {
        "data.model.name": ("模型", "", False),
        "data.prompt_template": ("提示词", [], False),
    },
    "end": {"data.outputs": ("输出变量", [], True)},
}
DIFY_REFERENCE = re.compile(r"\{\{#([^.#]+)\.([^#]+)#\}\}")


def read_object(path):
    text = path.read_text(encoding="utf-8-sig")
    if path.suffix.lower() in {".yaml", ".yml"}:
        try:
            import yaml
        except ImportError as exc:
            raise ValueError("读取 YAML 需要 PyYAML，也可使用同结构的 JSON DSL") from exc
        try:
            data = yaml.safe_load(text)
        except yaml.YAMLError as exc:
            raise ValueError(f"{path.name} 不是有效的 YAML") from exc
    else:
        data = json.loads(text)
    if not isinstance(data, dict):
        raise ValueError(f"{path.name} 的根节点应为对象")
    return data


def ordered_nodes(graph):
    """沿实际连线读取顺序，避免使用 DSL 节点数组的布局顺序。"""
    if not isinstance(graph, dict):
        raise ValueError("DSL 缺少 workflow.graph")
    nodes, edges = graph.get("nodes"), graph.get("edges")
    if not isinstance(nodes, list) or len(nodes) < 2 or not isinstance(edges, list):
        raise ValueError("答案图至少需要开始、结束节点和连线")
    by_id = {}
    for node in nodes:
        if not isinstance(node, dict) or not isinstance(node.get("data"), dict):
            raise ValueError("答案图包含无效节点")
        node_id, node_type = node.get("id"), node["data"].get("type")
        if not isinstance(node_id, str) or not node_id.strip() or node_id in by_id:
            raise ValueError("节点 ID 必须为唯一的非空字符串")
        if not isinstance(node_type, str) or node_type not in NODE_TYPES or node.get("parentId") or node.get("parentNode"):
            raise ValueError(f"节点 {node_id} 的类型或所在容器超出当前支持范围")
        by_id[node_id] = node

    outgoing, incoming, edge_ids = {}, set(), set()
    for edge in edges:
        if not isinstance(edge, dict):
            raise ValueError("答案图包含无效连线")
        source, target, edge_id = edge.get("source"), edge.get("target"), edge.get("id")
        if not all(isinstance(item, str) and item.strip() for item in (source, target, edge_id)):
            raise ValueError("连线必须指定 ID、源节点和目标节点")
        if source not in by_id or target not in by_id or edge_id in edge_ids:
            raise ValueError(f"连线 {edge_id} 有不存在的端点或重复 ID")
        if source in outgoing or target in incoming or edge.get("sourceHandle", "source") != "source":
            raise ValueError("答案工作流必须是一条不含分支的单链")
        outgoing[source] = edge
        incoming.add(target)
        edge_ids.add(edge_id)

    starts = [n["id"] for n in nodes if n["data"]["type"] == "start"]
    ends = [n["id"] for n in nodes if n["data"]["type"] == "end"]
    if len(starts) != 1 or len(ends) != 1 or starts[0] in incoming or ends[0] in outgoing:
        raise ValueError("答案图需要恰好一个开始节点和一个结束节点")
    result, visited = [], set()
    current = starts[0]
    while current not in visited:
        visited.add(current)
        result.append(by_id[current])
        if current not in outgoing:
            break
        current = outgoing[current]["target"]
    if len(result) != len(nodes) or current != ends[0]:
        raise ValueError("所有节点必须位于从开始到结束的同一条连线上")
    return result, [outgoing[node["id"]] for node in result[:-1]]


def referenced_ids(value):
    if isinstance(value, dict):
        for key, child in value.items():
            if key in {"value_selector", "variable_selector"} and isinstance(child, list) and child:
                if isinstance(child[0], str) and child[0]:
                    yield child[0]
            yield from referenced_ids(child)
    elif isinstance(value, list):
        for child in value:
            yield from referenced_ids(child)
    elif isinstance(value, str):
        yield from (match[0] for match in DIFY_REFERENCE.findall(value))


def field_parent(node, field_path):
    parts = field_path.split(".")
    parent = node
    for part in parts[:-1]:
        parent = parent.get(part) if isinstance(parent, dict) else None
    if not isinstance(parent, dict) or parts[-1] not in parent:
        raise ValueError(f"节点 {node['id']} 缺少 {field_path}")
    return parent, parts[-1]


def node_title(node):
    title = node["data"].get("title")
    return title.strip() if isinstance(title, str) and title.strip() else node["id"]


def recipe_details(recipe, start):
    name = recipe.get("name")
    description = recipe.get("description", "")
    difficulty = recipe.get("difficulty", "中等")
    task_type = recipe.get("taskType", "流程编排")
    tags = recipe.get("tags", [])
    if not isinstance(name, str) or not name.strip() or len(name.strip()) > 255:
        raise ValueError("教学配方需要 1 到 255 个字符的任务名称")
    if not isinstance(description, str) or len(description) > 30_000:
        raise ValueError("description 应为不超过 30000 字符的文本")
    if difficulty not in ("简单", "中等", "困难"):
        raise ValueError("difficulty 应为简单、中等或困难")
    if task_type not in ("流程编排", "智能对话", "知识问答", "插件工具", "基础功能"):
        raise ValueError("taskType 应为教师任务配置页面中的任务类型")
    if not isinstance(tags, list) or len(tags) > 20 or any(
        not isinstance(tag, str) or not 1 <= len(tag.strip()) <= 50 or "," in tag for tag in tags
    ):
        raise ValueError("tags 最多 20 项，每项 1 到 50 个字符且不能含英文逗号")
    tags = list(dict.fromkeys(tag.strip() for tag in tags))
    if len(",".join(tags)) > 255:
        raise ValueError("tags 合计不能超过 255 字符")

    test_cases = recipe.get("testCases", [])
    if not isinstance(test_cases, list) or len(test_cases) > 50:
        raise ValueError("testCases 应为数组，最多 50 组")
    variables = start["data"].get("variables", [])
    if not isinstance(variables, list) or any(
        not isinstance(item, dict) or not isinstance(item.get("variable"), str) or not item["variable"].strip()
        for item in variables
    ):
        raise ValueError("开始节点的输入声明需要填写变量名")
    inputs = {item["variable"]: item for item in variables}
    if len(inputs) != len(variables):
        raise ValueError("开始节点的输入变量名不能重复")
    for case in test_cases:
        if not isinstance(case, dict) or case.keys() - {"question", "hint"} or not isinstance(case.get("question"), dict):
            raise ValueError("每组建议测试须包含 question 对象，可附 hint")
        question = case["question"]
        for key, value in question.items():
            if key not in inputs or not isinstance(value, (str, int, float, bool)):
                raise ValueError(f"建议测试输入 {key} 须对应开始节点的变量，且值为字符串、数值或布尔值")
        for key, item in inputs.items():
            if item.get("required") and (key not in question or not str(question[key]).strip()):
                raise ValueError(f"建议测试缺少必填输入 {key}")
        hint = case.get("hint", "")
        if not isinstance(hint, str) or len(hint) > 10_000:
            raise ValueError("建议测试的 hint 应为不超过 10000 字符的文本")
    return {
        "name": name.strip(),
        "description": description,
        "difficulty": difficulty,
        "tags": tags,
        "taskType": task_type,
        "testCases": test_cases,
    }


def compile_task(dsl, recipe):
    app, workflow = dsl.get("app"), dsl.get("workflow")
    if not isinstance(app, dict) or app.get("mode") != "workflow" or not isinstance(workflow, dict):
        raise ValueError("请输入 app.mode 为 workflow 的 Dify DSL")
    graph = workflow.get("graph")
    nodes, edges = ordered_nodes(graph)
    details = recipe_details(recipe, nodes[0])
    by_id = {node["id"]: node for node in nodes}
    template = deepcopy(graph)
    template_by_id = {node["id"]: node for node in template["nodes"]}
    metadata = {field: workflow[field] for field in WORKFLOW_METADATA if field in workflow}
    env = metadata.get("environment_variables", [])
    if not isinstance(env, list) or any(
        not isinstance(var, dict) or "secret" in (var.get("value_type"), var.get("type")) for var in env
    ):
        raise ValueError("请使用不含 secret 环境变量的 DSL")

    omitted_ids = recipe.get("omitNodes", [])
    if not isinstance(omitted_ids, list) or any(
        not isinstance(node_id, str) or node_id not in by_id or by_id[node_id]["data"]["type"] == "start"
        for node_id in omitted_ids
    ):
        raise ValueError("omitNodes 应列出答案图中除开始节点外的节点 ID")
    omitted_ids = set(omitted_ids)
    template["nodes"] = [node for node in template["nodes"] if node["id"] not in omitted_ids]
    template["edges"] = [
        edge for edge in template["edges"] if edge["source"] not in omitted_ids and edge["target"] not in omitted_ids
    ]
    guides = recipe.get("guides", {})
    if not isinstance(guides, dict) or any(
        not isinstance(step_id, str) or not isinstance(guide, str) or not guide.strip()
        for step_id, guide in guides.items()
    ):
        raise ValueError("guides 应把步骤 ID 映射到非空引导文本")
    steps = []

    def add_step(step_id, title, guide, validator, **policy):
        steps.append({
            "stepId": step_id,
            "index": len(steps) + 1,
            "title": title,
            "guide": guides.get(step_id, guide),
            "policy": {"allowMoveNode": True, "allowDeleteNode": False, **policy},
            "validators": [validator],
        })

    for node in nodes:
        node_id, data = node["id"], node["data"]
        if node_id in omitted_ids:
            context = data.get("context") or {}
            if data["type"] == "llm" and (not isinstance(context, dict) or context.get("enabled")):
                raise ValueError(f"节点 {node_id} 使用了上下文配置，当前不支持让学生从零添加该节点")
            title, label = node_title(node), NODE_LABELS[data["type"]]
            guide = f"从节点栏添加「{label}」。"
            if title != label:
                guide = f"从节点栏添加「{label}」，将节点命名为「{title}」。"
            add_step(f"add-{node_id}", f"添加{title}", guide,
                     {"type": "NODE_EXISTS", "nodeId": node_id, "nodeType": data["type"]}, targetNodeId=node_id)
    for edge in edges:
        source_id, target_id = edge["source"], edge["target"]
        if source_id not in omitted_ids and target_id not in omitted_ids:
            continue
        source, target = by_id[source_id], by_id[target_id]
        title = f"连接「{node_title(source)}」到「{node_title(target)}」"
        endpoints = {"sourceNodeId": source_id, "targetNodeId": target_id}
        add_step(f"connect-{edge['id']}", title, title + "。",
                 {"type": "EDGE_EXISTS", **endpoints}, allowConnect=[endpoints])

    # 新建节点从平台默认值开始，必须为执行所需的字段生成配置步骤。
    field_exercises = {
        (node["id"], field_path): exact
        for node in nodes if node["id"] in omitted_ids
        for field_path, (_, _, exact) in EDITABLE_FIELDS[node["data"]["type"]].items()
        if field_path != "data.variables" or node["data"].get("variables")
    }
    clear_fields = recipe.get("clearFields", [])
    if not isinstance(clear_fields, list):
        raise ValueError("clearFields 应为字段配置数组")
    for clear in clear_fields:
        if not isinstance(clear, dict) or not isinstance(clear.get("nodeId"), str) or not isinstance(clear.get("fieldPath"), str):
            raise ValueError("clearFields 的每项需要 nodeId 和 fieldPath")
        node_id, path = clear["nodeId"], clear["fieldPath"]
        node = by_id.get(node_id)
        fields = EDITABLE_FIELDS.get(node["data"]["type"], {}) if node else {}
        if path not in fields:
            raise ValueError(f"节点 {node_id} 的 {path} 不是可生成练习的字段")
        _, empty_value, exact_default = fields[path]
        exact = clear.get("exact", exact_default)
        if not isinstance(exact, bool):
            raise ValueError(f"{node_id} 的 {path} 的 exact 应为布尔值")
        field_exercises[node_id, path] = exact
        if node_id not in omitted_ids:
            parent, key = field_parent(template_by_id[node_id], path)
            parent[key] = deepcopy(empty_value)

    # 连线后再配置变量，学生的变量选择器才能看到上游输出。
    for node in nodes:
        node_id, node_type = node["id"], node["data"]["type"]
        for path, (label, _, _) in EDITABLE_FIELDS.get(node_type, {}).items():
            if (node_id, path) not in field_exercises:
                continue
            parent, key = field_parent(node, path)
            expected = parent[key]
            if not expected or (isinstance(expected, str) and not expected.strip()):
                raise ValueError(f"参考节点 {node_id} 的 {path} 需要有效配置")
            validator = {"type": "FIELD_EQUALS", "nodeId": node_id, "nodeType": node_type, "fieldPath": path}
            if field_exercises[node_id, path]:
                validator["equalsTo"] = expected
            title = f"配置「{node_title(node)}」的{label}"
            add_step(f"configure-{node_id}-{path.removeprefix('data.')}", title, title + "。",
                     validator, allowEditNodeIds=[node_id], editableFields={node_id: [path]})

    for node in template["nodes"]:
        if omitted_ids.intersection(referenced_ids(node["data"])):
            raise ValueError(f"模板节点 {node['id']} 仍引用已挖空的节点，请在 clearFields 中移除该引用")
    if not steps:
        raise ValueError("请用 omitNodes 或 clearFields 至少指定一个教学操作")
    step_ids = {step["stepId"] for step in steps}
    unused = guides.keys() - step_ids
    if len(step_ids) != len(steps) or unused:
        raise ValueError(f"生成的步骤 ID 重复，或 guides 中含未知 ID：{', '.join(sorted(unused))}")

    return {
        "schemaVersion": 1,
        "mode": "workflow",
        **details,
        "templateGraph": {"graph": template, **metadata},
        "answerGraph": {"graph": graph, **metadata},
        "standardStepProtocol": {"mode": "STANDARD", "version": "v1", "steps": steps},
    }


def compile_stdin():
    """平台进程使用纯 JSON。异常输出保持固定，避免回显模型内容。"""
    try:
        plan = json.load(sys.stdin.buffer)
        if not isinstance(plan, dict) or plan.keys() != {"dsl", "recipe"} or not all(
            isinstance(plan[key], dict) for key in plan
        ):
            raise ValueError("invalid plan")
        task = compile_task(plan["dsl"], plan["recipe"])
        output = json.dumps(task, ensure_ascii=False, separators=(",", ":"), allow_nan=False).encode("utf-8")
        sys.stdout.buffer.write(output + b"\n")
    except (ValueError, TypeError, RecursionError):
        print("Invalid task plan.", file=sys.stderr)
        return 2
    except Exception:
        print("Task compiler failed.", file=sys.stderr)
        return 1
    return 0


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--stdin", action="store_true", help="从标准输入读取 DSL 和配方 JSON，并输出任务配置")
    parser.add_argument("dsl", nargs="?", type=Path, help="Dify DSL，支持 YAML 和 JSON")
    parser.add_argument("recipe", nargs="?", type=Path, help="教学配方 JSON")
    parser.add_argument("output", nargs="?", type=Path, help="生成的任务配置 JSON")
    args = parser.parse_args()
    paths = (args.dsl, args.recipe, args.output)
    if args.stdin:
        if any(paths):
            parser.error("--stdin 不能和文件路径一起使用")
        return compile_stdin()
    if not all(paths):
        parser.error("请指定 DSL、教学配方和输出路径，或使用 --stdin")
    try:
        if args.output.resolve() in {args.dsl.resolve(), args.recipe.resolve()}:
            raise ValueError("输出文件不能覆盖 DSL 或教学配方")
        task = compile_task(read_object(args.dsl), read_object(args.recipe))
        output = json.dumps(task, ensure_ascii=False, indent=2, allow_nan=False)
        args.output.write_text(output + "\n", encoding="utf-8", newline="\n")
    except (OSError, ValueError, TypeError) as exc:
        parser.exit(1, f"任务配置生成失败：{exc}\n")
    return 0


if __name__ == "__main__":
    sys.exit(main())
