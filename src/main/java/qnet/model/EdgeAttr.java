package qnet.model;

import java.util.ArrayList;
import java.util.List;

public class EdgeAttr {
    public int capacity = 0;
    public double fidelity = 0.0;

    /** Which paths traverse this edge (same order as flowOnEdge). */
    public final List<PathUse> uses = new ArrayList<>();

    /** Allocated flow per use (aligned with uses). */
    public final List<Integer> flowOnEdge = new ArrayList<>();

    /** Utilization percent (0-100). */
    public double trafficPct = 0.0;

    public void clearRoutingState() {
        uses.clear();
        flowOnEdge.clear();
        trafficPct = 0.0;
    }

    public int getCapacity() {
        return capacity;
    }

    public double getFidelity() {
        return fidelity;
    }

    public double getTrafficPct() {
        return trafficPct;
    }
    
    /** Routing weight derived from fidelity */
    public double getWeight() {
        if (fidelity <= 0.0)
            return 0.0; //Double.POSITIVE_INFINITY;

        return -Math.log(fidelity);
    }    
}
