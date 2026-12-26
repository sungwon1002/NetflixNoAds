package app.noads;

import java.io.File;
import java.lang.reflect.Field;
import java.util.Collection;
import java.util.Collections;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public final class Main implements IXposedHookLoadPackage {
    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam app) {
        if (!"com.netflix.mediaclient".equals(app.packageName)) return;
        Targets targets;
        try {
            targets = Targets.load(new File(app.appInfo.sourceDir), new File(app.appInfo.dataDir, "cache/noads.txt"));
        } catch (Throwable e) {
            log("클래스 검색 실패", e);
            return;
        }
        try {
            hookAdverts(targets, app.classLoader);
        } catch (Throwable e) {
            log("본편 광고 후킹 실패", e);
        }
        try {
            hookPause(targets, app.classLoader);
        } catch (Throwable e) {
            log("일시정지 광고 후킹 실패", e);
        }
    }

    /** The ad list of a title. With an empty list the player schedules no ads. */
    private static void hookAdverts(Targets targets, ClassLoader loader) {
        int hooks = 0;
        for (String name : targets.adverts) {
            hooks += XposedBridge.hookAllConstructors(XposedHelpers.findClass(java(name), loader), new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        Object adverts = param.thisObject;
                        Object old = field(adverts, "adBreaks").get(adverts);
                        field(adverts, "adBreaks").set(adverts, Collections.emptyList());
                        field(adverts, "defaultAdBreaks").set(adverts, null);
                        log("광고 구간 " + (old instanceof Collection ? ((Collection<?>) old).size() : 0) + "개 제거", null);
                    } catch (Throwable e) {
                        log("광고 목록 비우기 실패", e);
                    }
                }
            }).size();
        }
        log("본편 광고: 후킹 " + hooks + "개 " + targets.adverts, null);
    }

    /**
     * The "player paused" event carries data only when a pause ad may be shown, and Netflix does nothing without it.
     * The tiny constructor of the event may be inlined, so this hooks the methods that read the data instead.
     */
    private static void hookPause(Targets targets, ClassLoader loader) {
        int hooks = 0;
        for (String reader : targets.pauseReaders) {
            String[] parts = reader.split("#");
            hooks += XposedBridge.hookAllMethods(XposedHelpers.findClass(java(parts[0]), loader), parts[1], new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        for (Object arg : param.args) if (arg != null && isPauseEvent(targets, arg)) clear(arg);
                    } catch (Throwable e) {
                        log("일시정지 광고 막기 실패", e);
                    }
                }
            }).size();
        }
        log("일시정지 광고: 후킹 " + hooks + "개 " + targets.pauseReaders, null);
    }

    private static boolean isPauseEvent(Targets targets, Object object) {
        return targets.pauseEvents.contains("L" + object.getClass().getName().replace('.', '/') + ";");
    }

    private static void clear(Object event) throws IllegalAccessException {
        for (Field field : event.getClass().getDeclaredFields()) {
            if (!java(Targets.PAUSE_DATA).equals(field.getType().getName())) continue;
            field.setAccessible(true);
            if (field.get(event) == null) continue;
            field.set(event, null);
            log("일시정지 광고 막음", null);
        }
    }

    private static Field field(Object object, String name) throws NoSuchFieldException {
        Field field = object.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static String java(String type) { return type.substring(1, type.length() - 1).replace('/', '.'); }

    private static void log(String message, Throwable error) {
        XposedBridge.log("[NoAds] " + message);
        if (error != null) XposedBridge.log(error);
    }
}
