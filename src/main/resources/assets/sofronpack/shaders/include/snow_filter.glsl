// 0 outside the upper four layers, 4 immediately below the snow.
float sofronSnowWeight(uint layer) {
    const float weights[5] = float[5](0.0, 0.08, 0.17, 0.25, 0.33);
    return weights[min(layer, 4u)];
}
