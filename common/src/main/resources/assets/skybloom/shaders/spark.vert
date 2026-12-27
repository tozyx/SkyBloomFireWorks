#version 150 core
in vec4 startSize;
in vec4 endEnergy;
in float packedColor;
uniform float viewportHeight;
uniform mat4 view;
uniform mat4 projection;
out vec3 light;
out vec2 tile;
flat out int isPoint;
out float opacity;
uniform bool smokePass;
uniform bool hdr;
void main() {
    vec2 corner = vec2(gl_VertexID & 1, gl_VertexID >> 1) * 2.0 - 1.0;
    vec4 a = view * vec4(startSize.xyz, 1.0);
    vec4 b = view * vec4(endEnergy.xyz, 1.0);
    vec2 delta = b.xy - a.xy;
    float width = startSize.w;
    isPoint = all(equal(startSize.xyz, endEnergy.xyz)) && !smokePass ? 1 : 0;
    if (isPoint == 1) width *= 0.82;
    if (dot(delta, delta) < 1e-9) {
        a.xy += corner * width;
    } else {
        // Keep thin strands connected at distance.
        width = max(width, 1.18 * abs(a.z) / (viewportHeight * abs(projection[1][1])));
        vec2 axis = normalize(delta);
        vec2 normal = vec2(-axis.y, axis.x);
        a = corner.x < 0.0 ? a : b;
        a.xy += (normal * corner.y + axis * corner.x * 0.32) * width;
    }
    bool paintedSmoke = smokePass && packedColor < 0.0;
    int col = paintedSmoke ? -1 - int(packedColor) : int(packedColor);
    tile = corner;
    opacity = endEnergy.w;
    vec3 rgb = vec3((col >> 16) & 255, (col >> 8) & 255, col & 255) / 255.0;
    if (hdr) {
        // Photon 1.4 uses linear Rec.2020 primaries. GLSL matrices are column-major.
        const mat3 to2020 = mat3(0.627404, 0.069097, 0.016391,
                                 0.329283, 0.919540, 0.088013,
                                 0.043313, 0.011363, 0.895596);
        vec3 linear = to2020 * pow(rgb, vec3(2.2));
        light = linear * (smokePass ? (paintedSmoke ? 0.20 : 0.04) : 8.0 * endEnergy.w);
    } else {
        light = rgb * (smokePass ? 1.0 : endEnergy.w);
    }
    gl_Position = projection * a;
}
