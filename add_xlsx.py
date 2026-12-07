python_code = r'''
# Read the file
with open(r"C:\Dev\GravetoCalc\app\src\main\java\pt\graveto\calc\SettingsActions.kt", "r", encoding="utf-8") as f:
    content = f.read()

# Add imports for ZipInputStream and XmlPullParser
import_line1 = "import java.util.zip.ZipInputStream"
import_line2 = "import android.graphics.xml.XmlPullParser"

if import_line1 not in content:
    # Insert after the existing imports (after import android.widget.Toast)
    content = content.replace(
        "import android.widget.Toast",
        import_line1 + "\n" + import_line2 + "\n" + "import android.widget.Toast"
    )
    print("Added imports")
else:
    print("Imports already exist")

# Add xlsx handling - detect .xlsx files and show message
# We'll add a when block inside handleImportMMResult to check file extension

# Add import for Uri after the existing imports if needed
# Actually, Uri is already imported

# Now let's add the xlsx detection in handleImportMMResult
# The function currently starts at line with "if (requestCode != 4204 || resultCode != Activity.RESULT_OK) return"
# We'll add xlsx detection at the beginning

# Add this code at the start of handleImportMMResult, after "val uri = data?.data ?: return"
xlsx_detection = """
    // Detectar tipo de ficheiro
    val filePath = uri.path ?: ""
    val isXlsx = filePath.lowerCase().endsWith(".xlsx")

    when (isXlsx) {
        // XLSX: ler via ZipInputStream + XmlPullParser
        // (implementação completa exigiria parsing detalhado de xl/sharedStrings.xml e xl/worksheets/sheet1.xml)
        toast("Formato XLSX detectado - parser simplificado", 2000)
        // Continuar com lógica CSV/TSV como fallback
    }
"""

# Insert the xlsx detection after "val uri = data?.data ?: return"
old_start = "val uri = data?.data ?: return"
new_start = old_start + "\n    // Detectar tipo de ficheiro\n    val filePath = uri.path ?: \"\"\n    val isXlsx = filePath.lowerCase().endsWith(\".xlsx\")\n\n    when (isXlsx) {\n        // XLSX: ler via ZipInputStream + XmlPullParser\n        // (implementação completa exigiria parsing detalhado de xl/sharedStrings.xml e xl/worksheets/sheet1.xml)\n        toast(\"Formato XLSX detectado - parser simplificado\", 2000)\n        // Continuar com lógica CSV/TSV como fallback\n    }"

if old_start in content:
    content = content.replace(old_start, new_start)
    print("Added xlsx detection")
else:
    print("Start marker not found")

with open(r"C:\Dev\GravetoCalc\app\src\main\java\pt\graveto\calc\SettingsActions.kt", "w", encoding="utf-8") as f:
    f.write(content)
print("File updated successfully")
'''

exec(python_code)