#version 150

uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform vec2 DepthProjection;
uniform vec4 Frame; // pixel width, height, elapsed ticks, blade count
uniform float Pigments[120]; // RGB per projected blade
uniform float Strengths[40];
uniform float Cuts[280]; // normal.xy, offset, length, start along tangent, reciprocal endpoint depths
out vec4 fragColor;

float hash(float n) {
    return fract(sin(n * 17.137 + 0.53) * 4375.13);
}

void main() {
    vec2 uv = gl_FragCoord.xy / Frame.xy;
    float z = texture(Sampler1, uv).r * 2.0 - 1.0;
    float sceneInvZ = (z + DepthProjection.x) / DepthProjection.y;
    vec2 p = (gl_FragCoord.xy - 0.5 * Frame.xy) / Frame.y;
    float t = Frame.z;
    float intensity = smoothstep(0.0, 1.7, t) * (1.0 - smoothstep(8.0, 14.0, t));
    float burst = exp(-1.7 * (t - 7.3) * (t - 7.3));
    float scatter = smoothstep(6.7, 10.0, t);
    vec2 shift = vec2(0.0);
    float shard = 0.0;
    float strongest = 0.0;
    float core = 0.0, totalStrength = 0.0;
    vec3 halo = vec3(0.0), burstColor = vec3(0.0);
    float px = max(0.00072, 0.82 / Frame.y);

    for (int i = 0; i < int(Frame.w); ++i) {
        int j = i * 7;
        float strength = Strengths[i];
        strongest = max(strongest, strength);
        vec3 pigment = vec3(Pigments[i*3], Pigments[i*3+1], Pigments[i*3+2]);
        burstColor += strength * pigment;
        totalStrength += strength;
        vec2 n = vec2(Cuts[j], Cuts[j+1]);
        vec2 tangent = vec2(n.y, -n.x);
        float d = dot(p, n) - Cuts[j+2];
        float span = Cuts[j+3];
        float along = dot(p, tangent) - Cuts[j+4];
        float u = clamp(along / span, 0.0, 1.0);
        float invZ = mix(Cuts[j+5], Cuts[j+6], u);
        if (sceneInvZ > invZ * 1.008) continue;
        // Only the side and foreground occlusion can change a cut's translation.
        // Using interpolated depth for motion would shear a receding cut.
        float seed = hash(float(i));
        float delay = t - 0.25 - 1.3 * seed;
        float midInvZ = 0.5 * (Cuts[j+5] + Cuts[j+6]);
        float motionAge = delay - 0.75 * smoothstep(0.06, 0.45, midInvZ);
        float open = strength * smoothstep(0.2, 2.5, motionAge) * (1.0 - smoothstep(9.0, 14.0, t));
        float power = min(span, 1.0) * sqrt(clamp(5.5 * midInvZ, 0.35, 2.6));
        float movement = (d < 0.0 ? -1.0 : 1.0) * open * power;
        shift += movement * (tangent * (seed - 0.5) * 0.057 - n * 0.009);
        shard += movement * seed;

        // The luminous stroke retains its finite length and perspective.
        float ends = min(along, span - along);
        if (ends <= 0.0 || abs(d) > 0.52) continue;
        float perspective = clamp(5.5 * invZ, 0.35, 2.6);
        float tip = smoothstep(0.0, min(span * 0.16, 0.12), ends);
        float age = delay - 0.75 * smoothstep(0.06, 0.45, invZ);
        // Move at a constant world-space fraction even for a cut pointing toward the camera.
        float travel = u * Cuts[j+6] / invZ;
        float reach = smoothstep(0.0, 1.6, age);
        float sweep = smoothstep(-0.08, 0.08, reach - travel);
        float opacity = strength * tip * sweep * min(1.0, 0.4 + 0.6 * perspective) * smoothstep(0.0, 0.55, age) *
                        (1.0 - smoothstep(6.6, 10.5 + seed, t));
        float width = px * (0.35 + perspective * (0.48 + 0.35 * tip + 0.7 * burst));
        float dist = abs(d) / width;
        float taper = 0.5 + 0.5 * cos(along * 3.6 + seed * 6.28);
        core += opacity * (1.0 - smoothstep(0.15, 1.3, dist)) * (0.46 + 0.64 * taper);
        halo += pigment * opacity * (0.55 * exp(-dist * 0.35) + 0.11 * exp(-dist * 0.055));
        float glint = min(abs(travel - reach), abs(u - seed) + 0.05 * abs(t - 7.3));
        halo += pigment * 0.8 * opacity * exp(-glint * 38.0 - abs(d) * 115.0);
    }

    shift *= (1.0 + 1.5 * scatter) / sqrt(max(1.0, Frame.w * 0.38));
    // Translate in whole pixels. Exposed screen edges reveal a dark gap, never reflected scenery.
    ivec2 delta = ivec2(round(clamp(shift, vec2(-0.06), vec2(0.06)) * Frame.y));
    ivec2 source = ivec2(gl_FragCoord.xy) + delta;
    vec3 scene = vec3(0.012, 0.014, 0.021);
    if (all(greaterThanEqual(source, ivec2(0))) && all(lessThan(source, ivec2(Frame.xy))))
        scene = texelFetch(Sampler0, source, 0).rgb;
    float light = dot(scene, vec3(0.2126, 0.7152, 0.0722));
    vec3 steel = mix(scene, light * vec3(0.75, 0.87, 1.04), 0.82);
    float vignette = 1.0 - 0.55 * dot(uv - 0.5, uv - 0.5);
    vec3 base = mix(scene, steel * (0.65 + 0.13 * sin(shard * 5.2)) * vignette, intensity * strongest);
    vec3 glow = vec3(core) + halo + 0.12 * burst * strongest * burstColor / max(totalStrength, 0.001);
    fragColor = vec4(base + glow, 1.0);
}
