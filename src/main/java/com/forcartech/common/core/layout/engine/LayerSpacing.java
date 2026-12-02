package com.forcartech.common.core.layout.engine;

/** 按跨层支路数量预留通道，稀疏区域压紧，密集区域增加走线及标签空间。 */
public final class LayerSpacing {
    private LayerSpacing() { }

    public static double gap(double layerHeight, int channels) {
        double clearance = Math.max(80, Math.min(160, LayoutConstants.PAD_RATIO * layerHeight));
        return Math.ceil((clearance + Math.max(0, channels - 1) * 12) / LayoutConstants.GRID_STEP)
                * LayoutConstants.GRID_STEP;
    }
}
