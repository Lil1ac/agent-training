# agent-training

基于 Dify 的示例/训练项目。

## 本地运行 Dify

本仓库**不包含** Dify 源码。本地开发需要自行准备 Dify 环境，任选其一：

1. **克隆到当前项目下**（若需改 Dify 源码时）  
   ```bash
   git clone https://github.com/langgenius/dify.git
   ```
   克隆后 `dify/` 会被本仓库的 `.gitignore` 忽略，不会提交。

2. **使用官方 Docker 部署**  
   参考 [Dify 官方文档](https://docs.dify.ai/) 使用 Docker Compose 部署，无需克隆源码。

## 项目结构

- `dify-vue3-demo/` — 前端项目 **agent-training-web**（Vue3），产品名「Agent 实训平台」。
- `dify-springcloud-demo/` — 后端项目 **agent-training-backend**（Spring Cloud）。
