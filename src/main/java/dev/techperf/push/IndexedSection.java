// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.push;

public interface IndexedSection {
    SectionIndex techperf$sectionIndex();
    /** Builds the grid from the current storage if the section is crowded. @return true when the grid is usable */
    boolean techperf$ensureIndex(int threshold);
    Iterable<?> techperf$storage();
}
