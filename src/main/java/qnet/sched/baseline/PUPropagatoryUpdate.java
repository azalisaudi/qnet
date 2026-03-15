package qnet.sched.baseline;

import org.jgrapht.Graph;
import qnet.config.Params;
import qnet.model.*;
import qnet.sched.Scheduler;

import java.util.*;

/**
 * Port of Python Step3_Capacity_Allocation_PU.
 * Note: For clarity, this implementation follows the original logic closely and favors correctness over micro-optimizations.
 */
public class PUPropagatoryUpdate implements Scheduler {

    @Override public String name() { return "PU"; }

    @Override
    public AllocationResult allocate(Graph<Node, QEdge> g, List<Request> requests,
                                     List<List<PathInfo>> allPaths, Params p, int fMin, int minCapacity) {

        int numRequest = requests.size();

        // Initialize max_flow_on_path[ii][jj][edgeOrder] = minCapacity
        List<List<int[]>> maxFlow = new ArrayList<>();
        for (int i=0;i<allPaths.size();i++) {
            List<int[]> perReq = new ArrayList<>();
            for (int j=0;j<allPaths.get(i).size();j++) {
                int len = allPaths.get(i).get(j).length();
                int[] vec = new int[Math.max(len,0)];
                Arrays.fill(vec, minCapacity);
                perReq.add(vec);
            }
            maxFlow.add(perReq);
        }

        int countNoImprove = 0;
        int headCount = 0;

        // Initialize edge flow lists
        for (QEdge e : g.edgeSet()) {
            e.attr.flowOnEdge.clear();
            for (int i=0;i<e.attr.uses.size();i++) e.attr.flowOnEdge.add(0);
        }

        List<QEdge> edges = new ArrayList<>(g.edgeSet());
        if (edges.isEmpty()) return new AllocationResult(new HashMap<>());

        int maxIter = Math.max(p.puMaxIterations, edges.size());
        while (countNoImprove < edges.size() && headCount < maxIter) {
            QEdge edge = edges.get(headCount % edges.size());
            headCount++;

            int edgeCap = edge.attr.capacity;
            List<PathUse> edgeReq = new ArrayList<>(edge.attr.uses);

            if (edgeReq.isEmpty()) { countNoImprove++; continue; }

            // Restrict number of paths on edge (same as PS)
            if (edgeReq.size() > p.maxNumPath) {
                int numCancel = edgeReq.size() - p.maxNumPath;
                int cancelCount = 0;
                Set<Integer> singularRequest = new HashSet<>();
                while (cancelCount < numCancel) {
                    boolean breakFlag = false;
                    int maxLen = Integer.MIN_VALUE;
                    for (PathUse u : edgeReq) if (!singularRequest.contains(u.requestId())) maxLen = Math.max(maxLen, u.pathLength());
                    for (int c=0;c<edgeReq.size();c++) {
                        PathUse u = edgeReq.get(c);
                        if (singularRequest.contains(u.requestId())) continue;
                        if (u.pathLength() == maxLen) {
                            long countReq = 0;
                            for (PathUse uu : edgeReq) if (uu.requestId()==u.requestId()) countReq++;
                            if (countReq > 1) {
                                edgeReq.remove(c);
                                cancelCount++;
                                breakFlag = true;
                            } else {
                                singularRequest.add(u.requestId());
                            }
                        }
                        if (breakFlag) break;
                    }
                    if (!breakFlag) break;
                }
            }

            // Edge-specific sums
            int totalMaxFlow = 0;
            int[] requestMaxFlow = new int[numRequest];
            int[] pathCount = new int[numRequest];
            int[][] maxFlowEdgeSpecific = new int[numRequest][];
            for (int n=0;n<numRequest;n++) maxFlowEdgeSpecific[n] = new int[Math.max(allPaths.get(n).size(),0)];

            for (PathUse u : edgeReq) {
                int rIdx = u.requestId() - 1;
                int pIdx = u.pathId() - 1;
                int order = u.orderInPath();
                int mf = maxFlow.get(rIdx).get(pIdx)[order];
                totalMaxFlow += mf;
                requestMaxFlow[rIdx] += mf;
                pathCount[rIdx] += 1;
                maxFlowEdgeSpecific[rIdx][pIdx] = mf;
            }

            int totalCancellation = Math.max(totalMaxFlow - edgeCap, 0);

            // Stage 1: cancellation on request
            int[] maxCancelReq = new int[numRequest];
            double[] weightReq = new double[numRequest];
            for (int n=0;n<numRequest;n++) {
                maxCancelReq[n] = requestMaxFlow[n] - fMin * pathCount[n];
                if (maxCancelReq[n] < 0) maxCancelReq[n] = 0;
                weightReq[n] = (requests.get(n).weight() == 0) ? 0.0 : 1.0 / requests.get(n).weight();
                if (pathCount[n] == 0) weightReq[n] = 0.0;
            }

            int[] cancelOnReq = weightedAdaptiveCancellation(totalCancellation, maxCancelReq, weightReq);

            // Stage 2: cancellation on path
            int[][] cancelOnPath = new int[numRequest][];
            for (int n=0;n<numRequest;n++) {
                cancelOnPath[n] = new int[Math.max(allPaths.get(n).size(),0)];
                int[] maxCancelPath = new int[cancelOnPath[n].length];
                double[] weightPath = new double[cancelOnPath[n].length];
                for (int j=0;j<cancelOnPath[n].length;j++) {
                    int mf = maxFlowEdgeSpecific[n][j];
                    int maxc = mf - fMin;
                    if (maxc < 0) maxc = 0;
                    maxCancelPath[j] = maxc;

                    int pathLen = allPaths.get(n).isEmpty() ? 1 : allPaths.get(n).get(j).length();
                    weightPath[j] = Math.pow(pathLen, -p.alpha);
                    if (mf == 0) weightPath[j] = 0.0;
                }
                cancelOnPath[n] = weightedAdaptiveCancellation(cancelOnReq[n], maxCancelPath, weightPath);
            }

            // Stage 3: deduct and propagate
            List<Integer> flowOnEdgeRaw = new ArrayList<>();
            boolean improved = false;

            for (PathUse u : edgeReq) {
                int rIdx = u.requestId() - 1;
                int pIdx = u.pathId() - 1;
                int order = u.orderInPath();

                int mf = maxFlow.get(rIdx).get(pIdx)[order];
                int newFlow = mf - cancelOnPath[rIdx][pIdx];
                if (newFlow < 0) newFlow = 0;

                flowOnEdgeRaw.add(newFlow);

                if (newFlow != mf) {
                    improved = true;
                    maxFlow.get(rIdx).get(pIdx)[order] = newFlow;
                    // propagate along path: all edges min with newFlow
                    int[] vec = maxFlow.get(rIdx).get(pIdx);
                    for (int ii=0; ii<vec.length; ii++) vec[ii] = Math.min(vec[ii], newFlow);
                }
            }

            // Map flowOnEdgeRaw (edgeReq) back to edge.attr.flowOnEdge aligned with edge.attr.uses
            List<Integer> aligned = new ArrayList<>();
            for (PathUse uOrig : edge.attr.uses) {
                int idx = indexOf(edgeReq, uOrig);
                int f = (idx >= 0) ? flowOnEdgeRaw.get(idx) : 0;
                aligned.add(f);
            }

            edge.attr.flowOnEdge.clear();
            edge.attr.flowOnEdge.addAll(aligned);

            if (improved) {
                countNoImprove = 0;
            } else {
                countNoImprove++;


// Fallback: ensure we ALWAYS enforce edgeReq.size() <= maxNumPath (prevents infinite loops later)
while (edgeReq.size() > p.maxNumPath) {
    PathUse worst = edgeReq.get(0);
    for (PathUse uu : edgeReq) if (uu.pathLength() > worst.pathLength()) worst = uu;
    edgeReq.remove(worst);
}
            }
        }

        if (headCount >= Math.max(p.puMaxIterations, edges.size())) {
            System.out.println("Warning: PU terminated early due to puMaxIterations cap. headCount=" + headCount);
        }

        // Derive per-path flows as bottleneck minimum across edges
        Map<PathKey, Integer> flowOnPath = new HashMap<>();
        for (List<PathInfo> lst : allPaths) {
            for (PathInfo pi : lst) {
                int min = Integer.MAX_VALUE;
                List<Node> nodes = pi.nodes();
                for (int i=0;i<nodes.size()-1;i++) {
                    QEdge e = g.getEdge(nodes.get(i), nodes.get(i+1));
                    if (e == null) e = g.getEdge(nodes.get(i+1), nodes.get(i));
                    if (e == null) { min = 0; break; }
                    int idx = -1;
                    for (int j=0;j<e.attr.uses.size();j++) {
                        PathUse u = e.attr.uses.get(j);
                        if (u.requestId()==pi.requestId() && u.pathId()==pi.pathId()) { idx = j; break; }
                    }
                    if (idx < 0) { min = 0; break; }
                    int f = e.attr.flowOnEdge.get(idx);
                    min = Math.min(min, f);
                }
                if (min == Integer.MAX_VALUE) min = 0;
                flowOnPath.put(new PathKey(pi.requestId(), pi.pathId()), min);


            }
        }

        return new AllocationResult(flowOnPath);
    }

