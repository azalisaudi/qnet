package qnet.topo;

import org.jgrapht.Graph;
import org.jgrapht.graph.SimpleGraph;
import qnet.model.Node;
import qnet.model.QEdge;

import java.util.Random;

public class ErTopology implements TopologyFactory {
    private final int n;
    private final double p;
    private final long seed;

    public ErTopology(int n, double p, long seed) { this.n = n; this.p = p; this.seed = seed; }

    @Override
    public Graph<Node, QEdge> build() {
        Graph<Node, QEdge> g = new SimpleGraph<>(QEdge.class);
        Random rnd = new Random(seed);
        Node[] nodes = new Node[n];
        for (int i=0;i<n;i++) {
            nodes[i] = new Node(i, rnd.nextDouble(), rnd.nextDouble());
            g.addVertex(nodes[i]);
        }
        for (int i=0;i<n;i++) for (int j=i+1;j<n;j++) {
            if (rnd.nextDouble() < p) g.addEdge(nodes[i], nodes[j], new QEdge());
        }
        return g;
    }
}
