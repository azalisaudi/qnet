package qnet.sched.baseline;

import org.jgrapht.Graph;
import qnet.config.Params;
import qnet.model.*;
import qnet.sched.Scheduler;

import java.util.*;

public class PSProportionalShare implements Scheduler {

    @Override public String name() { return "PS"; }

    @Override
    public AllocationResult allocate(Graph<Node, QEdge> g, List<Request> requests,
                                     List<List<PathInfo>> allPaths, Params p, int fMin, int minCapacity) {

        // Initialize flowOnPath map to 0
        Map<PathKey, Integer> flowOnPath = new HashMap<>();
        for (List<PathInfo> lst : allPaths) for (PathInfo pi : lst) flowOnPath.put(new PathKey(pi.requestId(), pi.pathId()), 0);

        int numRequest = requests.size();

        // For each edge, allocate among uses (mirrors Python Step3_Capacity_Allocation_PS)
        for (QEdge e : g.edgeSet()) {
            int edgeCap = e.attr.capacity;
            List<PathUse> edgeReq = new ArrayList<>(e.attr.uses);

            // Restrict number of paths on edge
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
                    if (!breakFlag) break; // cannot cancel further safely
                }
            }

            // Build request_vector = (#paths of each request on this edge)^beta
            double[] requestVector = new double[numRequest];
            for (PathUse u : edgeReq) requestVector[u.requestId()-1] += 1.0;
            for (int i=0;i<numRequest;i++) if (requestVector[i] != 0) requestVector[i] = Math.pow(requestVector[i], p.beta);

            // weighted_vector = (requestVector / weight) ^ -1
            double[] weightedVector = new double[numRequest];
            double sumWeighted = 0.0;
            for (int i=0;i<numRequest;i++) {
                int w = requests.get(i).weight();
                if (requestVector[i] == 0) { weightedVector[i] = 0; continue; }
                double tmp = requestVector[i] / (double)w;
                if (tmp != 0) tmp = Math.pow(tmp, -1.0);
                weightedVector[i] = tmp;
                sumWeighted += tmp;
            }

            int[] channelForRequest = new int[numRequest];
            if (sumWeighted > 0) {
                for (int i=0;i<numRequest;i++) channelForRequest[i] = (int)Math.floor(edgeCap * weightedVector[i] / sumWeighted);
            }

            // temp_edge_request = [requestId, (pathLength^alpha)]
            double[] alphaRequestVector = new double[numRequest];
            double[] tempWeight = new double[edgeReq.size()];
            for (int i=0;i<edgeReq.size();i++) {
                PathUse u = edgeReq.get(i);
                tempWeight[i] = Math.pow(u.pathLength(), p.alpha);
                alphaRequestVector[u.requestId()-1] += tempWeight[i];
            }

            List<Integer> flowOnEdge = new ArrayList<>();
            for (int i=0;i<edgeReq.size();i++) {
                PathUse u = edgeReq.get(i);
                int reqIdx = u.requestId()-1;
                double denom = alphaRequestVector[reqIdx];
                int alloc = 0;
                if (denom > 0) {
                    alloc = (int)Math.floor(channelForRequest[reqIdx] * tempWeight[i] / denom);
                }
                alloc = Math.max(fMin, alloc);
                flowOnEdge.add(alloc);
            }

            // Outbound prevention
            // progress guard: break if we cannot reduce further (should not happen if edgeReq was pruned)
            int lastSum = Integer.MAX_VALUE;
            while (sum(flowOnEdge) > edgeCap) {
                int currentSum = sum(flowOnEdge);
                if (currentSum >= lastSum) {
                    // cannot reduce further without going below fMin; set all flows to 0 to remain feasible
                    for (int ii=0; ii<flowOnEdge.size(); ii++) flowOnEdge.set(ii, 0);
                    break;
                }
                lastSum = currentSum;
                int diff = currentSum - edgeCap;
                int maxFlow = Collections.max(flowOnEdge);
                int divisor = 0;
                for (int v : flowOnEdge) if (v == maxFlow) divisor++;

                int dec = (int)Math.ceil(diff / (double)Math.max(divisor,1));
                for (int i=0;i<flowOnEdge.size();i++) {
                    if (flowOnEdge.get(i) == maxFlow) {
                        int v = flowOnEdge.get(i) - dec;
                        v = Math.max(v, fMin);
                        flowOnEdge.set(i, v);
                    }
                }
            }

            // Write back: e.attr.flowOnEdge aligned with original e.attr.uses (not the canceled list)
            e.attr.flowOnEdge.clear();
            for (PathUse uOrig : e.attr.uses) {
                // if canceled, flow becomes 0
                int idx = indexOf(edgeReq, uOrig);
                int f = (idx >= 0) ? flowOnEdge.get(idx) : 0;
                e.attr.flowOnEdge.add(f);

                // store per-path min across edges later; here set provisional path flow = max across edges? keep 0 for now


// Fallback: ensure we ALWAYS enforce edgeReq.size() <= maxNumPath (prevents infinite loops later)
while (edgeReq.size() > p.maxNumPath) {
    PathUse worst = edgeReq.get(0);
    for (PathUse uu : edgeReq) if (uu.pathLength() > worst.pathLength()) worst = uu;
    edgeReq.remove(worst);
}
            }
        }

        // Derive path flows as bottleneck minimum across edges on that path (like Step4 does)
        // We set flowOnPath to min flow among edges for each (request,path)
        for (List<PathInfo> lst : allPaths) {
            for (PathInfo pi : lst) {
                int min = Integer.MAX_VALUE;
                List<Node> nodes = pi.nodes();
                for (int i=0;i<nodes.size()-1;i++) {
                    QEdge e = g.getEdge(nodes.get(i), nodes.get(i+1));
                    if (e == null) e = g.getEdge(nodes.get(i+1), nodes.get(i));
                    if (e == null) { min = 0; break; }
                    // find index in uses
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

    private static int sum(List<Integer> a) { int s=0; for (int v: a) s+=v; return s; }

    private static int indexOf(List<PathUse> list, PathUse target) {
        for (int i=0;i<list.size();i++) {
            PathUse u = list.get(i);
            if (u.requestId()==target.requestId() && u.pathId()==target.pathId() && u.orderInPath()==target.orderInPath()) return i;
        }
        return -1;
    }
}
