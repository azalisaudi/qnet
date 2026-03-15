package qnet.sched.meta;

import org.jgrapht.Graph;
import qnet.config.Params;
import qnet.model.Node;
import qnet.model.QEdge;

import java.util.*;

public class LocalRefiners {

    public static int[] psoRefine(int[] start, FlowUtils.Flattened f, Graph<Node, QEdge> g, Params p,
                                  Random rnd, int iters, int swarmSize, double sigma) {
        int n = start.length;

        double[] ub = new double[n];
        for (int i=0;i<n;i++) ub[i] = Math.max(0, FlowUtils.pathBottleneckCap(f, i));

        double[] vMax = new double[n];
        double[] vMin = new double[n];
        for (int i=0;i<n;i++) {
            vMax[i] = 0.5 * ub[i];
            vMin[i] = -vMax[i];
        }

        class Part {
            double[] x, v, pbest;
            double pbestFit;
        }

        int popSize = Math.max(4, swarmSize);
        Part[] pop = new Part[popSize];

        double[] gBest = new double[n];
        for (int i=0;i<n;i++) gBest[i] = start[i];
        int[] gBestInt = start.clone();
        FlowUtils.repairToFeasible(gBestInt, f, g);
        double gBestFit = FlowUtils.fitness(gBestInt, f, p);

        for (int i=0;i<popSize;i++) {
            Part pt = new Part();
            pt.x = new double[n];
            pt.v = new double[n];
            pt.pbest = new double[n];

            for (int d=0; d<n; d++) {
                double val = start[d] + rnd.nextGaussian() * sigma;
                if (val < 0) val = 0;
                if (val > ub[d]) val = ub[d];
                pt.x[d] = val;
                pt.v[d] = vMin[d] + rnd.nextDouble() * (vMax[d] - vMin[d]);
                pt.pbest[d] = pt.x[d];
            }

            int[] xInt = roundAndRepair(pt.x, f, g, p, rnd);
            double fit = FlowUtils.fitness(xInt, f, p);
            pt.pbestFit = fit;

            if (fit > gBestFit) {
                gBestFit = fit;
                gBestInt = xInt;
                System.arraycopy(pt.x, 0, gBest, 0, n);
            }
            pop[i] = pt;
        }

        double c1 = p.psoC1;
        double c2 = p.psoC2;
        double w  = p.psoW;

        for (int t=0; t<iters; t++) {
            for (int i=0;i<popSize;i++) {
                Part pt = pop[i];
                for (int d=0; d<n; d++) {
                    double r1 = rnd.nextDouble();
                    double r2 = rnd.nextDouble();

                    double cognitive = c1 * r1 * (pt.pbest[d] - pt.x[d]);
                    double social    = c2 * r2 * (gBest[d] - pt.x[d]);

                    pt.v[d] = w * pt.v[d] + cognitive + social;
                    if (pt.v[d] > vMax[d]) pt.v[d] = vMax[d];
                    if (pt.v[d] < vMin[d]) pt.v[d] = vMin[d];

                    pt.x[d] = pt.x[d] + pt.v[d];
                    if (pt.x[d] < 0.0 || pt.x[d] > ub[d]) {
                        pt.x[d] = rnd.nextDouble() * ub[d];
                    }
                }

                int[] xInt = roundAndRepair(pt.x, f, g, p, rnd);
                double fit = FlowUtils.fitness(xInt, f, p);

                if (fit > pt.pbestFit) {
                    pt.pbestFit = fit;
                    System.arraycopy(pt.x, 0, pt.pbest, 0, n);
                }
                if (fit > gBestFit) {
                    gBestFit = fit;
                    gBestInt = xInt;
                    System.arraycopy(pt.x, 0, gBest, 0, n);
                }
            }
        }
        return gBestInt;
    }