    private static int indexOf(List<PathUse> list, PathUse target) {
        for (int i=0;i<list.size();i++) {
            PathUse u = list.get(i);
            if (u.requestId()==target.requestId() && u.pathId()==target.pathId() && u.orderInPath()==target.orderInPath()) return i;
        }
        return -1;
    }

    /**
     * Port of Weighted_Adaptive_Cancellation from Python (integer cancellations).
     */
    static int[] weightedAdaptiveCancellation(int totalCancellation, int[] maxCancellation, double[] weight) {
        int n = maxCancellation.length;
        int[] cancellation = new int[n];
        int remaining = totalCancellation;

        boolean[] inf = new boolean[n];
        int infCount = 0;

        List<Integer> remainingIdx = new ArrayList<>();
        for (int i=0;i<n;i++) remainingIdx.add(i);

        // Neglect zero max cancellation
        for (int i=0;i<n;i++) {
            if (maxCancellation[i] == 0) {
                cancellation[i] = 0;
                weight[i] = 0.0;
                inf[i] = true;
                infCount++;
                remainingIdx.remove((Integer)i);


            }
        }

        Integer[] order = new Integer[n];
        for (int i=0;i<n;i++) order[i]=i;
        Arrays.sort(order, Comparator.comparingInt(i -> maxCancellation[i]==0 ? Integer.MAX_VALUE : maxCancellation[i]));

        // Stage 1: allocate by fraction from smallest maxCancellation upwards
        for (int oi=0; oi<n; oi++) {
            int i = order[oi];
            if (inf[i]) continue;
            if (remainingIdx.isEmpty()) break;

            double denom = 0.0;
            for (int j : remainingIdx) denom += weight[j] * maxCancellation[j];
            if (denom <= 0) { // nothing weighted, allocate 0
                cancellation[i] = 0;
                remainingIdx.remove((Integer)i);
                continue;
            }
            double fraction = (weight[i] * maxCancellation[i]) / denom;
            int tmp = (int)Math.ceil(remaining * fraction);
            if (tmp > maxCancellation[i]) tmp = maxCancellation[i];
            cancellation[i] = tmp;

            remaining -= tmp;
            if (remaining < 0) remaining = 0;
            remainingIdx.remove((Integer)i);
        }

        // Stage 2: distribute any remainder starting from smallest again (like Python loop)
        while (remaining > 0) {
            boolean progressed = false;
            for (int oi=0; oi<n; oi++) {
                int i = order[oi];
                if (inf[i]) continue;
                if (cancellation[i] < maxCancellation[i]) {
                    int diff = Math.min(maxCancellation[i] - cancellation[i], remaining);
                    cancellation[i] += diff;
                    remaining -= diff;
                    progressed = true;
                    if (remaining == 0) break;
                }
            }
            if (!progressed) break;
        }

        return cancellation;
    }
}
