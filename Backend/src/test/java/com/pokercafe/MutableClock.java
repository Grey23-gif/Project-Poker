package com.pokercafe;

import java.time.*;
import java.util.concurrent.atomic.AtomicReference;

public class MutableClock extends Clock {
    private final ZoneId zone;
    private final AtomicReference<Duration> offset = new AtomicReference<>(Duration.ZERO);

    public MutableClock() {
        this(ZoneOffset.UTC);
    }

    public MutableClock(ZoneId zone) {
        this.zone = zone;
    }

    public void advance(Duration delta) {
        offset.updateAndGet(cur -> cur.plus(delta));
    }

    public void reset() {
        offset.set(Duration.ZERO);
    }

    @Override
    public ZoneId getZone() {
        return zone;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        MutableClock copy = new MutableClock(zone);
        copy.offset.set(offset.get());
        return copy;
    }

    @Override
    public Instant instant() {
        return Clock.systemUTC().instant().plus(offset.get());
    }
}
