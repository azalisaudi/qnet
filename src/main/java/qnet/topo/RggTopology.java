package qnet.topo;

import org.jgrapht.Graph;
import org.jgrapht.graph.SimpleGraph;
import qnet.model.Node;
import qnet.model.QEdge;

import java.util.Random;

public class RggTopology implements TopologyFactory {
    private final int n;
    private final double r;
    private final long seed;

    public RggTopology(int n, double r, long seed) { this.n = n; this.r = r; this.seed = seed; }

    @Override
    public Graph<Node, QEdge> build() {
        Graph<Node, QEdge> g = new SimpleGraph<>(QEdge.class);
        Random rnd = new Random(seed);
        Node[] nodes = new Node[n];

        for (int i=0;i<n;i++) {
            nodes[i] = new Node(i, rnd.nextDouble(), rnd.nextDouble());
            g.addVertex(nodes[i]);
        }

        double r2 = r*r;
        for (int i=0;i<n;i++) for (int j=i+1;j<n;j++) {
            double dx = nodes[i].x() - nodes[j].x();
            double dy = nodes[i].y() - nodes[j].y();
            if (dx*dx + dy*dy <= r2) g.addEdge(nodes[i], nodes[j], new QEdge());
        }
        return g;
    }
}
