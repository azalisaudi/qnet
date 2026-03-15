package qnet.routing;

public class Purification {

    /** Ported from Python PurificationNum(edge_fid, fid_th). */
    public static int purificationNum(double edgeFid, double fidTh) {
        int mm = 0;
        double pSucProd = 1.0;
        for (int i=0;i<50;i++) {
            if (edgeFid < fidTh) {
                double pSuc = (edgeFid*edgeFid + (1-edgeFid)*(1-edgeFid));
                pSucProd *= pSuc;
                edgeFid = (edgeFid*edgeFid) / pSuc;
                mm += 1;
            }
        }
        double needPairs = Math.pow(2.0, mm) / pSucProd;
        return (int)Math.round(needPairs);
    }
}
