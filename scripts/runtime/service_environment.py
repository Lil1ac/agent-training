"""按服务名筛选本地工作流凭据。"""


def scoped_environment(service, source):
    """同时处理根文件和父进程传入的变量，Windows 环境变量名大小写不敏感。"""
    scoped = {}
    for key, value in source.items():
        name = key.upper()
        if name.startswith("RUNNER_"):
            continue
        if name.startswith("TASK_AI_") and service != "task":
            continue
        if name.startswith("ECNU_") and service != "resource":
            continue
        if name.startswith(("WORKFLOW_MODEL_", "WORKFLOW_EMBEDDING_", "WORKFLOW_DOCUMENTS_",
                            "WORKFLOW_STORAGE_", "WORKFLOW_RERANK_")) and service != "resource":
            continue
        if name.startswith(("WORKFLOW_SANDBOX_", "WORKFLOW_MCP_")) and service not in ("lab", "lab-peer"):
            continue
        scoped[key] = value
    return scoped
