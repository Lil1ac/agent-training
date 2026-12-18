"""独立的教学 MCP 示例。只绑定回环地址，使用合成数据，无需模型。"""

import argparse
import logging


# 学员提问里只出现目录名称。长度按 Unicode 码点计算，校验码只在工具返回的末尾提供。
CONTEXT_SAMPLES = {
    "长目录": ("实训目录包含课堂练习和资料索引。", 2400, "7391"),
    "星空目录": ("天文台的春季观测课复习星图、月相与观测记录。", 1597, "8254"),
    "地质目录": ("🌍野外实习分成岩石观察、绘制地层图和记录矿物特征。", 3123, "3618"),
    "艺术目录": ("工作坊分为水彩、素描和版画。查找 Atelier 课程及教室信息。", 4422, "5647"),
}


def catalog(keyword):
    if keyword in CONTEXT_SAMPLES:
        text, size, code = CONTEXT_SAMPLES[keyword]
        return (text * (size // len(text) + 1))[:size] + "末尾校验码是" + code + "。"
    return {"天文": "第一章", "第一章": "行星", "自然": "第三章", "第三章": "生物"}.get(keyword, "未收录")


def service(port, calls=None):
    from mcp.server.fastmcp import FastMCP

    # 官方 SDK 默认记录会话 ID。示例不记录凭据、参数和会话信息。
    app = FastMCP("course-catalog", host="127.0.0.1", port=port, json_response=False, log_level="WARNING")
    for logger in ("httpx", "mcp", "mcp.server", "mcp.server.streamable_http_manager",
                   "mcp.server.lowlevel.server", "mcp.server.streamable_http"):
        logging.getLogger(logger).setLevel(logging.WARNING)

    @app.tool()
    def resolve_chapter(keyword: str) -> str:
        """根据课程主题返回章节，根据章节名返回核心概念。"""
        if calls is not None:
            calls.append(keyword)
        return catalog(keyword)

    return app


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--port", type=int, default=18091)
    args = parser.parse_args()
    if not 1 <= args.port <= 65535:
        parser.error("端口无效")
    service(args.port).run(transport="streamable-http")
