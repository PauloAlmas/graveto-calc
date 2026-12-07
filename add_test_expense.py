#!/usr/bin/env python3
import sqlite3
import sys

db_path = "/data/user/0/pt.graveto.calc.debug/databases/graveto.db"
try:
    conn = sqlite3.connect(db_path)
    # Insert test expense: 37000 LAK in Comida de Rua with note "Sopa", profile Dia a Dia (1)
    conn.execute(
        "INSERT INTO expenses (valor, moeda, categoria, data_hora, nota, profile_id) "
        "VALUES (37000, 'LAK', 'Comida de Rua', (strftime('%s', 'now') * 1000), 'Sopa', 1)"
    )
    conn.commit()
    # Verify
    cursor = conn.execute("SELECT * FROM expenses ORDER BY id DESC LIMIT 1")
    row = cursor.fetchone()
    print(f"Inserted expense: {row}")
    conn.close()
    print("Success")
except Exception as e:
    print(f"Error: {e}")
    sys.exit(1)