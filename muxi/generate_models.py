"""
Auto-generate predefined model YAML files by querying Gitee AI API.
Filters models by vendor=METAX to get only MuXi GPU supported models.

Usage:
    python generate_models.py
"""

import os
import requests
import yaml

API_BASE = "https://ai.gitee.com/v1/models"
VENDOR = "METAX"
SCRIPT_DIR = os.path.dirname(os.path.abspath(__file__))
MODELS_DIR = os.path.join(SCRIPT_DIR, "models")

TYPE_MAP = {
    "text2text": {
        "dir": "llm",
        "model_type": "llm",
        "default_context_size": 32768,
        "features": ["agent-thought"],
        "parameters": [
            {"name": "max_tokens", "use_template": "max_tokens", "label": {"en_US": "Max Tokens", "zh_Hans": "最大Token数"}, "type": "int", "default": 4096, "min": 1, "max": 16384, "required": True},
            {"name": "temperature", "use_template": "temperature", "label": {"en_US": "Temperature", "zh_Hans": "采样温度"}, "type": "float", "default": 0.7, "min": 0.0, "max": 1.0, "required": True},
            {"name": "top_p", "use_template": "top_p", "label": {"en_US": "Top P", "zh_Hans": "Top P"}, "type": "float", "default": 0.7, "min": 0.0, "max": 1.0, "required": True},
            {"name": "top_k", "label": {"en_US": "Top K", "zh_Hans": "Top K"}, "type": "int", "default": 50, "min": 0, "max": 100, "required": False},
            {"name": "frequency_penalty", "use_template": "frequency_penalty", "label": {"en_US": "Frequency Penalty", "zh_Hans": "频率惩罚"}, "type": "float", "default": 0, "min": -1.0, "max": 1.0, "required": False},
        ],
    },
    "completions": {
        "dir": "llm",
        "model_type": "llm",
        "default_context_size": 32768,
        "features": ["agent-thought"],
        "parameters": [
            {"name": "max_tokens", "use_template": "max_tokens", "label": {"en_US": "Max Tokens", "zh_Hans": "最大Token数"}, "type": "int", "default": 4096, "min": 1, "max": 16384, "required": True},
            {"name": "temperature", "use_template": "temperature", "label": {"en_US": "Temperature", "zh_Hans": "采样温度"}, "type": "float", "default": 0.7, "min": 0.0, "max": 1.0, "required": True},
            {"name": "top_p", "use_template": "top_p", "label": {"en_US": "Top P", "zh_Hans": "Top P"}, "type": "float", "default": 0.7, "min": 0.0, "max": 1.0, "required": True},
        ],
    },
    "embeddings": {
        "dir": "text_embedding",
        "model_type": "text-embedding",
        "default_context_size": 8192,
    },
    "rerank": {
        "dir": "rerank",
        "model_type": "rerank",
        "default_context_size": 4096,
    },
    "text2speech": {
        "dir": "tts",
        "model_type": "tts",
    },
    "speech2text": {
        "dir": "speech2text",
        "model_type": "speech2text",
    },
}

KNOWN_TOOL_CALL_MODELS = {
    "Qwen2.5-72B-Instruct", "Qwen2.5-32B-Instruct", "Qwen2.5-14B-Instruct",
    "Qwen2.5-7B-Instruct", "Qwen2-72B-Instruct", "Qwen2-7B-Instruct",
    "Qwen3-32B", "Qwen3-8B", "Qwen3-4B", "Qwen3-14B",
    "Qwen3-30B-A3B", "Qwen3-30B-A3B-Instruct-2507",
    "Qwen3-Next-80B-A3B-Instruct", "Qwen3-Coder-30B-A3B-Instruct",
    "Qwen3.5-122B-A10B", "Qwen3.5-27B", "Qwen3.5-35B-A3B",
    "DeepSeek-V3", "glm-4-9b-chat", "GLM-4-9B-0414",
    "Qwen2.5-Coder-32B-Instruct", "Qwen2.5-Coder-14B-Instruct",
    "internlm3-8b-instruct",
}

KNOWN_VISION_MODELS = {
    "Qwen2-VL-72B", "Qwen2.5-VL-32B-Instruct",
    "Qwen3-VL-30B-A3B-Instruct", "Qwen3-VL-4B-Instruct", "Qwen3-VL-8B-Instruct",
    "InternVL2-8B", "InternVL2.5-26B", "InternVL2.5-78B",
    "InternVL3-38B", "InternVL3-78B",
}


