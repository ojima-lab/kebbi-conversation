"""Launch the existing conversation API on Kebbi's loopback interface."""

import argparse
import os
from pathlib import Path
import secrets

import httpx
import uvicorn

from app.settings import Settings


HOST = "127.0.0.1"
PORT = 8000


def configure():
    env = Path(".env")
    if not env.exists():
        template = Path(".env.example").read_text(encoding="utf-8")
        config = template.replace("BACKEND_TOKEN=\n", f"BACKEND_TOKEN={secrets.token_hex(12)}\n")
        with env.open("x", encoding="utf-8") as output:
            output.write(config)
    env.chmod(0o600)


def check(settings):
    headers = {"Authorization": "Bearer " + settings.backend_token}
    try:
        response = httpx.get(f"http://{HOST}:{PORT}/health", headers=headers,
                             timeout=5, trust_env=False)
        if response.status_code == 401:
            raise SystemExit("BACKEND_TOKENが一致しません。設定変更後はFastAPIを再起動してください。")
        response.raise_for_status()
        if response.json() != {"status": "ok", "provider": settings.provider}:
            raise SystemExit("起動中のバックエンドと設定が一致しません。")
    except (httpx.HTTPError, ValueError) as error:
        raise SystemExit("FastAPIに接続できません。Termuxの起動画面を確認してください。") from error
    print(f"接続済み ({settings.provider})")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=("setup", "start", "check"))
    args = parser.parse_args()
    os.chdir(Path(__file__).resolve().parent)
    os.umask(0o077)
    if args.action == "setup":
        configure()
    settings = Settings.from_env()
    if not settings.backend_token:
        raise SystemExit("backend/.env の BACKEND_TOKEN に共有トークンを設定してください。")
    if args.action == "setup":
        print("準備完了。backend/.env の BACKEND_TOKEN をアプリの共有トークン欄に入力してください。")
    elif args.action == "check":
        check(settings)
    else:
        uvicorn.run("app.main:app", host=HOST, port=PORT, access_log=False, proxy_headers=False)


if __name__ == "__main__":
    main()
