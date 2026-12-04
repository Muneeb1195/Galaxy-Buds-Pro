# Strip verbose debug/info logging calls in release builds while keeping warnings and errors intact.
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
