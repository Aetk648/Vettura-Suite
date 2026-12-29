package roadwear;

import java.util.Arrays;

/** Server simulation. All durations are 20 Hz simulation ticks, not wall-clock time.
 * Persist the in-progress ramps as well as the visible finish. Nothing in this class
 * mutates Vettura's paint, health, physics, material selection or native wear field. */
public final class Finish {
    public static final int HEAVY = 12 * 3600 * 20;
    public static final int BLOOM = 45 * 20;
    public static final int CLEAN = 60 * 20;
    public static final int CHANNELS = 9; // body followed by the eight compass zones
    public static final int UNIT = 65535;
    private static final int VERSION = 1;
    private static final int LENGTH = 4 + CHANNELS * 3;
    private int used, debt, remaining;
    private final int[] shown = new int[CHANNELS];
    private final int[] requested = new int[CHANNELS];
    private final int[] ramp = new int[CHANNELS];

    public int drivingTicks() { return used; }
    public int washingTicks() { return remaining; }
    public int stain(int channel) { return shown[channel]; }
    public static int deficit(float health) {
        return Float.isFinite(health) ? Math.round((1f - Math.clamp(health,0f,1f))*UNIT) : 0;
    }
    private static int portion(int value,int dt,int left) {
        if(dt >= left) return value;
        return (int)(((long)value*dt + (value < 0 ? -left/2 : left/2))/left);
    }
    /** A complete service also cleans a vehicle whose mechanical health was already full. */
    public void service() {
        if (used > debt) {
            debt = used;
            remaining = CLEAN;
        }
    }
    /** Fraction of outstanding mechanical damage removed since last sample. */
    float repairFraction(int[] losses) {
        int before=0, fixed=0;
        for(int i=0;i<CHANNELS;i++){
            before+=requested[i];
            fixed+=Math.max(0,requested[i]-losses[i]);
        }
        return before>0?fixed/(float)before:0;
    }
    public boolean step(int dt, boolean driven, int[] losses) {
        if (dt <= 0) return false;
        int previous = 0, repaired = 0;
        boolean changed = false;
        for (int i=0;i<CHANNELS;i++) {
            int target = Math.clamp(losses[i],0,UNIT);
            previous += requested[i];
            repaired += Math.max(0,requested[i]-target);
            if (requested[i] != target) {
                changed = true;
                int duration = target > shown[i] ? BLOOM : CLEAN;
                // A second impact one tick before the first ramp ends must not
                // inherit that tick as its entire transition. Always start at
                // the currently visible value, even on a change of direction.
                ramp[i] = target == shown[i] ? 0 : duration;
                requested[i] = target;
            }
            if (ramp[i] > 0) {
                shown[i] += portion(target-shown[i],dt,ramp[i]);
                ramp[i] = Math.max(0,ramp[i]-dt);
                changed = true;
            }
        }
        if (repaired > 0 && used > debt) {
            // A partial repair removes the corresponding share. The last repair
            // clears all old mileage stains, including a pending partial wash.
            debt += portion(used-debt,repaired,previous);
            remaining = debt==0 ? 0 : CLEAN;
            changed = true;
        }
        if (remaining > 0) {
            int remove = portion(debt,dt,remaining);
            used -= remove;
            debt -= remove;
            remaining = Math.max(0,remaining-dt);
            changed = true;
        }
        if (driven && used < HEAVY) {
            used = (int)Math.min(HEAVY,(long)used+dt);
            changed = true;
        }
        return changed;
    }
    public boolean clear() {
        if (used>0 || remaining>0) return false;
        for(int i=0;i<CHANNELS;i++) if (shown[i]!=0 || requested[i]!=0 || ramp[i]!=0) return false;
        return true;
    }
    /** Exact simulation state for world saves. Unknown versions and damaged records
     * never become an instant full-strength layer. */
    public int[] save() {
        int[] a=new int[LENGTH];
        a[0]=VERSION; a[1]=used; a[2]=debt; a[3]=remaining;
        System.arraycopy(shown,0,a,4,CHANNELS);
        System.arraycopy(requested,0,a,4+CHANNELS,CHANNELS);
        System.arraycopy(ramp,0,a,4+2*CHANNELS,CHANNELS);
        return a;
    }
    public static Finish restore(int[] a) {
        Finish f=new Finish();
        if (a==null || a.length!=LENGTH || a[0]!=VERSION) return f;
        f.used=Math.clamp(a[1],0,HEAVY);
        f.remaining=Math.clamp(a[3],0,CLEAN);
        f.debt=f.remaining==0 ? 0 : Math.clamp(a[2],0,f.used);
        for(int i=0;i<CHANNELS;i++) {
            f.shown[i]=Math.clamp(a[4+i],0,UNIT);
            f.requested[i]=Math.clamp(a[4+CHANNELS+i],0,UNIT);
            f.ramp[i]=Math.clamp(a[4+2*CHANNELS+i],0,CLEAN);
            if (f.ramp[i]==0 && f.shown[i]!=f.requested[i]) f.ramp[i]=CLEAN;
        }
        return f;
    }
    public boolean changing() {
        if (remaining>0) return true;
        for (int v:ramp) if (v>0) return true;
        return false;
    }
    public int[] view() {
        int[] a=Arrays.copyOf(shown,CHANNELS+1);
        a[CHANNELS]=(int)(((long)used*UNIT+HEAVY/2)/HEAVY);
        return a;
    }
}
