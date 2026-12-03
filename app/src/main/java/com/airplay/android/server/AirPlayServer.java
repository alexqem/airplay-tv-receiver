package com.airplay.android.server;

import android.os.SystemClock;
import android.util.Log;

import com.airplay.android.VideoCallbackInterface;
import com.github.serezhka.jap2lib.AirPlayBonjour;

public class AirPlayServer {
    private static final String TAG = "AirPlayServer";

    /**
     * A pause shorter than this does not count as standby. While the set is awake the two clocks
     * in {@link #standbyTimeMs(long, long)} tick together, so this is clear of any noise and still
     * catches a standby of a few seconds.
     */
    private static final long STANDBY_THRESHOLD_MS = 5_000L;

    /** Guarded by the service's lifecycle thread: replaced by {@link #restartAdvertising()}. */
    private AirPlayBonjour airPlayBonjour;
    private final RtspControlServer controlServer;
    private final String serverName;
    /** Kept for {@link #restartAdvertising()}, which builds a new advertiser. */
    private final String deviceId;
    private final int airPlayPort;
    private final int airTunesPort;
    /** {@link #standbyTimeMs(long, long)} as read when the advertiser was last created. */
    private volatile long standbyAtAdvertiseMs;

    public AirPlayServer(String serverName, String deviceId, int airPlayPort, int airTunesPort,
                         VideoCallbackInterface callback) {
        this.serverName = serverName;
        this.deviceId = deviceId;
        this.airPlayPort = airPlayPort;
        this.airTunesPort = airTunesPort;
        this.airPlayBonjour = new AirPlayBonjour(serverName, deviceId);
        this.controlServer = new RtspControlServer(airPlayPort, airTunesPort, callback);
    }

    public void start() throws Exception {
        // Bind the RTSP port before advertising over mDNS so senders never hit ECONNREFUSED
        // if they connect as soon as the Bonjour record lands.
        Log.i(TAG, "Starting RTSP control server on port " + airTunesPort + "...");
        controlServer.start();
        try {
            Log.i(TAG, "Starting AirPlay Bonjour...");
            airPlayBonjour.start(airPlayPort, airTunesPort);
            standbyAtAdvertiseMs = standbyTimeMs();
        } catch (Exception e) {
            controlServer.stop();
            throw e;
        }
    }

    public java.net.InetAddress getBoundAddress() {
        AirPlayBonjour bonjour = airPlayBonjour;
        return bonjour != null ? bonjour.getBoundAddress() : null;
    }

    public void reannounce() {
        airPlayBonjour.reannounce();
    }

    /**
     * True once the set has been in standby since the advertiser was created, in which case the
     * advertiser has to be replaced rather than re-announced through.
     */
    public boolean sleptSinceAdvertisingStarted() {
        return isAfterStandby(standbyAtAdvertiseMs,
                SystemClock.elapsedRealtime(), SystemClock.uptimeMillis());
    }

    /**
     * Replaces the mDNS advertiser with a fresh one. The RTSP listener is left alone, so a sender
     * that is connected, or connecting at this very moment, is not cut off.
     *
     * <p>JmDNS does not come through standby intact. Measured on the TV this runs on: after a
     * night switched off, unregistering a service sat out its whole cancel timeout for each of the
     * two services, and did so four times in a row, while the same call on an instance created
     * moments earlier returns at once. An advertiser in that state cannot be trusted to announce
     * or to answer, so it is thrown away instead of being re-announced through.
     *
     * <p>Throws if the fresh one could not be started; the server is then without an advertiser
     * and the caller has to deal with it.
     */
    public void restartAdvertising() throws Exception {
        AirPlayBonjour previous = airPlayBonjour;
        if (previous != null) {
            previous.stop();
        }
        AirPlayBonjour fresh = new AirPlayBonjour(serverName, deviceId);
        airPlayBonjour = fresh;
        fresh.start(airPlayPort, airTunesPort);
        standbyAtAdvertiseMs = standbyTimeMs();
    }

    public void stop() {
        Log.i(TAG, "Stopping AirPlay server...");
        try { airPlayBonjour.stop(); } catch (Exception e) { Log.w(TAG, "Error stopping bonjour", e); }
        controlServer.stop();
    }

    /**
     * elapsedRealtime() minus uptimeMillis(). Uptime stands still while the set is in standby and
     * elapsed time keeps going, so the gap between the two is how long it has slept, give or take
     * clock drift.
     */
    static long standbyTimeMs(long elapsedRealtimeMs, long uptimeMillis) {
        return elapsedRealtimeMs - uptimeMillis;
    }

    /**
     * @param baselineGapMs {@link #standbyTimeMs(long, long)} when the advertiser was created
     * @return whether the set has slept at least {@link #STANDBY_THRESHOLD_MS} since then
     */
    static boolean isAfterStandby(long baselineGapMs, long elapsedRealtimeMs, long uptimeMillis) {
        return standbyTimeMs(elapsedRealtimeMs, uptimeMillis) - baselineGapMs >= STANDBY_THRESHOLD_MS;
    }

    private static long standbyTimeMs() {
        return standbyTimeMs(SystemClock.elapsedRealtime(), SystemClock.uptimeMillis());
    }
}
