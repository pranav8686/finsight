"""Database helpers shared by every route (MySQL + MongoDB)."""
import getpass
import sys

import mysql.connector
from pymongo import MongoClient
from werkzeug.security import generate_password_hash

import config


def get_mysql_connection():
    return mysql.connector.connect(**config.mysql_config())


def get_mongo_db():
    # short timeout so the site stays usable (instead of hanging) if MongoDB is off
    client = MongoClient(config.CFG["mongo_uri"], serverSelectionTimeoutMS=2500)
    return client[config.CFG["mongo_db"]]


def fetch_all(cursor, query, params=None):
    cursor.execute(query, params or ())
    return cursor.fetchall()


def ensure_db_access():
    """Make sure we can reach MySQL; if the password is wrong, ask for it once."""
    for _ in range(3):
        try:
            get_mysql_connection().close()
            return True
        except mysql.connector.Error as err:
            if err.errno == 1045 and sys.stdin and sys.stdin.isatty():
                print(f"\n[db] MySQL rejected the password for user '{config.CFG['mysql_user']}'.")
                pw = getpass.getpass("     Enter your MySQL password (hidden while typing): ")
                config.CFG["mysql_password"] = pw
                try:
                    get_mysql_connection().close()
                except mysql.connector.Error:
                    continue
                answer = input("     Remember it in config.local.json so you are not asked again? [y/N] ")
                if answer.strip().lower() == "y":
                    config.save_local(mysql_password=pw)
                    print("     Saved.")
                return True
            print(f"[db] Cannot connect to MySQL: {err}")
            if err.errno == 1045:
                print("     No keyboard input here (e.g. the VS Code Run button). Open http://127.0.0.1:5000 -\n"
                      "     the site will ask for the MySQL password in the browser. Or run 'python app.py' in a terminal.")
            if err.errno == 1049:
                print("     The 'finsight' database does not exist yet - run the SQL setup script first "
                      "(see README: 04_SQL_Schema or setup/00_ALL_IN_ONE.sql).")
            return False
    return False


def run_migrations():
    """Idempotent upgrades so login works without any manual SQL."""
    try:
        conn = get_mysql_connection()
    except mysql.connector.Error as err:
        print(f"[migration] Skipped - could not connect to MySQL: {err}")
        return
    cur = conn.cursor()
    try:
        try:
            cur.execute("ALTER TABLE investor ADD COLUMN password_hash VARCHAR(255) NULL")
            conn.commit()
            print("[migration] Added password_hash column to investor table.")
        except mysql.connector.Error as err:
            if err.errno != 1060:          # 1060 = column already exists (fine)
                raise
        demo = config.CFG.get("demo_password")
        if demo:
            cur.execute("UPDATE investor SET password_hash = %s WHERE password_hash IS NULL",
                        (generate_password_hash(demo),))
            if cur.rowcount:
                print(f"[migration] Gave {cur.rowcount} seeded investors the demo password.")
            conn.commit()
    finally:
        cur.close()
        conn.close()


def ensure_asset(cur, symbol, name, asset_type, exchange, price=None):
    """Return asset_id for `symbol`, creating the asset row (and today's price) if needed.
    `cur` is a plain (tuple) cursor."""
    cur.execute("SELECT asset_id FROM asset WHERE symbol = %s", (symbol,))
    row = cur.fetchone()
    if row:
        asset_id = row[0]
    else:
        cur.execute(
            "INSERT INTO asset (symbol, name, asset_type, sector_id, exchange) "
            "VALUES (%s, %s, %s, NULL, %s)",
            (symbol, (name or symbol)[:100], asset_type, exchange),
        )
        asset_id = cur.lastrowid
    if price:
        upsert_price(cur, asset_id, price)
    return asset_id


def upsert_price(cur, asset_id, price):
    cur.execute(
        """
        INSERT INTO market_price (asset_id, price_date, open_price, high_price, low_price, close_price, volume)
        VALUES (%s, CURDATE(), %s, %s, %s, %s, 0)
        ON DUPLICATE KEY UPDATE
            close_price = VALUES(close_price),
            high_price  = GREATEST(high_price, VALUES(close_price)),
            low_price   = LEAST(low_price, VALUES(close_price))
        """,
        (asset_id, price, price, price, price),
    )


def latest_db_price(cur, symbol):
    cur.execute(
        "SELECT mp.close_price FROM market_price mp JOIN asset a ON a.asset_id = mp.asset_id "
        "WHERE a.symbol = %s ORDER BY mp.price_date DESC, mp.price_id DESC LIMIT 1",
        (symbol,),
    )
    row = cur.fetchone()
    return float(row[0]) if row else None
