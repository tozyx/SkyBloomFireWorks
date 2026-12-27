#version 150 core
in vec3 light;
in vec2 tile;
flat in int isPoint;
in float opacity;
uniform bool smokePass;
out vec4 color;
void main() {
    if (smokePass) {
        vec2 cell = floor(tile * 4.0) + 0.5;
        float r = dot(cell, cell);
        if (r > 15.0 || (cell.x > 2.0 && cell.y < -1.0)) discard;
        float shade = cell.y < -1.0 ? .70 : (cell.y > 1.0 ? 1.0 : .86);
        color = vec4(light * shade, opacity * (r > 9.0 ? .54 : 1.0));
    } else if (isPoint == 1) {
        // Five pixel sprite with a small hot core. Fade to area coverage at distance.
        vec2 cell = floor(abs(tile) * 2.5 + 0.5);
        float r2 = dot(cell, cell);
        float mask = r2 < 0.5 ? 1.0 : r2 < 1.5 ? 0.82 : r2 < 3.0 ? 0.46 : r2 < 4.5 ? 0.24 : 0.0;
        float pixel = fwidth(tile.x);
        float coverage = mix(mask, 0.53, smoothstep(0.6, 1.45, pixel));
        color = vec4(light * coverage, 0.0);
    } else {
        color = vec4(light, 0.0);
    }
}
