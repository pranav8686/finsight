"""
FinSight configuration
======================
One place for database settings. Resolution order (later wins):
  1. defaults below
  2. config.local.json  (created automatically if you choose to save your password)
  3. environment variables  FINSIGHT_MYSQL_PASSWORD, FINSIGHT_MYSQL_USER, ...

You normally do NOT need to edit this file: if the MySQL password is missing or
wrong, `python app.py` asks for it once and offers to remember it.
"""
import json
import os

BASE_DIR = os.path.dirname(os.path.abspath(__file__))
LOCAL_FILE = os.path.join(BASE_DIR, "config.local.json")

_DEFAULTS = {
    "mysql_host": "localhost",
    "mysql_user": "root",
    "mysql_password": "",
    "mysql_database": "finsight",
    "mongo_uri": "mongodb://localhost:27017/",
    "mongo_db": "finsight",
    # Password given to the 15 seeded sample investors (who have no password yet),
    # so you can log in as any of them for a demo. Set to "" to disable.
    "demo_password": "finsight123",
    "secret_key": "finsight-local-secret-change-me",
}


def _load():
    cfg = dict(_DEFAULTS)
    if os.path.exists(LOCAL_FILE):
        try:
            with open(LOCAL_FILE, encoding="utf-8") as f:
                cfg.update(json.load(f))
        except Exception as exc:  # corrupt file should not stop the app
            print(f"[config] Ignoring unreadable config.local.json: {exc}")
    for key in _DEFAULTS:
        env_name = "FINSIGHT_" + key.upper()
        if env_name in os.environ:
            cfg[key] = os.environ[env_name]
    return cfg


CFG = _load()


def mysql_config():
    return {
        "host": CFG["mysql_host"],
        "user": CFG["mysql_user"],
        "password": CFG["mysql_password"],
        "database": CFG["mysql_database"],
    }


def save_local(**updates):
    data = {}
    if os.path.exists(LOCAL_FILE):
        try:
            with open(LOCAL_FILE, encoding="utf-8") as f:
                data = json.load(f)
        except Exception:
            data = {}
    data.update(updates)
    with open(LOCAL_FILE, "w", encoding="utf-8") as f:
        json.dump(data, f, indent=2)
    CFG.update(updates)