def fetch_models(api_type: str) -> list[dict]:
    url = f"{API_BASE}?vendor={VENDOR}&type={api_type}"
    print(f"  Fetching {url} ...")
    resp = requests.get(url, timeout=30)
    resp.raise_for_status()
    data = resp.json().get("data", [])
    print(f"  Got {len(data)} models")
    return data


def build_llm_yaml(model_id: str, config: dict) -> dict:
    features = list(config.get("features", []))
    if model_id in KNOWN_TOOL_CALL_MODELS:
        features.extend(["tool-call", "stream-tool-call"])
    if model_id in KNOWN_VISION_MODELS:
        features.append("vision")
    if not features:
        features = ["agent-thought"]

    doc = {
        "model": model_id,
        "label": {"en_US": model_id, "zh_Hans": model_id},
        "model_type": "llm",
        "features": features,
        "model_properties": {
            "mode": "chat",
            "context_size": config["default_context_size"],
        },
        "parameter_rules": config.get("parameters", []),
    }
    return doc


def build_embedding_yaml(model_id: str, config: dict) -> dict:
    return {
        "model": model_id,
        "label": {"en_US": model_id, "zh_Hans": model_id},
        "model_type": "text-embedding",
        "model_properties": {
            "context_size": config["default_context_size"],
            "max_chunks": 1,
        },
    }


def build_rerank_yaml(model_id: str, config: dict) -> dict:
    return {
        "model": model_id,
        "label": {"en_US": model_id, "zh_Hans": model_id},
        "model_type": "rerank",
        "model_properties": {
            "context_size": config["default_context_size"],
        },
    }


def build_tts_yaml(model_id: str, _config: dict) -> dict:
    return {
        "model": model_id,
        "label": {"en_US": model_id, "zh_Hans": model_id},
        "model_type": "tts",
        "model_properties": {
            "default_voice": "default",
        },
    }


def build_speech2text_yaml(model_id: str, _config: dict) -> dict:
    return {
        "model": model_id,
        "label": {"en_US": model_id, "zh_Hans": model_id},
        "model_type": "speech2text",
        "model_properties": {
            "file_upload_limit": 25,
            "supported_file_extensions": "mp3,mp4,mpeg,mpga,m4a,wav,webm",
        },
    }


BUILDERS = {
    "llm": build_llm_yaml,
    "text_embedding": build_embedding_yaml,
    "rerank": build_rerank_yaml,
    "tts": build_tts_yaml,
    "speech2text": build_speech2text_yaml,
}


def write_yaml_file(filepath: str, data: dict):
    with open(filepath, "w", encoding="utf-8") as f:
        yaml.dump(data, f, default_flow_style=False, allow_unicode=True, sort_keys=False)


def clean_old_yamls(target_dir: str):
    for fname in os.listdir(target_dir):
        if fname.endswith(".yaml") and fname != "_position.yaml":
            fpath = os.path.join(target_dir, fname)
            if not fname.endswith(".py"):
                os.remove(fpath)


def main():
    seen_models: dict[str, set] = {}

    for api_type, config in TYPE_MAP.items():
        dir_name = config["dir"]
        target_dir = os.path.join(MODELS_DIR, dir_name)
        os.makedirs(target_dir, exist_ok=True)

        if dir_name not in seen_models:
            seen_models[dir_name] = set()
            clean_old_yamls(target_dir)

        print(f"\n[{api_type}] -> models/{dir_name}/")
        models = fetch_models(api_type)

        builder = BUILDERS[dir_name]
        for model_info in models:
            model_id = model_info["id"]
            if model_id in seen_models[dir_name]:
                continue
            seen_models[dir_name].add(model_id)

            doc = builder(model_id, config)
            safe_name = model_id.replace("/", "_").replace("\\", "_")
            filepath = os.path.join(target_dir, f"{safe_name}.yaml")
            write_yaml_file(filepath, doc)
            print(f"    Generated {safe_name}.yaml")

        position = [m["id"] for m in models]
        existing_pos_path = os.path.join(target_dir, "_position.yaml")
        if os.path.exists(existing_pos_path):
            with open(existing_pos_path, "r", encoding="utf-8") as f:
                existing = yaml.safe_load(f) or []
            for item in position:
                if item not in existing:
                    existing.append(item)
            position = existing
        else:
            unique = []
            for item in position:
                if item not in unique:
                    unique.append(item)
            position = unique

        write_yaml_file(os.path.join(target_dir, "_position.yaml"), position)
        print(f"  Updated _position.yaml ({len(position)} models)")

    print("\nDone! All model YAMLs have been generated.")


if __name__ == "__main__":
    main()
