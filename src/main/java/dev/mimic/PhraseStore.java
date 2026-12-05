package dev.mimic;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Хранит фразы игроков из Simple Voice Chat (в виде Opus-кадров по 20 мс).
 * Пакеты микрофона склеиваются во фразы; пауза длиннее silence-gap-ms завершает фразу.
 * Фразы старше memory-minutes удаляются.
 */
public final class PhraseStore {

    private static final long FRAME_MS = 20;

    private record Phrase(long time, List<byte[]> frames) {}

    private static final class Builder {
        final List<byte[]> frames = new ArrayList<>();
        long lastPacket;
    }

    private final Map<UUID, Deque<Phrase>> phrases = new HashMap<>();
    private final Map<UUID, Builder> current = new HashMap<>();
    private volatile Settings settings;

    public PhraseStore(Settings settings) {
        this.settings = settings;
    }

    public void setSettings(Settings settings) {
        this.settings = settings;
    }

    /** Вызывается из потока голосового чата на каждый пакет микрофона. */
    public synchronized void onPacket(UUID player, byte[] opus, long now) {
        Settings s = settings;
        Builder b = current.get(player);
        if (opus == null || opus.length == 0) {
            // пустой пакет = игрок перестал говорить
            if (b != null) finish(player, b, now);
            return;
        }
        if (b != null && now - b.lastPacket > s.silenceGapMs) {
            finish(player, b, now);
            b = null;
        }
        if (b == null) {
            b = new Builder();
            current.put(player, b);
        }
        b.frames.add(opus.clone());
        b.lastPacket = now;
        if (b.frames.size() * FRAME_MS >= s.maxPhraseMs) {
            finish(player, b, now);
        }
    }

    /** Завершает фразы, по которым давно не было пакетов. Вызывается с таймера. */
    public synchronized void flushIdle(long now) {
        long gap = settings.silenceGapMs;
        Iterator<Map.Entry<UUID, Builder>> it = current.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Builder> e = it.next();
            if (now - e.getValue().lastPacket > gap) {
                store(e.getKey(), e.getValue(), now);
                it.remove();
            }
        }
    }

    private void finish(UUID player, Builder b, long now) {
        current.remove(player);
        store(player, b, now);
    }

    private void store(UUID player, Builder b, long now) {
        Settings s = settings;
        if (b.frames.size() * FRAME_MS < s.minPhraseMs) return;
        Deque<Phrase> list = phrases.computeIfAbsent(player, k -> new ArrayDeque<>());
        list.addLast(new Phrase(now, List.copyOf(b.frames)));
        purge(list, now);
    }

    private void purge(Deque<Phrase> list, long now) {
        Settings s = settings;
        while (!list.isEmpty() && (now - list.peekFirst().time() > s.memoryMillis || list.size() > s.maxPhrases)) {
            list.pollFirst();
        }
    }

    /** Случайная фраза игрока за последний час или null. */
    public synchronized List<byte[]> random(UUID player) {
        Deque<Phrase> list = phrases.get(player);
        if (list == null) return null;
        purge(list, System.currentTimeMillis());
        if (list.isEmpty()) return null;
        int idx = ThreadLocalRandom.current().nextInt(list.size());
        Iterator<Phrase> it = list.iterator();
        for (int i = 0; i < idx; i++) it.next();
        return it.next().frames();
    }

    public synchronized int count(UUID player) {
        Deque<Phrase> list = phrases.get(player);
        if (list == null) return 0;
        purge(list, System.currentTimeMillis());
        return list.size();
    }
}
