"""Локальная WSS-песочница: отдельные данные, тестовый допуск, без бэкенда."""
import sys
from pathlib import Path

import uvicorn
from mobachess_server.app import create_app
from mobachess_server.settings import Settings


if __name__ == "__main__":
    root = Path(sys.argv[1]).resolve()
    port = int(sys.argv[2]) if len(sys.argv) > 2 else 8765
    data = root / ".local" / "sandbox-dev"
    tls = root / ".local" / "tls"
    settings = Settings(
        local_mode=True, game_setup="draft", backend_target=None,
        local_player_ids={}, host="127.0.0.1", port=port,
        room_directory=data / "rooms", draft_directory=data / "drafts",
        result_directory=data / "results", tls_certificate=tls / "localhost.crt",
        tls_key=tls / "localhost.key",
    )
    uvicorn.run(create_app(settings), host=settings.host, port=settings.port,
                ssl_certfile=str(settings.tls_certificate), ssl_keyfile=str(settings.tls_key),
                ws_max_size=settings.max_message_bytes, workers=1)