    public static int[] scsoRefine(int[] start, FlowUtils.Flattened f, Graph<Node, QEdge> g, Params p,
                                   Random rnd, int iters, int swarmSize, double sigma) {
        int n = start.length;

        double[] ub = new double[n];
        for (int i=0;i<n;i++) ub[i] = Math.max(0, FlowUtils.pathBottleneckCap(f, i));

        double total = (360.0 * 361.0) / 2.0;
        double[] cdf = new double[360];
        double acc = 0.0;
        for (int i=1;i<=360;i++) {
            acc += i / total;
            cdf[i-1] = acc;
        }

        int popSize = Math.max(4, swarmSize);
        double[][] X = new double[popSize][n];

        int[] bestInt = start.clone();
        FlowUtils.repairToFeasible(bestInt, f, g);
        double bestFit = FlowUtils.fitness(bestInt, f, p);

        double[] best = new double[n];
        for (int d=0; d<n; d++) best[d] = bestInt[d];

        for (int i=0;i<popSize;i++) {
            for (int d=0; d<n; d++) {
                double val = start[d] + rnd.nextGaussian() * sigma;
                if (val < 0) val = 0;
                if (val > ub[d]) val = ub[d];
                X[i][d] = val;
            }
            int[] xInt = roundAndRepair(X[i], f, g, p, rnd);
            double fit = FlowUtils.fitness(xInt, f, p);
            if (fit > bestFit) {
                bestFit = fit;
                bestInt = xInt;
                System.arraycopy(X[i], 0, best, 0, n);
            }
        }

        final double ss = 2.0;

        for (int t=0; t<iters; t++) {
            double guides_r = ss - (ss * t / (double)iters);
            double[][] Xnew = new double[popSize][n];

            for (int i=0;i<popSize;i++) {
                double r = rnd.nextDouble() * guides_r;
                double R = (2.0 * guides_r) * rnd.nextDouble() - guides_r;

                for (int d=0; d<n; d++) {
                    int thetaDeg = rouletteAngle(rnd, cdf);
                    double theta = thetaDeg;

                    if (-1.0 <= R && R <= 1.0) {
                        double randPos = Math.abs(rnd.nextDouble() * best[d] - X[i][d]);
                        Xnew[i][d] = best[d] - r * randPos * Math.cos(theta);
                    } else {
                        int cp = rnd.nextInt(popSize);
                        Xnew[i][d] = r * (X[cp][d] - rnd.nextDouble() * X[i][d]);
                    }

                    if (Xnew[i][d] < 0.0) Xnew[i][d] = 0.0;
                    if (Xnew[i][d] > ub[d]) Xnew[i][d] = ub[d];
                }
            }

            for (int i=0;i<popSize;i++) {
                X[i] = Xnew[i];
                int[] xInt = roundAndRepair(X[i], f, g, p, rnd);
                double fit = FlowUtils.fitness(xInt, f, p);
                if (fit > bestFit) {
                    bestFit = fit;
                    bestInt = xInt;
                    System.arraycopy(X[i], 0, best, 0, n);
                }
            }
        }

        return bestInt;
    }

