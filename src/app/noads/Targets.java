package app.noads;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Finds the classes to hook. Their names change with every Netflix update, but these fields keep theirs. */
final class Targets {
    static final String PAUSE_DATA = "Lcom/netflix/mediaclient/ui/pauseads/api/screen/PauseAdsPlayerData;";
    final Set<String> adverts = new LinkedHashSet<>();
    final Set<String> pauseEvents = new LinkedHashSet<>();
    final Set<String> pauseReaders = new LinkedHashSet<>();

    /** Searching takes a moment, so the result is kept until the APK changes. */
    static Targets load(File apk, File cache) throws IOException {
        String key = "1:" + apk.getPath() + ":" + apk.length() + ":" + apk.lastModified();
        try {
            List<String> lines = Files.readAllLines(cache.toPath(), StandardCharsets.UTF_8);
            if (lines.size() == 4 && lines.get(0).equals(key)) {
                Targets targets = new Targets();
                split(lines.get(1), targets.adverts);
                split(lines.get(2), targets.pauseEvents);
                split(lines.get(3), targets.pauseReaders);
                return targets;
            }
        } catch (IOException | RuntimeException ignored) { }

        Targets targets = search(apk);
        // An incomplete result is not kept.
        if (!targets.adverts.isEmpty() && !targets.pauseReaders.isEmpty()) {
            try {
                cache.getParentFile().mkdirs();
                Files.write(cache.toPath(), Arrays.asList(key, String.join(" ", targets.adverts),
                        String.join(" ", targets.pauseEvents), String.join(" ", targets.pauseReaders)), StandardCharsets.UTF_8);
            } catch (IOException | RuntimeException ignored) { }
        }
        return targets;
    }

    private static void split(String line, Set<String> into) {
        for (String name : line.split(" ")) if (!name.isEmpty()) into.add(name);
    }

    static Targets search(File apk) throws IOException {
        Targets targets = new Targets();
        try (ZipFile zip = new ZipFile(apk)) {
            List<ZipEntry> entries = new ArrayList<>();
            for (int i = 1; ; i++) {
                ZipEntry entry = zip.getEntry(i == 1 ? "classes.dex" : "classes" + i + ".dex");
                if (entry == null) break;
                entries.add(entry);
            }
            for (ZipEntry entry : entries) {
                Dex dex = new Dex(read(zip, entry));
                targets.adverts.addAll(dex.classesWithFields("adBreaks", "retainAdBreaks", "defaultAdBreaks"));
                targets.pauseEvents.addAll(dex.eventsCarrying(PAUSE_DATA));
            }
            if (targets.pauseEvents.isEmpty()) return targets;
            for (ZipEntry entry : entries) {
                Dex dex = new Dex(read(zip, entry));
                for (String event : targets.pauseEvents) targets.pauseReaders.addAll(dex.readers(event, PAUSE_DATA));
            }
        }
        return targets;
    }

    private static byte[] read(ZipFile zip, ZipEntry entry) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream((int) entry.getSize());
        byte[] buffer = new byte[1 << 16];
        try (InputStream in = zip.getInputStream(entry)) {
            for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
        }
        return out.toByteArray();
    }
}
