from pathlib import Path
import sys
import tempfile
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import check_reflection_keeps

MANIFEST = (
    '<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="x"><application>'
    '<service android:name="com.google.mlkit.common.internal.MlKitComponentDiscoveryService">'
    '<meta-data android:name="com.google.firebase.components:com.google.mlkit.vision.text.internal.TextRegistrar"'
    ' android:value="com.google.firebase.components.ComponentRegistrar" />'
    '<meta-data android:name="com.google.firebase.components:com.google.mlkit.common.internal.CommonComponentRegistrar"'
    ' android:value="com.google.firebase.components.ComponentRegistrar" />'
    '<meta-data android:name="other" android:value="com.google.firebase.components.ComponentRegistrar" />'
    "</service></application></manifest>"
)

# dexdump's plain output for two classes: one kept its no-argument constructor, one lost it.
DEXDUMP = """
Class #0            -
  Class descriptor  : 'Lcom/google/mlkit/common/internal/CommonComponentRegistrar;'
  Direct methods    -
    #0              : (in Lcom/google/mlkit/common/internal/CommonComponentRegistrar;)
      name          : '<init>'
      type          : '()V'
Class #1            -
  Class descriptor  : 'Lcom/google/mlkit/vision/text/internal/TextRegistrar;'
  Direct methods    -
  Virtual methods   -
    #0              : (in Lcom/google/mlkit/vision/text/internal/TextRegistrar;)
      name          : 'a'
      type          : '()Ljava/util/List;'
Class #2            -
  Class descriptor  : 'Lcom/example/Other;'
  Direct methods    -
    #0              : (in Lcom/example/Other;)
      name          : '<init>'
      type          : '(I)V'
"""


class ReflectionKeepTests(unittest.TestCase):
    def test_the_manifest_names_only_component_registrars(self):
        with tempfile.NamedTemporaryFile("w", suffix=".xml", delete=False) as file:
            file.write(MANIFEST)
        self.assertEqual(
            ["com.google.mlkit.common.internal.CommonComponentRegistrar", "com.google.mlkit.vision.text.internal.TextRegistrar"],
            check_reflection_keeps.manifest_registrars(file.name),
        )

    def test_only_a_no_argument_constructor_counts(self):
        self.assertEqual(
            {"com.google.mlkit.common.internal.CommonComponentRegistrar"},
            check_reflection_keeps.no_argument_constructors(DEXDUMP),
        )

    def test_a_registrar_without_its_constructor_is_missing(self):
        registrars = ["com.google.mlkit.common.internal.CommonComponentRegistrar", "com.google.mlkit.vision.text.internal.TextRegistrar"]
        constructors = check_reflection_keeps.no_argument_constructors(DEXDUMP)
        self.assertEqual(
            ["com.google.mlkit.vision.text.internal.TextRegistrar"],
            check_reflection_keeps.missing_constructors(registrars, constructors),
        )


if __name__ == "__main__":
    unittest.main()
