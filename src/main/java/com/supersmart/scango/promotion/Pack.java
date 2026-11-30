package com.supersmart.scango.promotion;

import java.math.BigDecimal;

/**
 * One way a promotion can discount a line: use {@code units} units of the line to save {@code saving}.
 * A pack can be used repeatedly on the same line (e.g. "3 for 12" twice on 7 units).
 * Rules return the exact saving; the engine rounds it to agorot.
 */
public record Pack(int units, BigDecimal saving) {

    public Pack {
        if (units < 1) {
            throw new IllegalArgumentException("units must be >= 1: " + units);
        }
    }
}
