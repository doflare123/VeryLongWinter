uniform int HasRiver;
uniform int Submerged;
uniform ivec4 RiverCells[64];
uniform vec4 RiverView; // world XZ, time, gust

int riverType(vec3 grid) {
    if (HasRiver == 0 || any(lessThan(grid.xz, vec2(0))) || any(greaterThanEqual(grid.xz, vec2(32)))) return 0;
    int index = int(grid.z) * 32 + int(grid.x);
    int cell = (RiverCells[index >> 4][(index >> 2) & 3] >> ((index & 3) * 8)) & 255;
    int kind = cell >> 4;
    float belowTop = float((cell & 15) + 1) - grid.y;
    if (Submerged != 0 && kind >= 2 && abs(belowTop - 1.0) < 0.14) return kind;
    if (kind == 1) return belowTop > 0.015 && belowTop < 0.26 ? 1 : 0;
    return abs(belowTop) < 0.012 ? kind : 0;
}

vec2 grain(vec2 p) {
    vec3 q = fract(p.xyx * vec3(0.1031, 0.1030, 0.0973));
    q += dot(q, q.yzx + 33.33);
    return fract((q.xx + q.yz) * q.zy);
}

float iceNoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f*f*(3.0-2.0*f);
    return mix(mix(grain(i).x, grain(i+vec2(1,0)).x, f.x),
               mix(grain(i+vec2(0,1)).x, grain(i+1.0).x, f.x), f.y);
}

vec3 riverColor(vec3 base, vec3 ray, vec2 p, int kind, out vec3 ripple) {
    float grazing = pow(1.0 - clamp(-ray.y, 0.0, 1.0), 3.0);
    float light = dot(base, vec3(0.3,0.6,0.1));
    float cloud = iceNoise(p * 0.82);
    float fine = iceNoise(p * 8.3);
    ripple = vec3(0,1,0);
    if (kind == 1) {
        float t = RiverView.z;
        float a = sin(dot(p,vec2(3.2,17.4)) + t*2.7 + 4.0*cloud);
        float b = sin(dot(p,vec2(9.7,-23.6)) - t*3.3 + 2.4*fine);
        float c = iceNoise(p*vec2(3.0,12.0) - vec2(t*0.5,t*1.1)) - 0.5;
        ripple = normalize(vec3(0.32*a + c, 5.0, b*0.42 + a*0.48 + c) * vec3(0.6+RiverView.w,1,0.6+RiverView.w));
        float shimmer = pow(clamp(1.0 + dot(ray,ripple),0.0,1.0),4.0);
        return vec3(0.015,0.043,0.068) + base * 0.23 + vec3(0.2,0.32,0.41) * (0.08 + 0.72*shimmer + 0.12*c);
    }
    vec3 tint = kind == 4 ? vec3(0.13,0.34,0.56) : kind == 3 ? vec3(0.39,0.52,0.64) : vec3(0.24,0.39,0.50);
    float frost = smoothstep(0.46,0.94,cloud*0.64 + fine*0.23 + iceNoise(p*2.3)*0.27);
    vec3 ice = tint * (0.36 + light*0.45) + base*0.14;
    ice += tint * (0.27*frost + 0.13*grazing + 0.06*(fine-0.5));
    return ice;
}

// Small ripples refract the overhead light. Projection in world coordinates
// keeps the moving caustic pattern attached to the bed as the player turns.
vec3 underwater(vec3 color, vec3 surface, vec3 normal, bool iceCeiling) {
    float distanceInWater = length(surface);
    vec3 ray = normalize(surface);
    vec2 p = surface.xz + RiverView.xy;
    float time = RiverView.z;
    float up = max(0.0,ray.y);
    float nearField = 1.0 - smoothstep(1.0,12.0,distanceInWater);
    vec3 mist = vec3(0.024,0.101,0.131) + vec3(0.073,0.16,0.178) * up * up;
    vec3 transmission = exp(-vec3(0.29,0.13,0.112)*distanceInWater);
    float light = dot(color,vec3(0.28,0.52,0.20));
    vec3 detail = mix(color,light*vec3(0.68,1.14,1.20),0.55);
    if (nearField > 0.0 && !iceCeiling) {
        float a = iceNoise(p*1.35 + vec2(time*0.18,time*0.07));
        float b = iceNoise(p*2.9 - vec2(time*0.09,time*0.16));
        float caustic = 1.0-smoothstep(0.0,0.066,abs(a + 0.58*b - 0.79));
        float bed = max(0.0,normal.y);
        float sky = max(0.0,-normal.y)*up;
        float wave = sin(17.0*p.y + 3.2*p.x + time*2.2 + 5.2*b);
        float glint = pow(max(0.0,0.55*a + 0.45*wave),3.0);
        detail *= 1.46;
        detail += vec3(0.068,0.20,0.23) * nearField *
                  (0.18 + (0.22 + 0.56*caustic)*bed + (0.12 + 0.40*a + 1.05*glint)*sky);
    }
    vec2 shaft = RiverView.xy + ray.xz*4.0 - vec2(ray.y,0.38*ray.y);
    float scatter = iceNoise(shaft*1.7 + 0.07*time) * iceNoise(shaft*4.2 - 0.05*time);
    return mix(mist,detail,transmission) + vec3(0.033,0.091,0.10)*
        (up*up*nearField + scatter*smoothstep(0.5,5.0,distanceInWater));
}
