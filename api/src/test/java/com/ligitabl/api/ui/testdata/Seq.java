package com.ligitabl.api.ui.testdata;

import java.util.concurrent.atomic.AtomicInteger;

/** Numbers for columns that must be unique but that no test cares about. */
final class Seq {

    private static final AtomicInteger NEXT = new AtomicInteger(1);

    private Seq() {}

    static int next() {
        return NEXT.getAndIncrement();
    }
}
