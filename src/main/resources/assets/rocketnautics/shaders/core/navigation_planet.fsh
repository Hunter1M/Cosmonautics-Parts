#version 150
uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float Spin;
uniform float Highlight;
in vec2 planetUv;
out vec4 fragColor;
void main() {
    vec2 point = (planetUv * 2.0 - 1.0) * 1.08;
    float squaredRadius = dot(point, point);
    if (squaredRadius > 1.0) {
        if (Highlight > 0.5 && squaredRadius > 1.02 && squaredRadius < 1.10) {
            fragColor = vec4(1.0, 0.82745, 0.35686, 1.0) * ColorModulator;
        } else {
            discard;
        }
        return;
    }
    float z = sqrt(1.0 - squaredRadius);
    float longitude = atan(point.x, z) / 6.28318530718 + 0.5 + Spin;
    float latitude = asin(clamp(point.y, -1.0, 1.0)) / 3.14159265359 + 0.5;
    vec3 surface = texture(Sampler0, vec2(longitude, latitude)).rgb;
    float light = 0.18 + 0.82 * max(0.0, -0.55 * point.x - 0.35 * point.y + 0.72 * z);
    fragColor = vec4(surface * light, 1.0) * ColorModulator;
}
