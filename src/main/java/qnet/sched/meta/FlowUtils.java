package qnet.sched.meta;

import org.jgrapht.Graph;
import qnet.config.Params;
import qnet.model.*;

import java.util.*;

/**
 * Shared utilities for GA/SI/GA-SI schedulers:
 * - flatten paths
 * - edge<->path incidence
 * - random feasible initialization
 * - repair to satisfy edge capacities
 * - fast objective (throughput + lambda*minThroughput)
 */
public class FlowUtils {

    public record Flattened(
            List<PathInfo> paths,
            Map<PathKey, Integer> indexOf,
            List<List<Integer>> pathEdges,                 // per path: list of edge indices
            List<int[]> edgeToPathIndices,                 // per edge: list of path indices
            List<QEdge> edges,
            int[] edgeCap,
            int[] pathLen,
            int[] pathReqIdx,
            int[] reqWeight,
            int[] reqShortestLen,
            double[] pathProb
    ) {}

    public static Flattened build(Graph<Node, QEdge> g, List<Request> requests, List<List<PathInfo>> allPaths, Params p) {

        // Flatten paths
        List<PathInfo> flat = new ArrayList<>();
        Map<PathKey, Integer> indexOf = new HashMap<>();
        for (List<PathInfo> lst : allPaths) {
            for (PathInfo pi : lst) {
                int idx = flat.size();
                flat.add(pi);
                indexOf.put(new PathKey(pi.requestId(), pi.pathId()), idx);
            }
        }

        List<QEdge> edges = new ArrayList<>(g.edgeSet());
        int[] edgeCap = new int[edges.size()];
        for (int ii=0; ii<edges.size(); ii++) edgeCap[ii] = edges.get(ii).attr.capacity;
        Map<QEdge, Integer> edgeIndex = new HashMap<>();
        for (int i=0;i<edges.size();i++) edgeIndex.put(edges.get(i), i);

        // path -> edges (as indices)
        List<List<Integer>> pathEdges = new ArrayList<>();
        for (PathInfo pi : flat) {
            List<Integer> eidx = new ArrayList<>();
            List<Node> nodes = pi.nodes();
            for (int i=0;i<nodes.size()-1;i++) {
                QEdge e = g.getEdge(nodes.get(i), nodes.get(i+1));
                if (e == null) e = g.getEdge(nodes.get(i+1), nodes.get(i));
                if (e != null) eidx.add(edgeIndex.get(e));
            }
            pathEdges.add(eidx);
        }

        // edge -> unique path indices
        List<List<Integer>> edgeToPathsTmp = new ArrayList<>();
        for (int i=0;i<edges.size();i++) edgeToPathsTmp.add(new ArrayList<>());

        for (int e=0;e<edges.size();e++) {
            QEdge edge = edges.get(e);
            Set<Integer> unique = new HashSet<>();
            for (PathUse u : edge.attr.uses) {
                Integer idx = indexOf.get(new PathKey(u.requestId(), u.pathId()));
                if (idx != null) unique.add(idx);
            }
            edgeToPathsTmp.get(e).addAll(unique);
        }

        List<int[]> edgeToPathIndices = new ArrayList<>();
        for (int e=0;e<edges.size();e++) {
            List<Integer> lst = edgeToPathsTmp.get(e);
            int[] arr = new int[lst.size()];
            for (int i=0;i<lst.size();i++) arr[i] = lst.get(i);
            edgeToPathIndices.add(arr);
        }

        // fast objective precompute
        int nPaths = flat.size();
        int nReq = requests.size();
        int[] pathLen = new int[nPaths];
        int[] pathReqIdx = new int[nPaths];
        double[] pathProb = new double[nPaths];

        for (int k=0;k<nPaths;k++) {
            pathLen[k] = flat.get(k).length();
            pathReqIdx[k] = flat.get(k).requestId() - 1;
            pathProb[k] = Math.pow(p.pIn, Math.max(pathLen[k]-1, 0));
        }

        // Shortest path length per request (unweighted) for normalized path-length term
        int[] reqShortestLen = new int[nReq];
        var ug = new org.jgrapht.graph.AsUnweightedGraph<>(g);
        var dij = new org.jgrapht.alg.shortestpath.DijkstraShortestPath<>(ug);
        for (int ireq=0; ireq<nReq; ireq++) {
            var sp = dij.getPath(requests.get(ireq).src(), requests.get(ireq).dst());
            reqShortestLen[ireq] = (sp == null) ? 0 : sp.getLength();
        }

        int[] reqWeight = new int[nReq];
        for (int i=0;i<nReq;i++) reqWeight[i] = requests.get(i).weight();

        return new Flattened(flat, indexOf, pathEdges, edgeToPathIndices, edges, edgeCap, pathLen, pathReqIdx, reqWeight, reqShortestLen, pathProb);
    }

