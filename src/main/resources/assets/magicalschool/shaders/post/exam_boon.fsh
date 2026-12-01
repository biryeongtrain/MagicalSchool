#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D InSampler;
layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

layout(std140) uniform BoonConfig {
    vec4 Tint;  // RGB and maximum contribution
    vec4 Shape; // motif, rim radius, rim width, edge weight
};

void main() {
    vec4 scene = texture(InSampler, texCoord);
    vec2 point = texCoord * 2.0 - 1.0;
    vec2 axis = abs(point);
    float radius = length(point);
    float angle = atan(point.y, point.x + 0.00001);
    float motif = Shape.x;
    float rim = radius;
    float detail = 0.0;

    if (motif < 0.5) { // Warm tongues along the sidewalls
        rim += 0.07 * sin(angle * 9.0 + radius * 10.0);
        detail = 0.36 * axis.x * axis.x;
    } else if (motif < 1.5) { // Frosted, faceted corners
        rim += 0.055 * cos(angle * 8.0);
        detail = smoothstep(0.30, 0.78, min(axis.x, axis.y)) * 0.55;
    } else if (motif < 2.5) { // Broad strata across the bottom
        rim = length(vec2(point.x * 0.80, point.y));
        detail = smoothstep(0.35, 0.95, -point.y) * 0.62;
    } else if (motif < 3.5) { // Broken arcs of lightning
        rim += 0.07 * abs(sin(angle * 6.0 + radius * 5.0));
        detail = pow(abs(cos(angle * 5.0)), 8.0) * 0.48;
    } else if (motif < 4.5) { // Inward spiral
        rim += 0.11 * sin(angle * 3.0 + radius * 10.0);
    } else if (motif < 5.5) { // Soft rays of light
        detail = pow(abs(cos(angle * 4.0)), 6.0) * 0.36;
    } else if (motif > 6.5) { // Double-edged ward
        rim = max(axis.x, axis.y) + 0.13 * min(axis.x, axis.y);
        detail = 0.48 * (1.0 - smoothstep(0.0, 0.08, abs(rim - 0.98)));
    }

    float quietCenter = smoothstep(0.52, 0.76, max(axis.x, axis.y));
    float edge = smoothstep(0.72, 1.10, radius) * 0.42 * Shape.w;
    float crest = 1.0 - smoothstep(0.0, Shape.z * 2.0, abs(rim - Shape.y));
    float strength = Tint.a * quietCenter * clamp(edge + 0.48 * crest + detail, 0.0, 1.0);
    // Blend toward the color to retain a visible edge against both sunlit sky and dark stone.
    fragColor = vec4(mix(scene.rgb, Tint.rgb, strength), scene.a);
}
