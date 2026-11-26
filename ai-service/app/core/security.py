"""内部服务鉴权模块，基于 X-Internal-Token 请求头校验。"""

import os
import secrets
from fastapi import Header, HTTPException, status

DEFAULT_INTERNAL_TOKEN = "quest-forge-internal-dev-token"


def get_expected_internal_token() -> str:
    """动态读取环境变量中的内部通信密钥，缺省返回本地开发默认值。"""
    return os.getenv("INTERNAL_TOKEN", DEFAULT_INTERNAL_TOKEN)


async def verify_internal_token(
    x_internal_token: str | None = Header(default=None, alias="X-Internal-Token"),
) -> str:
    """
    校验内部请求头 X-Internal-Token。

    - 缺失或为空：返回 401 Unauthorized
    - 令牌不匹配：返回 403 Forbidden
    """
    if not x_internal_token:
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="缺少 X-Internal-Token 请求头",
        )

    expected = get_expected_internal_token()
    if not secrets.compare_digest(x_internal_token, expected):
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="无效的 X-Internal-Token",
        )

    return x_internal_token
