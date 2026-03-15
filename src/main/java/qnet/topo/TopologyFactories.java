package qnet.topo;

import qnet.config.Params;

public class TopologyFactories {
    public static TopologyFactory fromParams(Params p) {
        return switch (p.topology) {
            case GRID -> new GridTopology(p.gridWidth, p.gridDiagonal);
            case ER -> new ErTopology(p.erN, p.erP, p.seed);
            case RGG -> new RggTopology(p.rggN, p.rggR, p.seed);
            case WAXMAN -> new WaxmanTopology(p.waxmanN, p.waxmanAlpha, p.waxmanBeta, p.seed);
            case BA -> new BaTopology(p.baN, p.baM0, p.baM, p.seed);
        };
    }
}
