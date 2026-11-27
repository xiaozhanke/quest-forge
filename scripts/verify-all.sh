#!/usr/bin/env bash
# Quest Forge 全栈质量门禁一键验收脚本
# 串联执行：Backend 编译告警/测试/ArchUnit/PMD/CPD -> Frontend 类型检查/ESLint/构建 -> Doc Worker 编译/AST守卫/单元测试

set -euo pipefail

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"

echo "=========================================="
echo "1/3 Backend 质量门禁（编译 + 单测/集成测试 + ArchUnit + PMD + CPD）"
echo "=========================================="
cd "$ROOT_DIR/backend"
# 若本地 Docker 容器 quest-forge-postgres 正在运行，幂等确保独立测试库 quest_forge_test 存在
if command -v docker >/dev/null 2>&1 && docker inspect -f '{{.State.Running}}' quest-forge-postgres 2>/dev/null | grep -q true; then
  if ! docker exec quest-forge-postgres psql -U "${DB_USERNAME:-quest_forge}" -d postgres -tc "SELECT 1 FROM pg_database WHERE datname = 'quest_forge_test'" 2>/dev/null | grep -q 1; then
    docker exec quest-forge-postgres psql -U "${DB_USERNAME:-quest_forge}" -d postgres -c "CREATE DATABASE quest_forge_test;"
  fi
fi
MVN_ARGS=()
if [ -f "/tmp/quest-forge-mvn-settings.xml" ] && [ ! -r "$HOME/.m2/settings.xml" ]; then
  MVN_ARGS=(-s /tmp/quest-forge-mvn-settings.xml -o)
fi
./mvnw ${MVN_ARGS[@]+"${MVN_ARGS[@]}"} test pmd:check pmd:cpd-check

echo "=========================================="
echo "2/3 Frontend 质量门禁（vue-tsc + ESLint + Vite 构建）"
echo "=========================================="
cd "$ROOT_DIR/frontend"
npm run type-check
npm run lint
npm run build

echo "=========================================="
echo "3/3 Doc Worker 质量门禁（py_compile + AST 架构守卫 + unittest）"
echo "=========================================="
cd "$ROOT_DIR/ai-service"
PY_BIN=".venv/bin/python"
if [ ! -x "$PY_BIN" ]; then
  PY_BIN="python3"
fi
"$PY_BIN" -m py_compile app/main.py app/api/*.py app/core/*.py app/schemas/*.py app/services/*.py tests/*.py
"$PY_BIN" -m unittest discover -s tests -v

echo "=========================================="
echo "全部三端质量门禁验收通过！"
echo "=========================================="
