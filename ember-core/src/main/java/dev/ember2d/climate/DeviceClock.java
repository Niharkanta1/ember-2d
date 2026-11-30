package dev.ember2d.climate;

import java.util.TimeZone;

/** The device's wall clock for real-time mode; tests inject a fake. */
interface DeviceClock {

    /** Milliseconds of local time since 1970-01-01 00:00 (UTC plus the time zone and daylight saving offset). */
    long localMillis();

    /** The device clock: {@code System.currentTimeMillis()} in the default time zone. */
    static DeviceClock system() {
        return new DeviceClock() {
            private TimeZone zone;
            private long zoneCheckedAt = Long.MIN_VALUE;

            @Override
            public long localMillis() {
                long now = System.currentTimeMillis();
                if (zone == null || Math.abs(now - zoneCheckedAt) >= 1000L) {
                    zone = TimeZone.getDefault();   // a copy: refreshed once a second, so zone changes are seen
                    zoneCheckedAt = now;
                }
                return now + zone.getOffset(now);
            }
        };
    }
}
