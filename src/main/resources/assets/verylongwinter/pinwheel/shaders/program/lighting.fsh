#include verylongwinter:river
#include verylongwinter:grade
uniform mat4 ClipToLocal;

uniform int LightCount;
uniform vec4 LampPos[24];
uniform vec4 LampColor[24];
uniform ivec4 SolidRows[128];
uniform vec3 GridEye;
uniform vec2 FogBounds;
uniform vec2 SnowOffset;

// Traverse the blocks between the visible surface and the emitter. Stop at
// the emitter's own cell, including for full cubes such as redstone lamps.
bool blocked(vec3 start, vec3 lamp) {
    vec3 a = start + GridEye;
    vec3 delta = lamp - start;
    ivec3 cell = ivec3(floor(a));
    ivec3 target = ivec3(floor(lamp + GridEye));
    ivec3 stepDir = ivec3(sign(delta));
    vec3 stride = 1.0 / max(abs(delta), vec3(0.00001));
    vec3 edge = mix(fract(a), 1.0 - fract(a), greaterThan(delta, vec3(0.0))) * stride;
    for (int j = 0; j < 15; ++j) {
        if (all(equal(cell, target))) return false;
        if (any(lessThan(cell, ivec3(0))) || any(greaterThanEqual(cell, ivec3(32,16,32)))) return false;
        int row = cell.y * 32 + cell.z;
        if ((SolidRows[row >> 2][row & 3] & (1 << cell.x)) != 0) return true;
        int axis = edge.x < edge.y ? 0 : 1;
        if (edge.z < edge[axis]) axis = 2;
        cell[axis] += stepDir[axis];
        edge[axis] += stride[axis];
    }
    return false;
}

// Sample the emitter area for nearby receivers. The far tail uses a single ray.
float visibility(vec3 start, vec3 lamp, float range, float weight) {
    if (weight < 0.045) return blocked(start, lamp) ? 0.0 : 1.0;
    float spread = range > 7.0 ? 0.28 : 0.13;
    vec3 a = vec3(spread, spread, spread);
    vec3 b = vec3(-spread, spread, spread);
    float lit = blocked(start, lamp + a) ? 0.0 : 0.25;
    lit += blocked(start, lamp - a) ? 0.0 : 0.25;
    lit += blocked(start, lamp + b) ? 0.0 : 0.25;
    lit += blocked(start, lamp - b) ? 0.0 : 0.25;
    return lit;
}

