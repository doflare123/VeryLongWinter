vec3 winterGrade(vec3 rgb) {
    float luma = dot(rgb, vec3(0.2126, 0.7152, 0.0722));
    // Keep lamplight and fire warm, even against a low-saturation landscape.
    float amber = smoothstep(0.09, 0.42, rgb.r - rgb.b) * smoothstep(0.15, 0.55, rgb.r);
    vec3 cold = mix(vec3(luma), rgb, 0.54) * vec3(0.85, 0.94, 1.01);
    cold += vec3(0.014, 0.026, 0.046) * (1.0 - luma);
    return mix(cold, rgb, amber);
}