    /**
     * Composite fitness (journal-style):
 *   score = wF*F + wU*(Uavg - gamma*Uvar) + wJ*(mix*Jreq + (1-mix)*Jpath)
 *         + lambda*MinThroughput - eta*(avgNormPathLen - 1)
 *
 * Computed fast from incidence (no MetricsCalculator call).
 * Uses saturating normalizations: x/(x+1) for throughput terms to keep scales comparable.
 */
    public static double fitness(int[] flow, Flattened f, Params p) {
    int nReq = f.reqWeight.length;

    // Per-request throughput + per-request flow and length
    double[] reqThroughput = new double[nReq];
    int[] reqFlowSum = new int[nReq];
    double[] reqFlowLenSum = new double[nReq];

    // Jain over paths uses path flows
    double sumPath = 0.0;
    double sumSqPath = 0.0;

    for (int k=0;k<flow.length;k++) {
        int x = flow[k];
        if (x <= 0) continue;

        int r = f.pathReqIdx[k];
        reqThroughput[r] += x * f.pathProb[k];
        reqFlowSum[r] += x;
        reqFlowLenSum[r] += x * f.pathLen[k];

        sumPath += x;
        sumSqPath += (double)x * x;
    }

    // Weighted throughput & weighted min throughput
    double weightedSum = 0.0;
    double weightedMin = Double.POSITIVE_INFINITY;
    for (int i=0;i<nReq;i++) {
        double wv = f.reqWeight[i] * reqThroughput[i];
        weightedSum += wv;
        if (wv < weightedMin) weightedMin = wv;
    }
    if (Double.isInfinite(weightedMin)) weightedMin = 0.0;

    // Saturating normalization
    double F = weightedSum / (weightedSum + 1.0);
    double MinT = weightedMin / (weightedMin + 1.0);

    // Utilization mean/variance (on used edges only)
    int usedEdges = 0;
    double mean = 0.0;
    double m2 = 0.0;

    for (int e=0; e<f.edges.size(); e++) {
        int cap = f.edgeCap[e];
        if (cap <= 0) continue;

        int load = 0;
        int[] paths = f.edgeToPathIndices.get(e);
        for (int idx : paths) load += flow[idx];

        if (load <= 0) continue;

        double util = Math.min(1.0, load / (double)cap);

        usedEdges++;
        double delta = util - mean;
        mean += delta / usedEdges;
        m2 += delta * (util - mean);
    }

    double Uavg = (usedEdges == 0) ? 0.0 : mean;
    double Uvar = (usedEdges <= 1) ? 0.0 : (m2 / usedEdges); // population variance
    double Uscore = clamp01(Uavg - p.gammaUtilVar * Uvar);

    // Jain fairness over requests (throughput-based)
    double sumReq = 0.0, sumSqReq = 0.0;
    for (int i=0;i<nReq;i++) {
        double v = Math.max(0.0, reqThroughput[i]);
        sumReq += v;
        sumSqReq += v*v;
    }
    double Jreq = (sumSqReq == 0.0) ? 0.0 : (sumReq*sumReq) / (nReq * sumSqReq);
    double Jpath = (sumSqPath == 0.0) ? 0.0 : (sumPath*sumPath) / (flow.length * sumSqPath);
    double Jmix = p.jainReqMix * Jreq + (1.0 - p.jainReqMix) * Jpath;

    // Average normalized path length penalty (requests with positive flow & known shortest path)
    int countNorm = 0;
    double normSum = 0.0;
    for (int i=0;i<nReq;i++) {
        int sp = f.reqShortestLen[i];
        int rf = reqFlowSum[i];
        if (sp <= 0 || rf <= 0) continue;

        double avgLen = reqFlowLenSum[i] / rf;
        normSum += (avgLen / sp);
        countNorm++;
    }
    double avgNorm = (countNorm == 0) ? 1.0 : (normSum / countNorm);
    double pathPenalty = Math.max(0.0, avgNorm - 1.0);

    return p.wF * F
            + p.wU * Uscore
            + p.wJ * Jmix
            + p.lambdaMinThroughput * MinT
            - p.etaPathLen * pathPenalty;
}

