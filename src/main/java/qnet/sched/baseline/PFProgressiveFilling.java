package qnet.sched.baseline;

import org.jgrapht.Graph;
import qnet.config.Params;
import qnet.model.*;
import qnet.sched.Scheduler;

import java.util.*;

public class PFProgressiveFilling implements Scheduler {

    @Override
    public String name() { return "PF"; }

    @Override
    public AllocationResult allocate(Graph<Node, QEdge> g, List<Request> requests,
                                     List<List<PathInfo>> allPaths, Params p, int fMin, int minCapacity) {
        // Flatten paths
        List<PathInfo> flat = new ArrayList<>();
        for (List<PathInfo> lst : allPaths) flat.addAll(lst);

        Map<PathKey, Integer> flowOnPath = new HashMap<>();
        for (PathInfo pi : flat) flowOnPath.put(new PathKey(pi.requestId(), pi.pathId()), 0);

        if (flat.isEmpty()) {
            for (QEdge e : g.edgeSet()) { e.attr.flowOnEdge.clear(); }
            return new AllocationResult(flowOnPath);
        }

        // Pre-prune (same as PS/PU)
        Set<PathKey> canceled = new HashSet<>(); // PF uses all candidate paths (no cancellation)
		// satPathGlobal corresponds to Python 'sat_path' and persists across PF iterations
        Set<PathKey> satPathGlobal = new HashSet<>();

        // Initialize unsaturated paths (Python: un_sat_path = all_path_ind)
        Set<PathKey> unsat = new HashSet<>(flowOnPath.keySet());
        unsat.removeAll(canceled);

        int tPf = 0;
        while (true) {
            tPf++;

            if (unsat.isEmpty()) break;

            // Attempt to increment all currently-unsaturated paths by 1
            Map<PathKey, Integer> attempt = new HashMap<>(flowOnPath);
            for (PathKey k : unsat) attempt.put(k, attempt.get(k) + 1);

            boolean outbound = false;
            List<QEdge> satEdges = new ArrayList<>();

            // Scan edges: check outbound and detect saturated edges (matches Python condition)
            for (QEdge e : g.edgeSet()) {
                int attemptedSum = 0;

                for (PathUse u : e.attr.uses) {
                    PathKey pk = new PathKey(u.requestId(), u.pathId());
                    attemptedSum += attempt.getOrDefault(pk, 0);
                }

                if (attemptedSum > e.attr.capacity) {
                    outbound = true;
                    break;
                }

                int slack = attemptedSum - e.attr.capacity;

                // Count unique paths on this edge not already in satPathGlobal (Python: not in sat_path)
                Set<PathKey> uniqNotSat = new HashSet<>();
                for (PathUse u : e.attr.uses) {
                    PathKey pk = new PathKey(u.requestId(), u.pathId());
                    if (!satPathGlobal.contains(pk)) uniqNotSat.add(pk);
                }
                int countNotSat = uniqNotSat.size();

                // Python: if slack > - len([pathsOnEdge if not in sat_path]) then edge becomes saturated
                if (slack > -countNotSat) {
                    satEdges.add(e);
                }
            }

            if (outbound) break;

            // Commit attempt
            flowOnPath = attempt;

            // Update satPathGlobal by adding all pathkeys on saturated edges (only those not canceled)
            for (QEdge e : satEdges) {
                for (PathUse u : e.attr.uses) {
                    PathKey pk = new PathKey(u.requestId(), u.pathId());
                    if (!canceled.contains(pk)) satPathGlobal.add(pk);
                }
            }

            // Recompute unsat (Python: un_sat_path = all_path_ind - sat_path)
            unsat = new HashSet<>(flowOnPath.keySet());
            unsat.removeAll(canceled);
            unsat.removeAll(satPathGlobal);

            // Safety: if no new saturated edges were found, stop to avoid infinite loop
            if (satEdges.isEmpty()) break;
        }

        // Write edge flows aligned with uses
        for (QEdge e : g.edgeSet()) {
            e.attr.flowOnEdge.clear();
            for (PathUse u : e.attr.uses) {
                PathKey pk = new PathKey(u.requestId(), u.pathId());
                e.attr.flowOnEdge.add(flowOnPath.getOrDefault(pk, 0));
            }
        }
        return new AllocationResult(flowOnPath);
    }


	private static Set<PathKey> pruneByMaxNumPath(Graph<Node, QEdge> g, int maxNumPath) {
		Set<PathKey> canceled = new HashSet<>();

		for (QEdge e : g.edgeSet()) {
			List<PathUse> uses = e.attr.uses;
			if (uses.size() <= maxNumPath) continue;

			List<PathUse> keep = new ArrayList<>(uses);

			int numCancel = keep.size() - maxNumPath;
			int cancelCount = 0;
			Set<Integer> singularRequest = new HashSet<>();

			while (cancelCount < numCancel) {
				boolean removed = false;

				int maxLen = Integer.MIN_VALUE;
				for (PathUse u : keep) {
					if (!singularRequest.contains(u.requestId())) {
						maxLen = Math.max(maxLen, u.pathLength());
					}
				}

				for (int i=0; i<keep.size(); i++) {
					PathUse u = keep.get(i);
					if (singularRequest.contains(u.requestId())) continue;

					if (u.pathLength() == maxLen) {
						long countReq = keep.stream().filter(x -> x.requestId() == u.requestId()).count();
						if (countReq > 1) {
							canceled.add(new PathKey(u.requestId(), u.pathId()));
							keep.remove(i);
							cancelCount++;
							removed = true;
							break;
						} else {
							singularRequest.add(u.requestId());
						}
					}
				}

				if (!removed) break;
			}

			// If still too many, cancel longest regardless (rare corner case)
			while (keep.size() > maxNumPath) {
				PathUse worst = keep.get(0);
				for (PathUse u : keep) if (u.pathLength() > worst.pathLength()) worst = u;
				canceled.add(new PathKey(worst.requestId(), worst.pathId()));
				keep.remove(worst);
			}
		}

		return canceled;
	}

}
