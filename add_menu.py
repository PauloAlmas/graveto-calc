import re

# Read the NavDrawer.kt file
with open('C:\\Dev\\GravetoCalc\\app\\src\\main\\java\\pt\\graveto\\calc\\NavDrawer.kt', 'r', encoding='utf-8') as f:
    content = f.read()

# New menu item to add in the DADOS section, after the export CTSV item
# The DADOS section starts at line with "addNavSection(box, t(R.string.nav_sec_dados))"
# We want to add after the export_tsv item (around line 169)

new_item = '''\    // Opção de importar estrutura do Money Manager
    addNavItem(box, DrawerIcon.Kind.HELP, t(R.string.import_mm_structure)) { importMoneyManagerStructure() }'''

# Find the position - look for the export_tsv item in DADOS section
# Pattern: the line with addNavItem for export_tsv in DADOS section
pattern = r'''    // Opção de escolha de formato de exportação \(CSV vs Money Manager \.tsv\)'''
match = re.search(pattern, content)
if match:
    pos = match.start()
    # Find the actual addNavItem line for export_tsv
    lines = content[pos:pos+500].split('\n')
    # Look for the specific line
    for i, line in enumerate(lines):
        if 'export_tsv' in line and 'showExportDialog' in content[pos:pos+200]:
            # Insert after this line
            insert_after = pos + sum(len(l) + 1 for l in lines[:i])
            content = content[:insert_after] + '\n' + new_item + '\n' + content[insert_after:]
            print('Inserted after line', i)
            break
else:
    # Fallback: append after the DADOS section header
    fallback_pos = content.find('addNavSection(box, t(R.string.nav_sec_dados))')
    if fallback_pos >= 0:
        # Find the next addNavItem after the section header
        section_content = content[fallback_pos:fallback_pos+1000]
        # Find the last addNavItem in this section
        item_match = re.search(r'addNavItem\(box,', section_content)
        if item_match:
            item_pos = item_match.end() + fallback_pos
            content = content[:item_pos] + '\n' + new_item + '\n' + content[item_pos:]
            print('Fallback insert at', item_pos)

with open('C:\\Dev\\GravetoCalc\\app\\src\\main\\java\\pt\\graveto\\calc\\NavDrawer.kt', 'w', encoding='utf-8') as f:
    f.write(content)

print('NavDrawer.kt updated')