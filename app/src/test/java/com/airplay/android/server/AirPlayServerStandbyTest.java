package com.airplay.android.server;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * {@link AirPlayServer#isAfterStandby(long, long, long)} is what decides whether the mDNS
 * advertiser is thrown away after the set wakes up. It rests on one property of the two Android
 * clocks - uptime stands still in standby and elapsed time does not - so the numbers here are the
 * ones read off the TV this receiver runs on with dumpsys alarm and dumpsys power on 3 December.
 */
public class AirPlayServerStandbyTest {

    /** nowELAPSED at 22:50:32, and uptime at the same moment by PowerManager's own reckoning. */
    private static final long TV_ELAPSED_MS = 444_648_335L;
    private static final long TV_UPTIME_MS = 117_421_017L;

    /**
     * The standby the set went into at 22:33:19 and left at 22:34:34: elapsed time moved on by
     * 74,441ms in there, uptime by 12,450ms (mLastSleepTime to mLastWakeTime).
     */
    private static final long STANDBY_ELAPSED_MS = 74_441L;
    private static final long STANDBY_UPTIME_MS = 12_450L;

    private static long advertiserStartedAt() {
        return AirPlayServer.standbyTimeMs(TV_ELAPSED_MS, TV_UPTIME_MS);
    }

    @Test
    public void aSetThatHasBeenAwakeSinceTheAdvertiserStartedIsNotAfterStandby() {
        assertFalse(AirPlayServer.isAfterStandby(advertiserStartedAt(),
                TV_ELAPSED_MS, TV_UPTIME_MS));
    }

    @Test
    public void hoursSpentAwakeSinceThenAreNotStandby() {
        long threeHours = 3 * 60 * 60 * 1000L;

        assertFalse(AirPlayServer.isAfterStandby(advertiserStartedAt(),
                TV_ELAPSED_MS + threeHours, TV_UPTIME_MS + threeHours));
    }

    @Test
    public void uptimeStandingStillWhileElapsedTimeKeepsGoingIsStandby() {
        assertTrue(AirPlayServer.isAfterStandby(advertiserStartedAt(),
                TV_ELAPSED_MS + STANDBY_ELAPSED_MS, TV_UPTIME_MS + STANDBY_UPTIME_MS));
    }

    @Test
    public void aLongStandbyIsSeenHoweverLongTheSetStayedUpBeforeIt() {
        long nineHoursAwake = 9 * 60 * 60 * 1000L;

        assertTrue(AirPlayServer.isAfterStandby(advertiserStartedAt(),
                TV_ELAPSED_MS + nineHoursAwake + STANDBY_ELAPSED_MS,
                TV_UPTIME_MS + nineHoursAwake + STANDBY_UPTIME_MS));
    }

    @Test
    public void aPauseShorterThanFiveSecondsIsNotCounted() {
        assertFalse(AirPlayServer.isAfterStandby(advertiserStartedAt(),
                TV_ELAPSED_MS + 5_999L, TV_UPTIME_MS + 1_000L));
        assertTrue(AirPlayServer.isAfterStandby(advertiserStartedAt(),
                TV_ELAPSED_MS + 6_000L, TV_UPTIME_MS + 1_000L));
    }
}
