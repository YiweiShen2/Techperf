// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.push;

public interface IndexedEntity {
    SectionIndex techperf$index();
    void techperf$setIndex(SectionIndex idx);
    long techperf$seq();
    void techperf$setSeq(long seq);
    int techperf$cell();
    void techperf$setCell(int cell);
    int techperf$slot();
    void techperf$setSlot(int slot);
}
