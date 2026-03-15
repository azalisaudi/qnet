package qnet.topo;

import org.jgrapht.Graph;
import qnet.model.Node;
import qnet.model.QEdge;

public interface TopologyFactory {
    Graph<Node, QEdge> build();
}
