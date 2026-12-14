# Quest Forge 无状态文档处理 Worker（DOCX 转 PDF + 上海 A4 规范 Word/PDF 导出）
FROM python:3.12-slim-bookworm

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    LANG=C.UTF-8 \
    LC_ALL=C.UTF-8 \
    TZ=Asia/Shanghai \
    CHROMIUM_BIN=/usr/bin/chromium \
    LIBREOFFICE_BIN=/usr/bin/soffice

# 安装无头 LibreOffice、无头 Chromium、Pandoc 与开源中文字体（思源宋体/黑体 + Times 兼容字体）
RUN apt-get update && \
    apt-get install -y --no-install-recommends \
        ca-certificates \
        curl \
        tzdata \
        fontconfig \
        fonts-noto-cjk \
        fonts-liberation \
        libreoffice-writer-nogui \
        chromium \
        pandoc && \
    ln -snf /usr/share/zoneinfo/$TZ /etc/localtime && echo $TZ > /etc/timezone && \
    fc-cache -fv && \
    rm -rf /var/lib/apt/lists/*

WORKDIR /app

COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt

COPY app ./app

EXPOSE 6061

HEALTHCHECK --interval=15s --timeout=5s --start-period=15s --retries=3 \
    CMD curl -fsS http://127.0.0.1:6061/health >/dev/null || exit 1

CMD ["uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "6061"]
