package qnet.topo;

import org.jgrapht.Graph;
import org.jgrapht.graph.SimpleGraph;
import qnet.model.Node;
import qnet.model.QEdge;

import java.util.*;

public class BaTopology implements TopologyFactory {
    private final int n, m0, m;
    private final long seed;

    public BaTopology(int n, int m0, int m, long seed) {
        this.n=n; this.m0=m0; this.m=m; this.seed=seed;
        if (m0 < m) throw new IllegalArgumentException("m0 must be >= m");
        if (m0 < 2) throw new IllegalArgumentException("m0 must be >= 2");
    }

    @Override
    public Graph<Node, QEdge> build() {
        Graph<Node, QEdge> g = new SimpleGraph<>(QEdge.class);
        Random rnd = new Random(seed);

        List<Node> nodes = new ArrayList<>();
        for (int i=0;i<n;i++) {
            Node v = new Node(i, rnd.nextDouble(), rnd.nextDouble());
            nodes.add(v);
            g.addVertex(v);
        }

        // initial complete graph on m0 vertices
        for (int i=0;i<m0;i++) for (int j=i+1;j<m0;j++) g.addEdge(nodes.get(i), nodes.get(j), new QEdge());

        // preferential attachment via degree-proportional bag
        List<Node> degreeBag = new ArrayList<>();
        for (int i=0;i<m0;i++) {
            int deg = g.degreeOf(nodes.get(i));
            for (int k=0;k<Math.max(deg,1);k++) degreeBag.add(nodes.get(i));
        }

        for (int i=m0;i<n;i++) {
            Node newNode = nodes.get(i);
            Set<Node> targets = new HashSet<>();
            while (targets.size() < m) {
                Node pick = degreeBag.get(rnd.nextInt(degreeBag.size()));
                if (pick != newNode) targets.add(pick);
            }
            for (Node t : targets) g.addEdge(newNode, t, new QEdge());

            for (int k=0;k<m;k++) degreeBag.add(newNode);
            for (Node t : targets) degreeBag.add(t);
        }
        return g;
    }
}
