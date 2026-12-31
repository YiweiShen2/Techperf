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
