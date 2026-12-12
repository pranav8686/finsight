"""Launch the hackathon demo with Flask and SQLite only."""
import os
import secrets
from pathlib import Path

from flask import Flask

import studio
import research
import replay
import xray
import portfolio
import community
import finance
import lab


def create_app():
    app = Flask(__name__)
    secret = os.environ.get("FINSIGHT_SECRET_KEY")
    if not secret:
        path = Path(__file__).with_name("paper.local.key")
        try:
            with path.open("x", encoding="ascii") as file:
                file.write(secrets.token_hex(32))
        except FileExistsError:
            pass
        secret = path.read_text(encoding="ascii").strip()
    app.secret_key = secret
    app.config.update(SESSION_COOKIE_HTTPONLY=True, SESSION_COOKIE_SAMESITE="Lax")
    app.register_blueprint(studio.bp)
    app.register_blueprint(research.bp)
    app.register_blueprint(replay.bp)
    app.register_blueprint(xray.bp)
    app.register_blueprint(portfolio.bp)
    app.register_blueprint(community.bp)
    app.register_blueprint(finance.bp)
    app.register_blueprint(lab.bp)
    return app


if __name__ == "__main__":
    create_app().run(port=5000)

