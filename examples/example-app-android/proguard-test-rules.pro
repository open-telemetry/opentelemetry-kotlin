# When the tested build type is minified, AGP also runs R8 over the androidTest APK, so missing
# classes there need rules here.

# Compile-only annotations referenced by androidx.test that aren't present at runtime.
-dontwarn com.google.errorprone.annotations.**
