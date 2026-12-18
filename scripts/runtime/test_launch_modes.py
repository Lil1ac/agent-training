"""只用临时配置和替身 Maven 检查开发启动入口，禁止继承真实的模型或数据库配置。"""

import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest


ROOT = Path(__file__).resolve().parents[2]


def bash_executable():
    if os.name != "nt":
        return shutil.which("bash")
    # 不通过 Windows 的 bash.exe 启动 WSL，使用 Git 自带的 Bash。
    git = shutil.which("git")
    if git:
        path = Path(git).resolve().parents[1] / "bin/bash.exe"
        if path.is_file():
            return str(path)


class LaunchModeTest(unittest.TestCase):
    def test_restart_only_supplies_credentials_to_their_owner(self):
        from service_environment import scoped_environment

        env = {"ecnu_api_key": "campus", "ECNU_CHAT_MODEL": "ecnu-plus", "WORKFLOW_MCP_KEY": "tools",
               "WORKFLOW_MODEL_TOKEN": "direct", "WORKFLOW_SANDBOX_TOKEN": "sandbox",
               "WORKFLOW_STORAGE_SECRET_KEY": "storage", "WORKFLOW_RERANK_MODEL": "rank",
               "WORKFLOW_DOCUMENTS_TOKEN": "docs", "RUNNER_CODE_TOKEN": "private", "PORT": "1"}
        self.assertEqual(scoped_environment("resource", env),
                         {"ecnu_api_key": "campus", "ECNU_CHAT_MODEL": "ecnu-plus", "WORKFLOW_MODEL_TOKEN": "direct",
                          "WORKFLOW_STORAGE_SECRET_KEY": "storage", "WORKFLOW_RERANK_MODEL": "rank",
                          "WORKFLOW_DOCUMENTS_TOKEN": "docs", "PORT": "1"})
        for name in ("lab", "lab-peer"):
            self.assertEqual(scoped_environment(name, env), {"WORKFLOW_MCP_KEY": "tools",
                             "WORKFLOW_SANDBOX_TOKEN": "sandbox", "PORT": "1"})
        for name in ("frontend", "user", "gateway", "execution", "task"):
            self.assertEqual(scoped_environment(name, env), {"PORT": "1"})
        self.assertEqual(len(env), 10)

    def verify_launcher(self, executable, name):
        cache = ROOT / ".cache"
        cache.mkdir(exist_ok=True)
        with tempfile.TemporaryDirectory(prefix="launch-", dir=cache) as work:
            root = Path(work)
            (root / "scripts").mkdir()
            (root / "agent-training-backend").mkdir()
            script = root / "scripts" / name
            shutil.copyfile(ROOT / "scripts" / name, script)
            env = {k: v for k, v in os.environ.items() if k.upper() in {
                "SYSTEMROOT", "COMSPEC", "PATH", "PATHEXT", "WINDIR", "TEMP", "TMP", "SYSTEMDRIVE"}}
            env.update(HOME=work, USERPROFILE=work, POWERSHELL_TELEMETRY_OPTOUT="1",
                       RUNNER_CODE_TOKEN="never", WORKFLOW_DOCUMENTS_TOKEN="docs", WORKFLOW_STORAGE_SECRET_KEY="storage")
            if name.endswith(".sh"):
                command = [executable, "--noprofile", "--norc", "-c",
                           # 解析 .env 时禁止让 xargs 把值变成外部进程的命令行参数。
                           'function xargs() { return 92; }; '
                           'function mvn() { printf "fixture %s\\n" "$*"; '
                           'echo "scope $WORKFLOW_MODEL_TOKEN/$WORKFLOW_DOCUMENTS_TOKEN/$WORKFLOW_SANDBOX_TOKEN/'
                           '$WORKFLOW_MCP_TOOLS_CATALOG_TOKEN/$RUNNER_CODE_TOKEN/$RUNNER_DOCUMENT_TOKEN/$ECNU_API_KEY/$ECNU_CHAT_MODEL/$WORKFLOW_STORAGE_SECRET_KEY/$WORKFLOW_RERANK_MODEL"; }\n'
                           'source "$1" "$2"', "fixture", str(script)]
            else:
                command = [executable, "-NoProfile", "-NonInteractive", "-Command",
                           'function mvn { Write-Output ("fixture " + ($args -join " "))\n'
                           'Write-Output "scope $env:WORKFLOW_MODEL_TOKEN/$env:WORKFLOW_DOCUMENTS_TOKEN/'
                           '$env:WORKFLOW_SANDBOX_TOKEN/$env:WORKFLOW_MCP_TOOLS_CATALOG_TOKEN/'
                           '$env:RUNNER_CODE_TOKEN/$env:RUNNER_DOCUMENT_TOKEN/$env:ECNU_API_KEY/$env:ECNU_CHAT_MODEL/$env:WORKFLOW_STORAGE_SECRET_KEY/$env:WORKFLOW_RERANK_MODEL" }\n'
                           "& ./scripts/run-with-env.ps1 -Service $env:TEST_SERVICE"]
            config = ("SPRING_DATASOURCE_URL=jdbc:fixture\nSPRING_DATASOURCE_USERNAME=fixture\n"
                      "SPRING_DATASOURCE_PASSWORD=fixture\nWORKFLOW_MODEL_TOKEN=model\nRUNNER_DOCUMENT_TOKEN=never\n"
                      "WORKFLOW_SANDBOX_TOKEN=code\nWORKFLOW_RERANK_MODEL=rank\nWORKFLOW_MCP_TOOLS_CATALOG_TOKEN=mcp\nECNU_API_KEY= \"campus\" # 本机\n")
            for service in ("service-resource", "service-lab", "service-task", "service-gateway"):
                with self.subTest(name=name, service=service):
                    (root / ".env").write_bytes(config.replace("\n", "\r\n").encode())
                    args = command + ([service] if name.endswith(".sh") else [])
                    result = subprocess.run(args, cwd=root, env={**env, "TEST_SERVICE": service, "ECNU_CHAT_MODEL": "ecnu-plus"},
                                            capture_output=True, timeout=18)
                    self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
                    output = result.stdout.decode("utf-8", errors="replace").replace("\\", "/")
                    self.assertIn("fixture ", output)
                    self.assertIn(f"agent-training-service/{service}/pom.xml", output)
                    self.assertIn("spring-boot:run", output)
                    self.assertNotIn("-P", output)
                    expected = {"service-resource": "model/docs////", "service-lab": "//code/mcp//"}
                    campus = "/campus/ecnu-plus" if service == "service-resource" else "//"
                    storage = "/storage/rank" if service == "service-resource" else "//"
                    self.assertIn("scope " + expected.get(service, "/////") + campus + storage, output.splitlines())

    @unittest.skipUnless(bash_executable(), "需要 Bash")
    def test_bash(self):
        self.verify_launcher(bash_executable(), "run-with-env.sh")

    @unittest.skipUnless(shutil.which("pwsh"), "需要 PowerShell 7")
    def test_powershell(self):
        self.verify_launcher(shutil.which("pwsh"), "run-with-env.ps1")


if __name__ == "__main__":
    unittest.main()