vec3 illuminate(vec3 base, vec3 surface) {
    vec3 ray = normalize(surface);
    vec3 normal = normalize(cross(dFdx(surface), dFdy(surface)));
    float distanceToSurface = length(surface);
    float fogLength = max(1.0, FogBounds.y - FogBounds.x);
    float transmission = 1.0 - smoothstep(FogBounds.x, FogBounds.y + 0.35 * fogLength, distanceToSurface);
    bool face = Submerged != 0 ? normal.y < -0.94 && ray.y > 0.0 : normal.y > 0.94 && ray.y < 0.0;
    int kind = face ? riverType(surface + GridEye) : 0;
    vec3 ripple = vec3(0,1,0);
    float river = 0.0;
    if (kind != 0) {
        river = transmission * (1.0 - smoothstep(10.0,14.0,distanceToSurface));
        vec3 material = riverColor(base, ray, surface.xz + RiverView.xy, kind, ripple);
        if (Submerged != 0) material *= vec3(0.60,0.82,0.86);
        base = mix(base, material, river);
    }
    vec3 diffuse = vec3(0.0);
    vec3 glow = vec3(0.0);
    // The occlusion grid still treats pressed snow as a full cube. Start
    // upward-facing floor rays just above its rim, keeping the real depth for shading.
    vec3 shadowStart = surface + normal * 0.025;
    float belowRim = 1.0 - fract(surface.y + GridEye.y);
    // Beveled sides span fractional pixel heights. A landing can depress a
    // full-height stack of layers by twelve pixels, including its visual cap.
    if (normal.y > 0.08 && belowRim <= 0.753) {
        ivec3 cell = ivec3(floor(surface + GridEye));
        if (all(greaterThanEqual(cell, ivec3(0))) && all(lessThan(cell, ivec3(32,16,32)))) {
            int row = cell.y * 32 + cell.z;
            if ((SolidRows[row >> 2][row & 3] & (1 << cell.x)) != 0)
                shadowStart = surface + vec3(0.0, belowRim + 0.025, 0.0);
        }
    }
    for (int i = 0; i < LightCount; i++) {
        vec3 lamp = LampPos[i].xyz;
        vec3 color = LampColor[i].rgb;
        float range = LampPos[i].w;
        float lampDistance = length(lamp);
        float strength = 1.0 - smoothstep(10.0, 15.0, lampDistance);
        float along = dot(lamp, ray);
        float size = LampColor[i].w;
        if (size != 0.0 && along > 0.0 && along < distanceToSurface + 0.65) {
            bool glass = size < 0.0;
            float opticalDepth = max(0.0, lampDistance - FogBounds.x) / fogLength;
            vec3 offset = lamp - along * ray;
            float d2 = dot(offset, offset);
            float radius = abs(size) * (glass ? 1.35 : 1.0);
            float fadeOut = (1.0 - smoothstep(21.0, 28.0, lampDistance))
                          * (1.0 - smoothstep(0.18, 0.65, along - distanceToSurface));
            float d = d2 / (radius * radius);
            float direct = (0.62 * exp(-4.0 * d) + (glass ? 0.19 : 0.09) * exp(-0.45 * d))
                         * exp(-1.25 * opticalDepth);
            float scatter = 0.0;
            float gust = RiverView.w;
            float reach = range * (0.42 + 0.34 * gust);
            if (Submerged == 0 && d2 < reach * reach && distanceToSurface > FogBounds.x) {
                // Integrate 1/(r² + source width²) along the visible part of the ray.
                // The clear foreground under a roof contributes no blowing snow.
                float halfChord = sqrt(reach * reach - d2);
                float lo = max(-halfChord, FogBounds.x - along);
                float hi = min(halfChord, distanceToSurface - along);
                if (hi > lo) {
                    float width = radius + 0.18 + 0.32 * gust;
                    float h = sqrt(d2 + width * width);
                    float integral = (atan(hi / h) - atan(lo / h)) / h;
                    vec3 p = ray * (along + clamp(0.0, lo, hi));
                    float snow = iceNoise((p.xz + SnowOffset) * 0.68 + p.y * vec2(1.4, -0.8));
                    float density = (0.055 + 0.15 * gust) * (1.0 + gust * (snow - 0.5) * 0.85);
                    scatter = integral * density * (1.0 - smoothstep(0.0, reach * reach, d2))
                            * exp(-0.49 * opticalDepth);
                }
            }
            glow += color * fadeOut * (direct + scatter);
        }
        if (strength == 0.0 || transmission == 0.0) continue;
        vec3 toLamp = lamp - surface;
        float dist = length(toLamp);
        if (dist >= range) continue;
        float incidence = max(dot(normal, toLamp / max(dist, 0.001)), 0.0);
        float fade = 1.0 - dist / range;
        float weight = transmission * strength * incidence * fade * fade;
        if (weight < 0.002) continue;
        float lit = visibility(shadowStart, lamp, range, weight);
        diffuse += color * weight * lit * (1.0 - river * (kind == 1 ? 0.86 : 0.36));
        if (Submerged == 0 && river > 0.0 && lit > 0.0) {
            vec3 halfway = normalize(toLamp / max(dist,0.001) - ray);
            float spec = pow(max(dot(halfway, ripple), 0.0), kind == 1 ? 96.0 : 42.0);
            glow += color * river * strength * lit * spec * fade * (kind == 1 ? 2.4 : 0.52);
        }
    }
    // The vanilla lightmap already contributes neutral light on snow.
    base *= exp(-0.49 * (vec3(max(diffuse.r, diffuse.b)) - diffuse));
    vec3 litColor = base + (1.0 - base) * (1.0 - exp(-diffuse * (0.18 + base * 2.8) - glow * 1.6));
    return Submerged != 0 ? underwater(litColor, surface, normal, kind >= 2) : litColor;
}

uniform sampler2D DiffuseSampler0;
uniform sampler2D DiffuseDepthSampler;
in vec2 texCoord;
out vec4 fragColor;

// Store only the change in radiance. Keep the world texture and its edges full resolution.
void main() {
    float depth = texture(DiffuseDepthSampler, texCoord).r;
    vec4 local = ClipToLocal * (vec4(texCoord, depth, 1.0) * 2.0 - 1.0);
    vec3 surface = local.xyz / local.w;
    vec3 base = winterGrade(texture(DiffuseSampler0, texCoord).rgb);
    vec3 delta = (LightCount > 0 || HasRiver != 0 || Submerged != 0) ? illuminate(base, surface) - base : vec3(0.0);
    fragColor = vec4(delta, 1.0 - depth);
}
