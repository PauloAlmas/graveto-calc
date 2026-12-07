import re

# Read the strings file
with open('C:\\Dev\\GravetoCalc\\app\\src\\main\\res\\values\\strings.xml', 'r', encoding='utf-8') as f:
    content = f.read()

# Add new strings before the closing </resources>
new_content = '''    <string name="import_mm_structure">Importar estrutura Money Manager</string>
    <string name="ui_090">Contas importadas: %d</string>
    <string name="ui_091">Categorias importadas: %d</string>'''

# Find position to insert
if '</resources>' in content:
    content = content.replace('</resources>', new_content + '\n</resources>')

with open('C:\\Dev\\GravetoCalc\\app\\src\\main\\res\\values\\strings.xml', 'w', encoding='utf-8') as f:
    f.write(content)

print('Strings added successfully')