"""標準入力のパスワードを Liberty の PasswordHasher と同じ形式でハッシュ化して出力する（標準ライブラリだけ）。

    printf '%s' "$PASSWORD" | python deploy/pbkdf2_hash.py
    -> pbkdf2_sha256$120000$<ソルト Base64>$<ハッシュ Base64>

パスワードはコマンドライン引数に置かない（ps やシェル履歴に残さない）。deploy/railway.sh demo-password が使う。
"""

from __future__ import annotations

import base64
import hashlib
import secrets
import sys

ITERATIONS = 120_000  # backend の PasswordHasher.ITERATIONS と同じ


def pbkdf2_hash(password: str, salt: bytes | None = None) -> str:
    """pbkdf2_sha256$回数$ソルト(Base64)$ハッシュ(Base64) を返す（ソルト 16 バイト・鍵長 32 バイト）。"""
    salt = salt if salt is not None else secrets.token_bytes(16)
    dk = hashlib.pbkdf2_hmac("sha256", password.encode("utf-8"), salt, ITERATIONS, 32)
    return f"pbkdf2_sha256${ITERATIONS}${base64.b64encode(salt).decode()}${base64.b64encode(dk).decode()}"


if __name__ == "__main__":
    password = sys.stdin.read().rstrip("\r\n")
    # backend のパスワード規則（10〜64 文字・英字と数字を含む）
    if not (10 <= len(password) <= 64) or not any(c.isalpha() for c in password) or not any(c.isdigit() for c in password):
        sys.exit("パスワードは 10〜64 文字で、英字と数字を含めてください。")
    print(pbkdf2_hash(password))
