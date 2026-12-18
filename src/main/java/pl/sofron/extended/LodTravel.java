package pl.sofron.extended;

/** Detect actual displacement, including boosted flight and spectator travel. */
public final class LodTravel {
    private double lastX, lastZ;
    private boolean initialized;
    private long until, lastTime;

    public void reset() {
        initialized = false;
        until = 0;
    }

    public boolean moving(double x, double z, long now) {
        // Accumulate short render frames so the threshold is independent of FPS.
        if (initialized && now-lastTime < 50_000_000L)
            return until != 0 && until-now > 0;
        double dx = x-lastX, dz = z-lastZ;
        if (initialized) {
            double elapsed = (now-lastTime)*1e-9;
            if (elapsed > 0 && elapsed < 1 && dx*dx + dz*dz >= 144*elapsed*elapsed)
                until = now + 400_000_000L;
        }
        lastX=x;
        lastZ=z;
        lastTime=now;
        initialized=true;
        return until != 0 && until-now > 0;
    }
}
