python_code = r'''
# Read the file
with open(r"C:\Dev\GravetoCalc\app\src\main\java\pt\graveto\calc\NavDrawer.kt", "r", encoding="utf-8") as f:
    content = f.read()

# 1. Remove the "Export CSV" item from DATA section
# The item to remove contains: addNavItem(box, DrawerIcon.Kind.DOWNLOAD, t(R.string.ui_021)) { exportCsvFile()?.let { shareCsv(it) } }
old_download_item = '    addNavItem(box, DrawerIcon.Kind.DOWNLOAD, t(R.string.ui_021)) { exportCsvFile()?.let { shareCsv(it) } }'
if old_download_item in content:
    # Find its position and remove it, keeping the next line
    idx = content.index(old_download_item)
    # Find the newline after it
    end_idx = content.index('\n', idx) + 1
    # Check if the next line is the comment we want to keep
    next_line = content[end_idx:end_idx+50]
    # Remove the item and keep just the comment line
    content = content[:idx] + content[end_idx:]
    print("Removed Export CSV item from DATA section")
else:
    print("Export CSV item not found in expected position")

# 2. Add "Importar estrutura Money Manager" below "Importar definições"
# Find: addNavItem(box, DrawerIcon.Kind.HELP, t(R.string.import_settings)) { importSettingsFile() }
# And add after it the new item
old_import_line = '    addNavItem(box, DrawerIcon.Kind.HELP, t(R.string.import_settings)) { importSettingsFile() }'
new_import_section = old_import_line + '\n    addNavItem(box, DrawerIcon.Kind.HELP, t(R.string.import_mm_structure)) { importMoneyManagerStructure() }'

if old_import_line in content:
    content = content.replace(old_import_line, new_import_section)
    print("Added Importar estrutura Money Manager item")
else:
    print("Importar definições item not found")

# 3. Update MODES section comment (remove "Export CSV" from comment)
# Find the section with the comment
old_modes_start = '    // Interruptor REAL: o switch reflete o estado e é ele que dispara a ação.'
if old_modes_start in content:
    # Just verifying it exists, no change needed to this comment per task
    print("MODES section comment verified")
else:
    print("MODES section comment not found")

with open(r"C:\Dev\GravetoCalc\app\src\main\java\pt\graveto\calc\NavDrawer.kt", "w", encoding="utf-8") as f:
    f.write(content)

print("NavDrawer.kt updated successfully")
'''

import sys
if 'import sys' not in dir():
    import sys
exec(python_code)