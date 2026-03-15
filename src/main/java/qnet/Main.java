package qnet;

import org.jgrapht.Graph;
import qnet.config.Params;
import qnet.io.ResultsCsv;
import qnet.model.*;
import qnet.routing.*;
import qnet.sched.Scheduler;
import qnet.sched.baseline.PFProgressiveFilling;
import qnet.sched.baseline.PSProportionalShare;
import qnet.sched.baseline.PUPropagatoryUpdate;
import qnet.sched.meta.GAAllocator;
import qnet.sched.meta.SCSOAllocator;
import qnet.sched.meta.HBAAllocator;
import qnet.sched.meta.GASCSOAllocator;
import qnet.sched.meta.GAHBAAllocator;
import qnet.sched.meta.FlowUtils;
import qnet.sched.meta.PSOAllocator;
import qnet.sched.meta.GAPSOAllocator;
import qnet.topo.TopologyFactories;
import qnet.io.TopologySnapshotWriter;
import qnet.io.RoutingSnapshotWriter;
import qnet.io.AllocationSnapshotWriter;

import java.util.*;

public class Main {

    public static void main(String[] args) throws Exception {

        Params p = new Params();
              
		parseArgsIntoParams(args, p);
		applyPriorityPreset(p);

		System.out.printf(
				Locale.US,
				"Priority preset: %s (wF=%.2f, wU=%.2f, wJ=%.2f)%n",
				p.priorityPreset, p.wF, p.wU, p.wJ
		);

        // Algorithms to compare
        List<Scheduler> schedulers = List.of(
			new PFProgressiveFilling(),
			new PSProportionalShare(),
			new PUPropagatoryUpdate(),
			new GAAllocator(),
			new PSOAllocator(),
			new SCSOAllocator(),
			new HBAAllocator(),
			new GAPSOAllocator(),
			new GASCSOAllocator(),
			new GAHBAAllocator()
        );

		// CSV writer (combined: topology × run × algorithm × metrics)
        ResultsCsv csv = new ResultsCsv(p.csvOut);

		p.runAllTopologies = true;
        Params.Topology[] topoList = p.runAllTopologies ? Params.Topology.values() : new Params.Topology[]{p.topology, Params.Topology.BA};

        System.out.println("==============================================");
        System.out.println("Quantum Routing (Li et al. baseline port) - Java");
        System.out.println("Topologies: " + (p.runAllTopologies ? Arrays.toString(topoList) : p.topology));
        System.out.println("Runs per topology: " + p.numRuns);
        System.out.println("CSV output: " + p.csvOut);
        System.out.println("==============================================");

        for (Params.Topology topo : topoList) {
            for (int run=1; run<=p.numRuns; run++) {

                // Deterministic per (topology, run)
                long seed = p.baseSeed +
					run +
					(long) topo.ordinal() * 1_000_000L;

                p.topology = topo;
                p.seed = seed;

                // Build fresh graph each run
                Graph<Node, QEdge> g = TopologyFactories.fromParams(p).build();

				if (p.saveTopologySnapshots) {
					String tag = topo.name() + "_run" + run + "_seed" + seed;
					TopologySnapshotWriter.save(g, p, p.topologySnapshotDir, tag + "_before_purification");
				}

                // Step 1: Capacity initialization (purification + thinning + edge removal)
                int minCapacity = Step1CapacityInit.apply(g, p);
                if (g.edgeSet().isEmpty()) {
                    System.out.println("[" + topo + " run " + run + "] No edges remain after Step1; skipping.");
                    continue;
                }

				if (p.saveTopologySnapshots) {
					String tag = topo.name() + "_run" + run + "_seed" + seed;
					TopologySnapshotWriter.save(g, p, p.topologySnapshotDir, tag + "_after_purification");
				}

                int fMin = Math.max((int)Math.floor(minCapacity / (double)p.maxNumPath), 1);

                // Requests
                List<Request> requests = buildRequests(g, p);

				String tag = topo.name() + "_run" + run + "_seed" + seed;

				if (p.saveRequests) {
					RoutingSnapshotWriter.saveRequests(
						requests,
						p.requestSnapshotDir,
						tag + "_requests.csv"
					);
				}

                // Step 2: K shortest paths and edge path registration
                List<List<PathInfo>> allPaths = Step2PathDetermination.apply(g, requests, p);

				if (p.saveKShortestPaths) {
					RoutingSnapshotWriter.saveKShortestPaths(
						allPaths, 
						p.pathSnapshotDir, 
						tag + "_kshortest_paths.csv"
					);
				}

                int V = g.vertexSet().size();
                int E = g.edgeSet().size();

                System.out.println("\n--- " + topo + " | run " + run + " | seed " + seed + " | V " + V + " E " + E + " ---");

				for (Scheduler sch : schedulers) {
					ParamSnap snap = ParamSnap.take(p);
					try {
						applyBudgetParams(p, sch.name());

						long t0 = System.currentTimeMillis();

						AllocationResult ar = sch.allocate(g, requests, allPaths, p, fMin, minCapacity);

						if (p.saveAllocationSnapshots) {
							String alg = sch.name().replaceAll("[^A-Za-z0-9._-]", "_");
							String stag = topo.name() + "_run" + run + "_seed" + seed + "_" + alg;
							AllocationSnapshotWriter.saveAllocation(
								requests,
								allPaths,
								ar.flowOnPath(),
								p.allocationSnapshotDir,
								stag + "_allocation.csv"
							);
						}

						Metrics m = MetricsCalculator.compute(g, requests, allPaths, ar.flowOnPath(), p);

						FlowUtils.Flattened ff = FlowUtils.build(g, requests, allPaths, p);
						int[] flowVec = new int[ff.paths().size()];
						for (int ii=0; ii<ff.paths().size(); ii++) {
							PathInfo pi = ff.paths().get(ii);
							flowVec[ii] = ar.flowOnPath().getOrDefault(new PathKey(pi.requestId(), pi.pathId()), 0);
						}
						double fitVal = FlowUtils.fitness(flowVec, ff, p);

						long elapsed = System.currentTimeMillis() - t0;

						csv.appendRow(
							topo.name(), run, seed, sch.name(),
							V, E, requests.size(), fMin, minCapacity,
							elapsed, fitVal, m
						);

						System.out.printf(
							"  %-8s thr=%-7.2f  min=%-5.2f  Jreq=%-6.2f  Jpath=%-7.2f  util=%-6.2f%%  fit=%.6f  (%d ms)%n",
							sch.name(),
							m.weightedThroughput(),
							m.weightedMinThroughput(),
							m.jainRequests(),
							m.jainPaths(),
							m.avgCapacityUtil()*100.0,
							fitVal,
							elapsed
						);
					} finally {
						snap.restore(p);
					}
				}
            }
        }

        System.out.println("\nDone. Combined CSV saved to: " + p.csvOut);
    }

