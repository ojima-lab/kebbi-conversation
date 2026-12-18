import os
from pathlib import Path
import shutil
import sys

from dotenv import dotenv_values
import httpx
import pytest

import on_device
from app.settings import Settings


def test_setup_creates_private_config_once(tmp_path, monkeypatch):
    template = Path(on_device.__file__).with_name(".env.example")
    shutil.copyfile(template, tmp_path / ".env.example")
    monkeypatch.chdir(tmp_path)
    on_device.configure()
    config = tmp_path / ".env"
    values = dotenv_values(config)
    assert values["LLM_PROVIDER"] == "mock"
    assert values["BACKEND_TOKEN"]
    assert not values["LLM_API_KEY"]
    if os.name == "posix":
        assert config.stat().st_mode & 0o777 == 0o600

    edited = config.read_text() + "# keep custom settings\n"
    config.write_text(edited)
    on_device.configure()
    assert config.read_text() == edited


def test_start_requires_token_and_only_listens_on_loopback(monkeypatch):
    monkeypatch.setattr(sys, "argv", ["on_device.py", "start"])
    monkeypatch.setattr(on_device.os, "chdir", lambda path: None)
    monkeypatch.setattr(on_device.os, "umask", lambda mode: None)
    calls = []
    monkeypatch.setattr(on_device.uvicorn, "run", lambda app, **kw: calls.append((app, kw)))
    monkeypatch.setattr(Settings, "from_env", lambda: Settings())
    with pytest.raises(SystemExit, match="BACKEND_TOKEN"):
        on_device.main()
    assert not calls

    monkeypatch.setattr(Settings, "from_env", lambda: Settings(backend_token="local"))
    on_device.main()
    [(app, options)] = calls
    assert app == "app.main:app"
    assert (options["host"], options["port"]) == ("127.0.0.1", 8000)
    assert not options["proxy_headers"]


@pytest.mark.parametrize("status,provider,error", [
    (200, "mock", None), (401, "mock", "BACKEND_TOKEN"), (200, "openai", "設定"),
])
def test_check_uses_local_credentials(monkeypatch, status, provider, error):
    def get(url, **kwargs):
        assert url == "http://127.0.0.1:8000/health"
        assert kwargs["headers"]["Authorization"] == "Bearer local"
        assert not kwargs["trust_env"]
        return httpx.Response(status, json={"status": "ok", "provider": provider},
                              request=httpx.Request("GET", url))

    monkeypatch.setattr(httpx, "get", get)
    settings = Settings(backend_token="local")
    if error:
        with pytest.raises(SystemExit, match=error):
            on_device.check(settings)
    else:
        on_device.check(settings)
