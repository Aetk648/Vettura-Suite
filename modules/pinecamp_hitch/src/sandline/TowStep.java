package sandline;

/** A single normal, unpowered vehicle step for an attached, empty trailer. */
public interface TowStep {
    void postline$advance();
    void postline$drawbar(double dx,double dz);
}
