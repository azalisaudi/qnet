package qnet.config;

import java.util.Random;

/**
 * Parameters mirroring Li et al. reference implementation (Python) but extended for multiple topologies.
 * Edit fields before running.
 */
public class Params {

    // --- Topology selection ---
    public enum Topology { GRID, WAXMAN, RGG, ER, BA }

    public Topology topology = Topology.GRID;

	public enum PriorityPreset {
		BALANCED,
		T_PRIORITY,
		U_PRIORITY,
		F_PRIORITY
	}

	public PriorityPreset priorityPreset = PriorityPreset.BALANCED;

    // GRID
    public int gridWidth = 8;         // GRID: width x width
    public boolean gridDiagonal = false;

    // ER
    public int erN = 64;
    public double erP = 0.08;

    // RGG
    public int rggN = 64;
    public double rggR = 0.18;

    // WAXMAN
    public int waxmanN = 64;
    public double waxmanAlpha = 0.4;
    public double waxmanBeta = 0.2;

    // BA
    public int baN = 64;
    public int baM0 = 6;
    public int baM = 3;

    public long seed = 42L;

    // --- Experiment runner ---
    public boolean runAllTopologies = true;
    public int numRuns = 1;
    public long baseSeed = 42L;
    public String csvOut = "results-2.csv";

    // --- System parameters (from Python params.py) ---
    public int maxCapacity = 100;
    public int maxNumPath = 10;

    public int kMax = 10;      // k shortest paths per request
    public double alpha = 1.0; // PS/PU path-length weighting
    public double beta = 1.0;  // PS request weighting

    public double pIn = 0.9;   // per-hop success, incorporated in throughput
    public double pOut = 0.9;  // per-edge success after purification
    public double fidMean = 0.8;
    public double fidStd = 0.1;
    public double fidTh = 0.8;

    // Requests
    public int numRequest = 10;
    public boolean randomRequests = false; // if true, random source-target pairs (GRID uses manhattan distance, others use random pairs)
    public int[] weights; // if null -> all ones

    // For reproducibility of fidelity/capacity thinning
    public long phySeed = 123L;

    // Debug

    // Safety: cap PU iterations to avoid extremely long runs on dense topologies
    public int puMaxIterations = 200000;
    public boolean stepOutput = true;

    // --- Metaheuristic parameters ---
    // PSO (OriginalPSO) params
    public int psoParticles = 40;
    public int psoIterations = 120;
    public double psoC1 = 2.05;
    public double psoC2 = 2.05;
    public double psoW = 0.4;

    // Hybrid local refinement iters (GA-PSO / GA-SCSO / GA-HBA)
    public int hybridPsoIters = 80;
    // SCSO (Sand Cat Swarm Optimization) params
    public int scsoAgents = 40;
    public int scsoIterations = 120;
    public double scsoR = 2.0;          // exploration factor upper bound

    // HBA (Honey Badger Algorithm) params
    public int hbaAgents = 40;
    public int hbaIterations = 120;
    public double hbaBeta = 6.0;        // intensity/oscillation parameter
    public double hbaEpsilon = 1e-9;

    // Hybrid local refinement iters (for GA-SCSO / GA-HBA)
    public int hybridScsoIters = 80;
    public int hybridHbaIters = 80;
    public int popSize = 40;
    public int gaElite = 4;

    // Memetic GA–SI: refine elites with local search (PSO/SCSO/HBA)
    public boolean gaMemeticRefineElites = true;
    public int gaMemeticEliteRefineCount = 4;
    public int gaMemeticLocalIters = 40;
    public int gaMemeticSwarmSize = 12;
    public double gaMemeticSigmaInit = 3.0;
    public int generations = 80;
    public double crossoverRate = 0.9;
    public double mutationRate = 0.15;
    public double mutationSigma = 3.0;
    public double lambdaMinThroughput = 5.0; // weight for min-throughput term in fitness
    public int hybridLocalIters = 60;
    
    public boolean gaMemeticRefineElitesLast = false;

    // Composite fitness weights (journal-style)
    public double wF = 0.4;
    public double wU = 0.3;
    public double wJ = 0.3;
    public double gammaUtilVar = 0.5;      // Uscore = Uavg - gamma*Uvar
    public double etaPathLen = 0.1;        // penalty on (avgNormPathLen - 1)
    public double jainReqMix = 0.7;        // mix Jain(req) and Jain(path)
    public boolean printMetaFitnessComponents = false;

    public Random rng() { return new Random(seed); }
    public Random phyRng() { return new Random(phySeed); }

    public int weightOf(int i) {
        if (weights == null || i < 0 || i >= weights.length) return 1;
        return weights[i];
    }
    // Sigmoid quantization for discretizing continuous swarm positions -> integer flows
    public boolean useSigmoidQuantization = true;
    public double sigmoidAlpha = 10.0; // sharpness (8..15 typical)

    public boolean saveTopologySnapshots = true;
    public String topologySnapshotDir = "topology_snapshots";
    
	public boolean saveRequests = true;
	public boolean saveKShortestPaths = true;
	public String requestSnapshotDir = "request_snapshots";
	public String pathSnapshotDir = "path_snapshots";
	
	public boolean saveAllocationSnapshots = true;
	public String allocationSnapshotDir = "allocation_snapshots";
	
	
}
