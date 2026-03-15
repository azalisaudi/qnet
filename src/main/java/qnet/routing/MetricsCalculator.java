package qnet.routing;

import org.jgrapht.Graph;
import org.jgrapht.alg.shortestpath.DijkstraShortestPath;
import org.jgrapht.graph.AsUnweightedGraph;
import qnet.config.Params;
import qnet.model.*;

import java.util.*;

public class MetricsCalculator {

    public static Metrics compute(Graph<Node, QEdge> g,
                                  List<Request> requests,
                                  List<List<PathInfo>> allPaths,
                                  Map<PathKey, Integer> flowOnPath,
                                  Params p) {

        int numRequest = requests.size();

        // flow_prob per request = sum_path flow(path) * pIn^(len-1)
        double[] flowProb = new double[numRequest];
        List<int[]> realizedFlow = new ArrayList<>();
        List<int[]> pathLens = new ArrayList<>();

        for (int i=0;i<numRequest;i++) {
            List<PathInfo> paths = allPaths.get(i);
            int[] flows = new int[paths.size()];
            int[] lens = new int[paths.size()];

            for (int j=0;j<paths.size();j++) {
                PathInfo pi = paths.get(j);
                int f = flowOnPath.getOrDefault(new PathKey(pi.requestId(), pi.pathId()), 0);
                flows[j] = f;
                lens[j] = pi.length();

                double prob = Math.pow(p.pIn, Math.max(lens[j]-1, 0));
                flowProb[i] += f * prob;
            }
            realizedFlow.add(flows);
            pathLens.add(lens);
        }

        // Weighted throughput sum and min
        double weightedSum = 0.0;
        double weightedMin = Double.POSITIVE_INFINITY;
        for (int i=0;i<numRequest;i++) {
            int w = requests.get(i).weight();
            weightedSum += w * flowProb[i];
            weightedMin = Math.min(weightedMin, w * flowProb[i]);
        }
        if (numRequest == 0) weightedMin = 0.0;
        if (Double.isInfinite(weightedMin)) weightedMin = 0.0;

        // Average normalized path length per request
        AsUnweightedGraph<Node, QEdge> ug = new AsUnweightedGraph<>(g);
        DijkstraShortestPath<Node, QEdge> dij = new DijkstraShortestPath<>(ug);

        List<Double> normLens = new ArrayList<>();
        for (int i=0;i<numRequest;i++) {
            List<PathInfo> paths = allPaths.get(i);
            if (paths.isEmpty()) continue;

            int sumFlow = 0;
            double sumFlowLen = 0.0;
            for (int j=0;j<paths.size();j++) {
                int f = realizedFlow.get(i)[j];
                sumFlow += f;
                sumFlowLen += f * pathLens.get(i)[j];
            }
            if (sumFlow == 0) continue;

            var sp = dij.getPath(requests.get(i).src(), requests.get(i).dst());
            if (sp == null) continue;
            int spLen = sp.getLength();
            if (spLen <= 0) continue;

            normLens.add((sumFlowLen / sumFlow) / spLen);
        }
        double avgNormPathLen = normLens.isEmpty() ? 1234567.0 : normLens.stream().mapToDouble(d -> d).average().orElse(1234567.0);

        // Average flow variance within request
        List<Double> varList = new ArrayList<>();
        for (int i=0;i<numRequest;i++) {
            int[] flows = realizedFlow.get(i);
            int sum = 0; for (int f : flows) sum += f;
            if (flows.length == 0) continue;
            if (sum == 0) continue;

            double[] frac = new double[flows.length];
            for (int j=0;j<flows.length;j++) frac[j] = flows[j] / (double)sum;

            double mean = 1.0 / flows.length;
            double var = 0.0;
            for (double v : frac) var += (v-mean)*(v-mean);
            var /= flows.length;
            varList.add(var);
        }
        double avgVar = varList.isEmpty() ? 1234567.0 : varList.stream().mapToDouble(d->d).average().orElse(1234567.0);

        // Jain fairness over requests
        List<Double> flowReq = new ArrayList<>();
        for (int i=0;i<numRequest;i++) {
            int sum = 0; for (int f : realizedFlow.get(i)) sum += f;
            if (!allPaths.get(i).isEmpty()) flowReq.add((double)sum);
        }
        double jainReq = jain(flowReq);

        // Jain fairness over paths
        List<Double> flowPath = new ArrayList<>();
        for (int i=0;i<numRequest;i++) for (int f : realizedFlow.get(i)) flowPath.add((double)f);
        double jainPath = jain(flowPath);

        // Capacity utilization
        Step5Utilization.Utilization util = Step5Utilization.compute(g, allPaths, flowOnPath);
        return new Metrics(weightedSum, weightedMin, avgNormPathLen, avgVar, jainPath, jainReq, util.avgUtil(), util.varUtil());
    }

    private static double jain(List<Double> x) {
        if (x.isEmpty()) return 0.0;
        double sum = 0.0, sumsq = 0.0;
        for (double v : x) { sum += v; sumsq += v*v; }
        if (sumsq == 0) return 0.0;
        return (sum*sum) / (x.size() * sumsq);
    }
}