    private static double clamp01(double x) { return x < 0 ? 0 : (x > 1 ? 1 : x); }

	public static void repairToFeasible(int[] flow, Flattened f, Graph<Node, QEdge> g) {

        // For each edge, reduce overflow
        for (int e=0; e<f.edges.size(); e++) {
            QEdge edge = f.edges.get(e);
            int cap = edge.attr.capacity;
            int[] paths = f.edgeToPathIndices.get(e);

            int sum = 0;
            for (int idx : paths) sum += flow[idx];
            if (sum <= cap) continue;

            int overflow = sum - cap;

            // Sort involved paths by length descending (longest reduce first)
            Integer[] order = new Integer[paths.length];
            for (int i=0;i<paths.length;i++) order[i] = paths[i];
            Arrays.sort(order, (a,b) -> Integer.compare(f.pathLen[b], f.pathLen[a]));

            int oi = 0;
            while (overflow > 0 && oi < order.length) {
                int k = order[oi];
                if (flow[k] > 0) {
                    int dec = Math.min(flow[k], overflow);
                    flow[k] -= dec;
                    overflow -= dec;
                } else {
                    oi++;
                }
                if (oi >= order.length && overflow > 0) {
                    // nothing left to reduce (shouldn't happen), break
                    break;
                }
            }
        }
    }

    /** Build a random feasible individual by greedy filling with residual capacities. */
    public static int[] randomFeasible(Flattened f, Graph<Node, QEdge> g, Random rnd) {
        int nPaths = f.paths.size();
        int[] flow = new int[nPaths];

        int m = f.edges.size();
        int[] residual = new int[m];
        for (int e=0;e<m;e++) residual[e] = f.edges.get(e).attr.capacity;

        // random order of paths
        Integer[] order = new Integer[nPaths];
        for (int i=0;i<nPaths;i++) order[i]=i;
        Collections.shuffle(Arrays.asList(order), rnd);

        for (int k : order) {
            List<Integer> edges = f.pathEdges.get(k);
            if (edges.isEmpty()) continue;
            int bound = Integer.MAX_VALUE;
            for (int e : edges) bound = Math.min(bound, residual[e]);
            if (bound <= 0) continue;

            // sample a value biased toward medium utilization
            int x = rnd.nextInt(bound + 1); // 0..bound
            flow[k] = x;
            for (int e : edges) residual[e] -= x;
        }

        // final repair as a safeguard
        repairToFeasible(flow, f, g);
        return flow;
    }

    
	/**
	 * Bottleneck capacity along a flattened path (min edge capacity on that path).
	 */
	public static int pathBottleneckCap(Flattened f, int pathIndex) {
		List<Integer> eidx = f.pathEdges().get(pathIndex);
		if (eidx == null || eidx.isEmpty()) return 0;
		int b = Integer.MAX_VALUE;
		for (int ei : eidx) {
			int cap = f.edgeCap()[ei];
			if (cap < b) b = cap;
		}
		return (b == Integer.MAX_VALUE) ? 0 : b;
	}

	public static Map<PathKey, Integer> toFlowMap(int[] flow, Flattened f) {
        Map<PathKey, Integer> map = new HashMap<>();
        for (int i=0;i<f.paths.size();i++) {
            PathInfo pi = f.paths.get(i);
            map.put(new PathKey(pi.requestId(), pi.pathId()), flow[i]);
        }
        return map;
    }

    public static void writeEdgeFlowsFromPathFlows(Graph<Node, QEdge> g, Map<PathKey, Integer> flowOnPath) {
        for (QEdge e : g.edgeSet()) {
            e.attr.flowOnEdge.clear();
            for (PathUse u : e.attr.uses) {
                int f = flowOnPath.getOrDefault(new PathKey(u.requestId(), u.pathId()), 0);
                e.attr.flowOnEdge.add(f);
            }
        }
    }
}
