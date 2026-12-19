path = r"C:\BuildX\android\app\src\main\kotlin\com\example\roadintelligence\ui\main\MainScreen.kt"
with open(path, "r", encoding="utf-8") as f:
    c = f.read()

# Add imports
imports_to_add = """import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
"""

c = c.replace(
    "import androidx.compose.runtime.Composable",
    imports_to_add + "import androidx.compose.runtime.Composable"
)

with open(path, "w", encoding="utf-8") as f:
    f.write(c)

print("Added imports to MainScreen.kt")
