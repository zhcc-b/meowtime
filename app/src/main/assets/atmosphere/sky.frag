// Ported from https://github.com/takustaqu/atmosphere at 92d0c9d43ed507c9de411fc000d1141b253f2527.
// Adapted from sky.ts and clouds.ts for GLES 2. See LICENSE.txt.
precision highp float;
varying highp vec2 uv;
uniform sampler2D lattice;
uniform vec4 climate; // cloud cover, gloom, wind, fog
uniform vec4 scene;   // aspect, elapsed seconds, solar altitude, night override
#define u_cover climate.x
#define u_evo (scene.y * 0.032 * climate.z)
const vec2 u_sunset = vec2(1.0, 1.0);
const float FBM_MAX = 0.96875;

float hash12(vec2 p) {
  vec3 p3 = fract(vec3(p.xyx) * 0.1031);
  p3 += dot(p3, p3.yzx + 33.33);
  return fract((p3.x + p3.y) * p3.z);
}

float vnoise(vec2 p) {
  vec2 i = floor(p), f = fract(p);
  f = f * f * (3.0 - 2.0 * f);
  return texture2D(lattice, (i + f + 0.5) * 0.00390625).r;
}

float fbm(vec2 p) {
  float v = 0.0, a = 0.5;
  for (int i = 0; i < 5; i++) {
    v += a * vnoise(p);
    p = p * 2.03 + vec2(17.3, 9.1);
    a *= 0.5;
  }
  return v;
}

float fbm4(vec2 p) {
  float v = 0.0, a = 0.5;
  for (int i = 0; i < 4; i++) {
    v += a * vnoise(p);
    p = p * 2.03 + vec2(17.3, 9.1);
    a *= 0.5;
  }
  return v;
}

vec3 skyBase(vec3 rd, float el, float h, vec3 sunDir, float sunEl,
             float dayF, float sunsetF, inout float wide) {
  vec3 dayZen  = vec3(0.10, 0.34, 0.74);      // deep summer blue
  vec3 dayHor  = vec3(0.66, 0.83, 0.96);
  vec3 nightZen = vec3(0.010, 0.018, 0.048);
  vec3 nightHor = vec3(0.045, 0.065, 0.115);
  vec3 zen = mix(nightZen, dayZen, dayF);
  vec3 hor = mix(nightHor, dayHor, dayF);
  vec3 disp = mix(hor, zen, 1.0 - exp(-max(el, 0.0) * 2.6));

  float towardSun = clamp(dot(normalize(vec3(rd.x, 0.0, rd.z) + 1e-5),
                              normalize(vec3(sunDir.x, 0.0, sunDir.z) + 1e-5)), -1.0, 1.0);
  float side = 0.22 * u_sunset.y + (1.0 - 0.22 * u_sunset.y) * smoothstep(-0.55, 0.85, towardSun);
  float warmth = (1.0 - smoothstep(0.03, 0.25, sunEl)) * smoothstep(-0.16, -0.05, sunEl);
  if (warmth > 0.001) {
    float bandTop = 0.22 + 0.30 * (1.0 - smoothstep(-0.03, 0.10, sunEl)) - 0.34 * (1.0 - smoothstep(-0.15, -0.05, sunEl));
    bandTop *= 0.75 + 0.25 * u_sunset.x;
    float y = h / max(bandTop, 0.05);
    vec3 red = vec3(1.0, 0.36, 0.14), orange = vec3(1.0, 0.58, 0.22), yellow = vec3(1.0, 0.86, 0.50);
    vec3 warmCol = y < 0.35 ? mix(red, orange, y / 0.35) : mix(orange, yellow, min((y - 0.35) / 0.65, 1.0));
    warmCol = mix(warmCol, warmCol * vec3(1.0, 0.72, 0.55), (1.0 - smoothstep(-0.08, 0.03, sunEl)) * 0.6);
    warmCol = mix(warmCol, warmCol * vec3(1.0, 0.70, 0.55), clamp(u_sunset.x - 1.0, 0.0, 1.0) * 0.6);
    warmCol = mix(mix(warmCol, vec3(0.95, 0.62, 0.62), 0.5), warmCol, smoothstep(-0.3, 0.6, towardSun));
    float wedge = (1.0 - smoothstep(0.45, 1.0, y)) * side * warmth;
    disp = mix(disp, warmCol, min(wedge * 0.85 * u_sunset.x, 1.0));
    vec3 mauve = vec3(0.60, 0.42, 0.62);
    float band = smoothstep(0.6, 1.05, y) * (1.0 - smoothstep(1.3, 2.0, y)) * warmth;
    disp = mix(disp, mauve, min(band * (0.12 * u_sunset.y + 0.18 * side), 1.0));
    wide = max(wide, wedge * 0.5);
  }

  float twi = (1.0 - smoothstep(-0.01, 0.04, sunEl)) * smoothstep(-0.14, -0.06, sunEl);
  float away = (1.0 - smoothstep(-0.55, 0.45, towardSun));
  float amt = twi * away;
  if (amt > 0.001) {
    float edge = max(-sunEl, 0.0) * max(-towardSun, 0.0);
    float shadow = (1.0 - smoothstep(edge - 0.025, edge + 0.035, rd.y));
    disp *= mix(vec3(1.0), vec3(0.72, 0.78, 0.94), shadow * amt * 0.8);
    float c = edge + 0.04;
    float d = (rd.y - c) / (rd.y > c ? 0.085 : 0.035);
    float belt = exp(-d * d) * smoothstep(-0.02, 0.01, rd.y);
    vec3 rose = mix(vec3(0.60, 0.34, 0.42), vec3(0.98, 0.62, 0.64), smoothstep(-0.08, 0.0, sunEl));
    disp = mix(disp, rose, belt * amt * 0.36);
    wide = max(wide, belt * amt * 0.36 * 0.5);
  }
  return disp;
}

