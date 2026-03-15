package qnet.model;

public class QEdge {
    public final EdgeAttr attr = new EdgeAttr();

    @Override
    public String toString() {
        return "e";
    }

    public int getCapacity() {
        return attr.capacity;
    }

    public double getFidelity() {
        return attr.fidelity;
    }

    public double getWeight() {
        return attr.getWeight();
    }
    
    public double getTrafficPct() {
        return attr.trafficPct;
    }

    public void clearRoutingState() {
        attr.clearRoutingState();
    }
}