    private static List<Request> buildRequests(Graph<Node, QEdge> g, Params p) {
        List<Node> nodes = new ArrayList<>(g.vertexSet());
        Random rnd = p.rng();

        // Ensure we pick connected (s,t) pairs so the pipeline produces meaningful results.
        var ug = new org.jgrapht.graph.AsUnweightedGraph<>(g);
        var dij = new org.jgrapht.alg.shortestpath.DijkstraShortestPath<>(ug);

        List<Request> req = new ArrayList<>();
        int nReq = p.numRequest;

        for (int i=0;i<nReq;i++) {
            Node s = null, t = null;

            for (int tries=0; tries<5000; tries++) {
                Node cs = nodes.get(rnd.nextInt(nodes.size()));
                Node ct = nodes.get(rnd.nextInt(nodes.size()));
                if (cs.equals(ct)) continue;

                var path = dij.getPath(cs, ct);
                if (path == null) continue;

                s = cs; t = ct;
                break;
            }

            if (s == null || t == null) {
                System.out.println("Warning: could not find connected pair for request #" + (i+1));
                do {
                    s = nodes.get(rnd.nextInt(nodes.size()));
                    t = nodes.get(rnd.nextInt(nodes.size()));
                } while (s.equals(t));
            }

            int w = p.weightOf(i);
            req.add(new Request(i+1, s, t, w));
        }
        return req;
    }
    
