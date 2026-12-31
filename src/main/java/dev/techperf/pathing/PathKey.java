// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.pathing;

import java.util.List;
import net.minecraft.core.BlockPos;

/** Path cache key (see PathFinderMixin); outside the mixin package so target code can use it. */
public record PathKey(int mobId, Object type, double x, double y, double z, double bx0, double by0, double bz0,
                               double bx1, double by1, double bz1, boolean onGround, boolean inWater, float step, int fall,
                               int profile, boolean passDoors, boolean openDoors, boolean canFloat, boolean fences,
                               List<BlockPos> targets, float range, int accuracy, float mult, int maxVisited,
                               int rx, int rz, int rw, int rd) {}
