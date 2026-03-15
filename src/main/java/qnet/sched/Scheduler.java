package qnet.sched;

import org.jgrapht.Graph;
import qnet.config.Params;
import qnet.model.*;

import java.util.List;

public interface Scheduler {
    AllocationResult allocate(Graph<Node, QEdge> g, List<Request> requests, List<List<PathInfo>> allPaths, Params p, int fMin, int minCapacity);
    String name();
}