vec3 skyWeather(vec3 disp, float dayF, float gloom) {
  float overcastSky = smoothstep(0.5, 0.95, u_cover);
  disp = mix(disp, mix(vec3(0.050, 0.055, 0.070), vec3(0.70, 0.73, 0.76), dayF), overcastSky * 0.85);
  disp = mix(disp, vec3(0.16, 0.18, 0.21) * (0.25 + 0.75 * dayF), gloom * 0.75);
  return disp;
}

vec3 cloudField(vec2 cuv, float churn, vec2 ldir, float edge, float ramp, float clear) {
  vec2 q = cuv + (0.30 + churn * 0.34) * vec2(
    fbm(cuv * 1.6 + u_evo),
    fbm(cuv * 1.6 - u_evo * 0.8)
  );
  vec2 drift = vec2(u_evo * 0.33, -u_evo * 0.21);
  float base = fbm(q);
  float dmax = (base * 0.72 + FBM_MAX * 0.28 - 0.5) * 2.2 + 0.5;
  if (dmax <= clear) return vec3(0.0, 0.0, dmax);
  float detail = fbm(q * 3.3 + 17.0 + drift);
  float dcomb = (base * 0.72 + detail * 0.28 - 0.5) * 2.2 + 0.5;
  float den = smoothstep(edge - 0.01, edge + ramp, dcomb);
  float lit = 0.0;
  if (dcomb > clear) {
    vec2 ql = q + ldir * 0.16;
    float dl = fbm(ql) * 0.72 + fbm(ql * 3.3 + 17.0 + drift) * 0.28;
    lit = clamp((dcomb - dl) * 2.5, -1.0, 1.0);
  }
  return vec3(den, lit, dcomb);
}

vec2 stratiform(vec2 uv, float breakup, float turb) {
  vec2 q = uv + vec2(u_evo * 0.15, 0.0);
  float d;
  if (turb > 0.001) {
    q += turb * 1.15 * vec2(fbm4(uv * 0.60 + u_evo * 0.35),
                            fbm4(uv * 0.60 + 9.0 - u_evo * 0.28));
    float n = fbm(q);
    d = mix(n, n * 0.66 + fbm(q * 2.7 + 11.0) * 0.34, turb);
  } else {
    d = fbm4(q);
  }
  return vec2(mix(1.0, smoothstep(0.34, 0.70, d), breakup),
              smoothstep(0.34, 0.68, d));
}

// Clock composition: keep bright highlights away from the center of the digits.
void main() {
    float h = uv.y;
    vec2 p = vec2((uv.x - 0.5) * scene.x, h);
    float sunEl = scene.z;
    float day = smoothstep(-0.14, 0.12, sunEl) * (1.0 - scene.w);
    float dusk = (1.0 - smoothstep(0.04, 0.30, abs(sunEl))) * (1.0 - scene.w);
    vec2 source = vec2(-0.24 * scene.x, mix(0.76, 0.18 + 0.65 * sunEl, day));
    vec3 rd = normalize(vec3(p, 1.0));
    vec3 sunDir = normalize(vec3(source, 1.0));
    float wide = 0.0;
    vec3 sky = skyBase(rd, h, h, sunDir, sunEl, day, dusk, wide);
    sky = skyWeather(sky, day, climate.y);
    float radius = length(p - source);
    vec3 glow = mix(vec3(0.52,0.73,1.0), vec3(1.0,0.91,0.68), day);
    sky += glow * (0.36 * exp(-5.0 * radius) + 0.6 * exp(-33.0 * radius)
                  + 0.52 * (1.0 - smoothstep(0.028, 0.035, radius))) * (1.0 - climate.y);
    vec2 grid = p * 64.0;
    float star = hash12(floor(grid));
    sky += (1.0 - day) * smoothstep(0.96, 1.0, star)
        * (1.0 - smoothstep(0.01, 0.18, length(fract(grid) - 0.5))) * 0.72;

    float drift = scene.y * climate.z * 0.025;
    vec2 plane = vec2(p.x, 0.85) / (0.38 + h);
    vec2 veil = stratiform(plane * 1.6 - vec2(drift * 0.45, 0.0), 1.0, 0.0);
    sky = mix(sky, mix(vec3(0.18,0.23,0.34), vec3(0.83,0.87,0.94), day),
              veil.x * (0.12 + 0.28 * u_cover));
    float edge = mix(0.90, 0.04, u_cover);
    vec3 cloud = cloudField(plane * 2.1 - vec2(drift, 0.0), climate.y,
        normalize(source - p + 0.0001), edge, 0.31, edge - 0.01);
    float shade = clamp(0.54 + cloud.y * 0.62 - 0.4 * cloud.x + h * 0.2, 0.0, 1.0);
    vec3 dark = mix(vec3(0.055,0.079,0.15),vec3(0.34,0.45,0.59),day);
    vec3 light = mix(vec3(0.28,0.37,0.52),vec3(0.99,0.98,0.96),day);
    vec3 col = mix(dark, light, shade) * (1.0 - 0.46 * climate.y);
    col += dusk * vec3(0.38,0.14,0.04) * (1.0 - h);
    sky = mix(sky, col, cloud.x * smoothstep(0.0, 0.24, h));
    sky = mix(sky, mix(vec3(0.13,0.17,0.22),vec3(0.68,0.76,0.81),day),
              climate.w * (0.84 - h * 0.36 + 0.15 * veil.y));
    sky *= 0.76 - 0.19 * exp(-14.0 * (h-0.5) * (h-0.5));
    gl_FragColor = vec4(sky, 1.0);
}
