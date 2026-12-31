package dev.techperf.compat;

/** Added to Arcade's GlobalEventHandler: true when nothing would receive an event of this type. */
public interface ArcadeUnheard {
    boolean techperf$isUnheard(Class<?> type);
}