	// --- helper: snapshot only fields we touch ---
	static class ParamSnap {
		// GA
		int popSize, generations, gaElite;
		double mutationRate, mutationSigma;

		// SI
		int psoParticles, psoIterations;
		double psoC1, psoC2, psoW;

		int scsoAgents, scsoIterations;
		int hbaAgents, hbaIterations;

		// Memetic
		boolean gaMemeticRefineElites;
		int gaMemeticEliteRefineCount, gaMemeticLocalIters, gaMemeticSwarmSize;
		double gaMemeticSigmaInit;

		static ParamSnap take(Params p) {
			ParamSnap s = new ParamSnap();

			s.popSize = p.popSize;
			s.generations = p.generations;
			s.gaElite = p.gaElite;
			s.mutationRate = p.mutationRate;
			s.mutationSigma = p.mutationSigma;

			s.psoParticles = p.psoParticles;
			s.psoIterations = p.psoIterations;
			s.psoC1 = p.psoC1;
			s.psoC2 = p.psoC2;
			s.psoW = p.psoW;

			s.scsoAgents = p.scsoAgents;
			s.scsoIterations = p.scsoIterations;

			s.hbaAgents = p.hbaAgents;
			s.hbaIterations = p.hbaIterations;

			s.gaMemeticRefineElites = p.gaMemeticRefineElites;
			s.gaMemeticEliteRefineCount = p.gaMemeticEliteRefineCount;
			s.gaMemeticLocalIters = p.gaMemeticLocalIters;
			s.gaMemeticSwarmSize = p.gaMemeticSwarmSize;
			s.gaMemeticSigmaInit = p.gaMemeticSigmaInit;

			return s;
		}

		void restore(Params p) {
			p.popSize = popSize;
			p.generations = generations;
			p.gaElite = gaElite;
			p.mutationRate = mutationRate;
			p.mutationSigma = mutationSigma;

			p.psoParticles = psoParticles;
			p.psoIterations = psoIterations;
			p.psoC1 = psoC1;
			p.psoC2 = psoC2;
			p.psoW = psoW;

			p.scsoAgents = scsoAgents;
			p.scsoIterations = scsoIterations;

			p.hbaAgents = hbaAgents;
			p.hbaIterations = hbaIterations;

			p.gaMemeticRefineElites = gaMemeticRefineElites;
			p.gaMemeticEliteRefineCount = gaMemeticEliteRefineCount;
			p.gaMemeticLocalIters = gaMemeticLocalIters;
			p.gaMemeticSwarmSize = gaMemeticSwarmSize;
			p.gaMemeticSigmaInit = gaMemeticSigmaInit;
		}
	}

	private static void applyPriorityPreset(Params p) {
        // Weighted-Sum Priority
        /*
        p.wF = 0.40; p.wU = 0.30; p.wJ = 0.30; // Balanced
        p.wF = 0.60; p.wU = 0.20; p.wJ = 0.20; // T priority
        p.wF = 0.30; p.wU = 0.50; p.wJ = 0.20; // U priority
        p.wF = 0.25; p.wU = 0.25; p.wJ = 0.50; // F priority
        */

		switch (p.priorityPreset) {
			case BALANCED -> {
				p.wF = 0.40; p.wU = 0.30; p.wJ = 0.30;
			}
			case T_PRIORITY -> {
				p.wF = 0.60; p.wU = 0.20; p.wJ = 0.20;
			}
			case U_PRIORITY -> {
				p.wF = 0.30; p.wU = 0.50; p.wJ = 0.20;
			}
			case F_PRIORITY -> {
				p.wF = 0.25; p.wU = 0.25; p.wJ = 0.50;
			}
			default -> throw new IllegalArgumentException("Unknown priority preset: " + p.priorityPreset);
		}
	}

