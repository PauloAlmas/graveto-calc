#!/system/bin/sh
sqlite3 /data/user/0/pt.graveto.calc.debug/databases/graveto.db "INSERT INTO expenses (valor, moeda, categoria, data_hora, nota, profile_id) VALUES (37000, 'LAK', 'Comida de Rua', (strftime('%s', 'now') * 1000), 'Sopa', 1);"
echo "Expense inserted"