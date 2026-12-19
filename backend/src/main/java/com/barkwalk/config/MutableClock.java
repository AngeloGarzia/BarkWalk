package com.barkwalk.config;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;

// Horloge système remplaçable dans les tests d'intégration.
public final class MutableClock extends Clock {
    private volatile Clock delegate;

    public MutableClock(Clock delegate) {
        this.delegate = delegate;
    }

    public void setDelegate(Clock delegate) {
        this.delegate = delegate;
    }

    @Override
    public ZoneId getZone() {
        return delegate.getZone();
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return delegate.withZone(zone);
    }

    @Override
    public Instant instant() {
        return delegate.instant();
    }
}
