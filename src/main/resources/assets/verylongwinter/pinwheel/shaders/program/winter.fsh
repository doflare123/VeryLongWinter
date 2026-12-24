#include verylongwinter:grade
uniform sampler2D LightDelta;

// Bilinear reconstruction with a depth test so light cannot bleed across silhouettes.
vec3 lightingAt(vec2 uv, float depth) {
    ivec2 extent = textureSize(LightDelta, 0);
    vec2 pixel = uv * vec2(extent) - 0.5;
    ivec2 corner = ivec2(floor(pixel));
    vec2 f = fract(pixel);
    vec4 sum = vec4(0.0);
    float tolerance = max(0.00004, (1.0 - depth) * 0.12);
    for (int i = 0; i < 4; ++i) {
        ivec2 offset = ivec2(i & 1, i >> 1);
        vec4 tap = texelFetch(LightDelta, clamp(corner + offset, ivec2(0), extent - 1), 0);
        vec2 w = mix(1.0 - f, f, vec2(offset));
        float matchDepth = 1.0 - smoothstep(tolerance, tolerance * 2.0, abs(tap.a - (1.0 - depth)));
        sum += vec4(tap.rgb, 1.0) * (w.x * w.y * matchDepth);
    }
    return sum.rgb / max(sum.a, 0.08);
}
uniform sampler2D DiffuseSampler0;
uniform sampler2D DiffuseDepthSampler;
in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec4 scene = texture(DiffuseSampler0, texCoord);
    vec3 rgb = scene.rgb;
    vec2 p = texCoord * 2.0 - 1.0;
    float vignette = 1.0 - 0.135 * smoothstep(0.32, 1.9, dot(p, p));
    float depth = texture(DiffuseDepthSampler, texCoord).r;
    vec3 graded = winterGrade(rgb);
    graded += lightingAt(texCoord, depth);
    fragColor = vec4(graded * vignette, scene.a);
    gl_FragDepth = depth;
}
