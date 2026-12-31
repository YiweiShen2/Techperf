package dev.techperf.dim;

import java.util.Set;
import java.util.UUID;

public interface DimEntityLookup {
    /** UUIDs added or removed while levels overlap this tick, or null when they do not. */
    Set<UUID> techperf$log();
    void techperf$setLog(Set<UUID> log);
}
