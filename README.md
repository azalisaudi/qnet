# qnet-routing (Java port)

This is a Java (JGraphT) port of the Li et al. routing implementation you uploaded, extended to support
topologies: GRID, WAXMAN, RGG, ER, BA.

## How to run

```bash
mvn -q -e -DskipTests package
java -jar target/qnet-routing-1.0.0.jar
```

Edit parameters in:
- `src/main/java/qnet/config/Params.java`

## What is implemented

- Step1: Purification-aware effective capacity + probabilistic thinning + edge removal
- Step2: K-shortest simple paths (Yen's algorithm via JGraphT)
- Step3: Baselines PF / PS / PU (ported to Java)
- Step4/5: Performance metrics + utilization (Jain fairness, throughput, etc.)
- Step3 metaheuristics: GA / SI / GA-SI are included as schedulers but currently stubs returning feasible all-zero allocation.
  Implement your GA/SI logic in:
  - `qnet/sched/meta/GAAllocator.java`
  - `qnet/sched/meta/SIAllocator.java`
  - `qnet/sched/meta/GASIHybAllocator.java`

## Extending with GA/SI

Recommended decision variable:
- integer flow per path (flattened), with repair to satisfy per-edge capacities.

Use the existing metrics in `qnet/routing/MetricsCalculator.java` as your fitness evaluation.

## Combined CSV output (topology × run × algorithm × metrics)

Edit `Params.java`:

- `runAllTopologies` (true/false)
- `numRuns`
- `csvOut`
- `baseSeed`

Run:

```bash
mvn -DskipTests package
java -jar target/qnet-routing-1.0.0.jar
```

The combined CSV will be written to `csvOut`.


## Additional metaheuristics

Implemented schedulers:
- SCSO (Sand Cat Swarm Optimization)
- HBA (Honey Badger Algorithm)
- GA-SCSO (hybrid)
- GA-HBA (hybrid)

Tune in `Params.java`: scsoAgents/scsoIterations, hbaAgents/hbaIterations, hybridScsoIters/hybridHbaIters.


## SI algorithms (aligned to provided Python)

Standalone SI: PSO / SCSO / HBA.
Hybrids: GA-PSO / GA-SCSO / GA-HBA.


## Memetic GA–SI hybrids

GA-PSO / GA-SCSO / GA-HBA are memetic: each GA generation, the top elites are refined using the corresponding swarm algorithm.
Tune in Params.java:
- gaElite
- gaMemeticEliteRefineCount
- gaMemeticLocalIters
- gaMemeticSwarmSize
- gaMemeticSigmaInit


## v20
- Fixed PF saturation logic to match Li et al. Python behavior (PF less aggressive; PU should lead throughput/utilization; fairness PF>PS>PU).