	private static void parseArgsIntoParams(String[] args, Params p) {
		for (int i = 0; i < args.length; i++) {
			String key = args[i];
			if (!key.startsWith("--")) {
				throw new IllegalArgumentException("Expected flag starting with --, got: " + key);
			}
			if (i + 1 >= args.length) {
				throw new IllegalArgumentException("Missing value for flag: " + key);
			}

			String value = args[++i];

			switch (key) {
				case "--priority" ->
						p.priorityPreset = Params.PriorityPreset.valueOf(value.trim().toUpperCase(Locale.ROOT));

				case "--topology" ->
						p.topology = Params.Topology.valueOf(value.trim().toUpperCase(Locale.ROOT));

				case "--runs" ->
						p.numRuns = Integer.parseInt(value);

				case "--seed" ->
						p.baseSeed = Long.parseLong(value);

				case "--run-all-topologies" ->
						p.runAllTopologies = Boolean.parseBoolean(value);

				case "--csv-out" ->
						p.csvOut = value;

				case "--save-topology" ->
						p.saveTopologySnapshots = Boolean.parseBoolean(value);

				case "--grid-width" ->
						p.gridWidth = Integer.parseInt(value);

				case "--grid-diagonal" ->
						p.gridDiagonal = Boolean.parseBoolean(value);

				case "--max-capacity" ->
						p.maxCapacity = Integer.parseInt(value);

				case "--max-num-path" ->
						p.maxNumPath = Integer.parseInt(value);

				case "--kmax" ->
						p.kMax = Integer.parseInt(value);

				case "--num-request" ->
						p.numRequest = Integer.parseInt(value);

				case "--random-requests" ->
						p.randomRequests = Boolean.parseBoolean(value);

				case "--alpha" ->
						p.alpha = Double.parseDouble(value);

				case "--beta" ->
						p.beta = Double.parseDouble(value);

				case "--pin" ->
						p.pIn = Double.parseDouble(value);

				case "--pout" ->
						p.pOut = Double.parseDouble(value);

				case "--fid-mean" ->
						p.fidMean = Double.parseDouble(value);

				case "--fid-std" ->
						p.fidStd = Double.parseDouble(value);

				case "--fid-th" ->
						p.fidTh = Double.parseDouble(value);

				default ->
						throw new IllegalArgumentException("Unknown flag: " + key);
			}
		}
	}

	// --- helper: apply your 30K-eval budget presets ---
	static void applyBudgetParams(Params p, String algName) {

		// 1) Standalone SI: 50 * 600 = 30K evals
		if (algName.equals("PSO")) {
			p.psoParticles = 50;
			p.psoIterations = 600;
			p.psoW = 0.4;
			p.psoC1 = 2.05;
			p.psoC2 = 2.05;
			return;
		}
		if (algName.equals("SCSO")) {
			p.scsoAgents = 50;
			p.scsoIterations = 600;
			return;
		}
		if (algName.equals("HBA")) {
			p.hbaAgents = 50;
			p.hbaIterations = 600;
			return;
		}

		// 2) Standard GA: 100 + 300*100 ~= 30K evals
		if (algName.equals("GA")) {
			p.popSize = 100;
			p.generations = 300;
			p.gaElite = 4;
			p.mutationRate = 0.05;
			p.mutationSigma = 3.0;

			// ensure memetic is OFF for plain GA
			p.gaMemeticRefineElites = false;
			return;
		}

		// 3) Memetic GA–SI hybrids:
		// GA evals: 80 + 250*80 = 20080
		// Local evals: 250 * 2 * 10 * 2 = 10000  => total ~30080
		if (algName.equals("GA-PSO") || algName.equals("GA-SCSO") || algName.equals("GA-HBA")) {
			p.popSize = 80;
			p.generations = 250;
			p.gaElite = 4;
			p.mutationRate = 0.05;
			p.mutationSigma = 3.0;

			p.gaMemeticRefineElites = true;
			p.gaMemeticEliteRefineCount = 2;
			p.gaMemeticSwarmSize = 10;
			p.gaMemeticLocalIters = 2;
			p.gaMemeticSigmaInit = 3.0;

			p.gaMemeticRefineElitesLast = false;

			return;
		}

		// baseline PF/PS/PU: leave untouched
	}    
}
