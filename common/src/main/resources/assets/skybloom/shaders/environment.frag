#version 150 core
in vec2 uv;
out vec4 color;
uniform sampler2D sceneDepth, colortex3, colortex11, colortex12, depthtex1;
uniform sampler2D waterMap, mirrorImage;
uniform bool hasWater, hasMirror, hasClouds, hasWaves;
uniform vec3 eye, source;
uniform mat4 inverseClip;
uniform float plane, flash, gainExponent;
uniform float reflectionBrightness, groundRadius, cloudCos;
uniform vec3 tint;
uniform int crackerCount;
uniform vec4 crackers[4];
uniform bool modulate;

vec3 reflected(vec3 p, float depth) {
    if (!hasMirror || depth >= texelFetch(depthtex1,ivec2(gl_FragCoord.xy),0).x) return vec3(0);
    ivec2 cell = ivec2(floor(eye.xz + p.xz));
    if (any(lessThan(cell,ivec2(0))) || any(greaterThanEqual(cell,textureSize(waterMap,0)))) return vec3(0);
    float surface = texelFetch(waterMap,cell,0).r;
    if (abs(surface-plane) > 0.5 || abs(p.y+eye.y-surface) > 0.23) return vec3(0);
    vec2 wave = vec2(0);
    if (hasWaves) {
        vec4 raw = texelFetch(colortex3,ivec2(gl_FragCoord.xy),0);
        if (any(greaterThan(raw,vec4(0)))) {
            vec2 weights = vec2(1,256) / 257.0;
            wave = vec2(dot(raw.xy,weights),dot(raw.zw,weights))*2.0-1.0;
        }
    }
    vec2 coord = uv + clamp(wave,vec2(-.3),vec2(.3))*vec2(.078,.19);
    if (any(lessThan(coord,vec2(.001))) || any(greaterThan(coord,vec2(.999)))) return vec3(0);
    vec2 stepUV = vec2(0,1.28)/vec2(textureSize(mirrorImage,0));
    vec3 light = vec3(0);
    for(int j=-3;j<=3;j++) light += textureLod(mirrorImage,coord+float(j)*stepUV,0).rgb * (4.0-abs(float(j)))/16.0;
    float fresnel = pow(1.0-clamp(-normalize(p).y,0.0,1.0),5.0);
    return light*(.14+.48*fresnel)*reflectionBrightness;
}
void main(){
    float d=texelFetch(sceneDepth,ivec2(gl_FragCoord.xy),0).r;
    vec4 q=inverseClip*vec4(uv*2.0-1.0,d*2.0-1.0,1.0);
    vec3 p=q.xyz/q.w;
    vec3 result=vec3(0);
    vec3 normal=cross(dFdx(p),dFdy(p));
    if(d<1.0){
        if (!modulate) result=reflected(p,d);
        if(crackerCount>0){
            float peak=0.;
            vec3 n=normal*inversesqrt(max(1e-18,dot(normal,normal)));
            if(dot(n,p)>0.) n=-n;
            for(int i=0;i<crackerCount;i++){
                vec3 offset=crackers[i].xyz-p;
                float d2=dot(offset,offset);
                float fade=max(0.,1.-d2/(groundRadius*groundRadius));
                float facing=max(0.,dot(n,offset)*inversesqrt(max(.0001,d2)));
                peak=max(peak,crackers[i].w*fade*fade*(.35+.65*facing));
            }
            float surface=hasWater && d < texelFetch(depthtex1,ivec2(gl_FragCoord.xy),0).x ? .28 : 1.;
            result+=tint*peak*surface*(modulate ? 10. : .045);
        } else if(flash>0.0){
            vec3 delta=source-p;
            float dist=length(delta);
            vec3 n=normal*inversesqrt(max(1e-18,dot(normal,normal)));
            if(dot(n,p)>0.0) n=-n;
            float diffuse=max(0.0,dot(n,delta/max(dist,.01)));
            float attenuation=groundRadius<=0. ? 0. : (1.-smoothstep(groundRadius*(25./165.),groundRadius,dist))/(1.+dist*dist*.00015);
            float surface = hasWater && d < texelFetch(depthtex1,ivec2(gl_FragCoord.xy),0).x ? .28 : 1.;
            result+=tint*flash*diffuse*attenuation*surface*(modulate ? 10. : .045);
        }
    } else if(hasClouds && flash>0.0 && cloudCos<1.){
        vec4 cloud=textureLod(colortex11,uv,0);
        vec3 data=textureLod(colortex12,uv,0).rgb;
        float opacity=clamp(1.-cloud.a,0.,1.);
        float lobe=smoothstep(cloudCos,1.,dot(normalize(p),normalize(source)));
        float scatter=opacity*.35+clamp(data.z,0.,1.)*.65;
        scatter*=smoothstep(0.015,.19,normalize(p).y);
        result+=tint*flash*lobe*lobe*scatter*(modulate ? 6.0 : .15);
    }
    // Each modulating pass multiplies the scene by (1 + result).
    // Share this gain across flashes without attenuating the additive reflection.
    if (modulate && gainExponent < 1.0)
        result=pow(vec3(1.0)+max(result,vec3(0.0)),vec3(gainExponent))-vec3(1.0);
    if (any(isnan(result)) || any(isinf(result))) result=vec3(0.0);
    color=vec4(result,0);
}


