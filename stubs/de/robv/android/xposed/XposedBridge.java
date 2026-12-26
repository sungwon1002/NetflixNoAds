package de.robv.android.xposed;
import java.util.Set;
public final class XposedBridge {
    public static void log(String text) { throw new RuntimeException("stub"); }
    public static void log(Throwable error) { throw new RuntimeException("stub"); }
    public static Set<XC_MethodHook.Unhook> hookAllMethods(Class<?> type, String name, XC_MethodHook hook) { throw new RuntimeException("stub"); }
    public static Set<XC_MethodHook.Unhook> hookAllConstructors(Class<?> type, XC_MethodHook hook) { throw new RuntimeException("stub"); }
}
