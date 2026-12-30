#version 150 core
uniform sampler2D sceneDepth;
uniform mat4 inverseClip;
uniform vec3 source;
uniform float intensity;
uniform float cloudY;
uniform vec3 tint;
uniform int crackerCount;
uniform vec4 crackers[4];
uniform float groundRadius, cloudCos;
in vec2 uv;
out vec4 color;
void main() {
    float depth = texture(sceneDepth, uv).r;
    if (depth >= 1.0) discard;
    vec4 p = inverseClip * vec4(uv * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    vec3 pos = p.xyz / p.w;
    vec3 delta = pos - source;
    bool cloud = abs(pos.y - cloudY) < 7.0;
    float falloff = 0.0;
    if (crackerCount>0) {
        for (int i=0;i<crackerCount;i++) {
            vec3 offset=crackers[i].xyz-pos;
            float fade=max(0.,1.-dot(offset,offset)/(groundRadius*groundRadius));
            falloff=max(falloff,crackers[i].w*fade*fade);
        }
        if (falloff<=0.) discard;
        cloud=false;
    } else if (cloud && cloudCos < 1.0) {
        float lobe = smoothstep(cloudCos,1.,dot(normalize(pos),normalize(source)));
        falloff = lobe*lobe;
    } else if (!cloud && groundRadius > 0.0) {
        falloff = 1.0-smoothstep(groundRadius*(25./165.),groundRadius,length(delta));
    }
    float amount = intensity * falloff;
    // Use the existing surface color as the blend multiplier, preserving terrain detail.
    color = vec4(tint * amount, amount * (cloud ? .31 : .17));
}
