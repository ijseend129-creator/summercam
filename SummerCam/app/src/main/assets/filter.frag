#extension GL_OES_EGL_image_external : require
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
uniform samplerExternalOES uTex;
uniform mat4 uTexMatrix;
uniform vec2 uRes;     // grootte van het beeld in pixels
uniform float uTime;
uniform int uRot;      // schermdraaiing in kwartslagen
uniform int uMode;     // 0 = ZOMER, 1 = STRAND, 2 = VHS, 3 = NORMAAL
varying vec2 vUv;      // 0..1, (0,0) = linksonder

vec3 cam(vec2 uv) {
    vec2 q = clamp(uv, 0.0, 1.0);
    // camerabeeld staat in de natuurlijke stand van het toestel; draai mee met het scherm
    if (uRot == 1) q = vec2(q.y, 1.0 - q.x);
    else if (uRot == 2) q = 1.0 - q;
    else if (uRot == 3) q = vec2(1.0 - q.y, q.x);
    return texture2D(uTex, (uTexMatrix * vec4(q, 0.0, 1.0)).xy).rgb;
}
float hash(vec2 p) {
    return fract(sin(dot(p, vec2(12.9898, 78.233))) * 43758.5453);
}

void main() {
    if (uMode == 3) { gl_FragColor = vec4(cam(vUv), 1.0); return; }

    vec2 uv = vUv;
    vec2 px = 1.0 / uRes;
    float unit = uRes.x / 720.0;   // zelfde look op elke resolutie
    vec2 d = uv - 0.5;

    if (uMode == 2) {              // VHS: wiebelende beeldlijnen
        float line = floor(uv.y * 240.0);
        uv.x += (hash(vec2(line, floor(uTime * 12.0))) - 0.5) * 0.004;
    }

    // kleurfranje van een goedkope lens
    vec2 ca = d * (uMode == 2 ? 0.012 : 0.006);
    vec3 c = vec3(cam(uv + ca).r, cam(uv).g, cam(uv - ca).b);

    // zachtheid en gloed rond felle plekken
    vec2 o = px * 5.0 * unit;
    vec3 blur = (cam(uv + vec2(o.x, o.y)) + cam(uv + vec2(-o.x, o.y)) +
                 cam(uv + vec2(o.x, -o.y)) + cam(uv - o)) * 0.25;
    c = mix(c, blur, uMode == 2 ? 0.5 : 0.22);
    c += max(blur - 0.65, 0.0) * 0.7;

    float lum = dot(c, vec3(0.299, 0.587, 0.114));
    if (uMode == 0) {              // ZOMER: warm, fel, uitgebeten
        c = mix(vec3(lum), c, 1.30);
        c *= vec3(1.10, 1.02, 0.88);
        c = c * 1.08 + vec3(0.035, 0.015, 0.02);
    } else if (uMode == 1) {       // STRAND: turquoise schaduw, oranje licht
        c = mix(vec3(lum), c, 1.20);
        c += mix(vec3(-0.03, 0.05, 0.10), vec3(0.10, 0.04, -0.07), smoothstep(0.2, 0.8, lum));
        c = c * 1.04 + 0.02;
    } else {                       // VHS: flets met magenta zweem
        c = mix(vec3(lum), c, 0.85);
        c = c * 0.92 + vec3(0.08, 0.04, 0.09);
        c *= 0.93 + 0.07 * step(0.5, fract(uv.y * 240.0));
    }
    // S-curve
    c = clamp(c, 0.0, 1.0);
    c = mix(c, c * c * (3.0 - 2.0 * c), 0.35);

    // lichtlek rechtsboven
    float leak = smoothstep(0.75, 0.0, distance(vUv, vec2(1.05, 0.92)));
    c = 1.0 - (1.0 - c) * (1.0 - vec3(1.0, 0.45, 0.12) * leak * 0.32);

    // vignet
    c *= 1.0 - dot(d, d) * 0.55;

    // sensorruis
    vec2 g = floor(vUv * uRes / (1.6 * unit));
    c += (hash(g + fract(uTime) * 91.7) - 0.5) * (uMode == 2 ? 0.12 : 0.07);

    gl_FragColor = vec4(clamp(c, 0.0, 1.0), 1.0);
}