    public static int[] hbaRefine(int[] start, FlowUtils.Flattened f, Graph<Node, QEdge> g, Params p,
                                  Random rnd, int iters, int swarmSize, double sigma) {
        int n = start.length;

        double[] ub = new double[n];
        for (int i=0;i<n;i++) ub[i] = Math.max(0, FlowUtils.pathBottleneckCap(f, i));

        final double beta = 6.0;
        final double C = 2.0;
        final double EPS = 1e-12;
        final double alpha = C * Math.exp(-1.0);

        int popSize = Math.max(4, swarmSize);
        double[][] X = new double[popSize][n];
        double[] fit = new double[popSize];

        int[] bestInt = start.clone();
        FlowUtils.repairToFeasible(bestInt, f, g);
        double bestFit = FlowUtils.fitness(bestInt, f, p);

        double[] best = new double[n];
        for (int d=0; d<n; d++) best[d] = bestInt[d];

        for (int i=0;i<popSize;i++) {
            for (int d=0; d<n; d++) {
                double val = start[d] + rnd.nextGaussian() * sigma;
                if (val < 0) val = 0;
                if (val > ub[d]) val = ub[d];
                X[i][d] = val;
            }
            int[] xInt = roundAndRepair(X[i], f, g, p, rnd);
            fit[i] = FlowUtils.fitness(xInt, f, p);
            if (fit[i] > bestFit) {
                bestFit = fit[i];
                bestInt = xInt;
                System.arraycopy(X[i], 0, best, 0, n);
            }
        }

        for (int t=0; t<iters; t++) {
            double[] I = computeIntensity(best, X, rnd, EPS);

            for (int i=0;i<popSize;i++) {
                double F = rnd.nextBoolean() ? 1.0 : -1.0;

                double[] di = new double[n];
                for (int d=0; d<n; d++) di[d] = best[d] - X[i][d];

                double[] r3 = randVec(rnd, n);
                double[] r4 = randVec(rnd, n);
                double[] r5 = randVec(rnd, n);
                double[] r6 = randVec(rnd, n);
                double[] r7 = randVec(rnd, n);

                double[] xNew = new double[n];

                for (int d=0; d<n; d++) {
                    double osc = Math.abs(Math.cos(2.0*Math.PI*r4[d]) * (1.0 - Math.cos(2.0*Math.PI*r5[d])));
                    double temp1 = best[d] + F * beta * I[i] * best[d] + F * r3[d] * alpha * di[d] * osc;
                    double temp2 = best[d] + F * r7[d] * alpha * di[d];
                    xNew[d] = (r6[d] < 0.5) ? temp1 : temp2;

                    if (xNew[d] < 0.0) xNew[d] = 0.0;
                    if (xNew[d] > ub[d]) xNew[d] = ub[d];
                }

                int[] xIntNew = roundAndRepair(xNew, f, g, p, rnd);
                double fitNew = FlowUtils.fitness(xIntNew, f, p);

                if (fitNew > fit[i]) {
                    X[i] = xNew;
                    fit[i] = fitNew;

                    if (fitNew > bestFit) {
                        bestFit = fitNew;
                        bestInt = xIntNew;
                        System.arraycopy(xNew, 0, best, 0, n);
                    }
                }
            }
        }

        return bestInt;
    }

    private static int rouletteAngle(Random rnd, double[] cdf) {
        double r = rnd.nextDouble();
        for (int i=0;i<cdf.length;i++) if (r <= cdf[i]) return i+1;
        return 360;
    }

    private static int[] roundAndRepair(double[] x, FlowUtils.Flattened f,
                                    Graph<Node, QEdge> g, Params p, Random rnd) {
        int[] xi = new int[x.length];
        for (int i=0;i<x.length;i++) {
            int ub = (int)Math.round(Math.max(0.0, FlowUtils.pathBottleneckCap(f, i)));
            if (p.useSigmoidQuantization) {
                xi[i] = Quantizer.sigmoidQuantize(x[i], ub, rnd, p.sigmoidAlpha);
            } else {
                int v = (int)Math.round(x[i]);
                if (v < 0) v = 0;
                if (v > ub) v = ub;
                xi[i] = v;
            }
        }
        FlowUtils.repairToFeasible(xi, f, g);
        return xi;
    }

    private static double[] computeIntensity(double[] best, double[][] X, Random rnd, double EPS) {
        int size = X.length;
        int n = best.length;
        double[] di = new double[size];
        double[] si = new double[size];

        for (int i=0;i<size;i++) {
            di[i] = sq(normDiff(X[i], best, n) + EPS);
            double[] next = (i == size-1) ? X[0] : X[i+1];
            si[i] = sq(normDiff(X[i], next, n) + EPS);
        }

        double[] I = new double[size];
        for (int i=0;i<size;i++) {
            double r2 = rnd.nextDouble();
            I[i] = r2 * si[i] / (4.0 * Math.PI * di[i]);
        }
        return I;
    }

    private static double normDiff(double[] a, double[] b, int n) {
        double s=0;
        for (int i=0;i<n;i++) {
            double d=a[i]-b[i];
            s += d*d;
        }
        return Math.sqrt(s);
    }
    private static double sq(double x) { return x*x; }

    private static double[] randVec(Random rnd, int n) {
        double[] v = new double[n];
        for (int i=0;i<n;i++) v[i] = rnd.nextDouble();
        return v;
    }
}
