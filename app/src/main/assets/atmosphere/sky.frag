// Ported from https://github.com/takustaqu/atmosphere at 92d0c9d43ed507c9de411fc000d1141b253f2527.
// Adapted from sky.ts and clouds.ts for GLES 2. See LICENSE.txt.
precision highp float;
varying highp vec2 uv;
uniform sampler2D lattice;
uniform vec4 climate; // cloud cover, gloom, accumulated cloud time, fog
uniform float windDrift;
uniform vec4 scene;   // aspect, elapsed seconds, solar altitude, horizontal sun position
#define u_cover climate.x
#define u_evo (0.032 * climate.z)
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


// Atmosphere precipitation.ts and sky.ts (same revision and MIT license above).
uniform vec4 fall; // rain, snow, normalized wind, east component of wind source
uniform vec4 optics; // angular pixel size, hail, lightning, snow travel
#define u_time scene.y
#define u_rain fall.x
#define u_snow fall.y
#define u_wind fall.z
#define u_snowRun optics.w
#define PX_ANGLE(ray) optics.x
const float FALL_REF = 0.88;
const float FLASH_LUM = 0.38;
const float u_fall = 1.0;
const float u_lensDrops = 0.52;
float hash11(float n) { return fract(sin(n) * 43758.5453123); }
vec2 hash21(float p) {
  vec3 p3 = fract(vec3(p) * vec3(0.1031, 0.1030, 0.0973));
  p3 += dot(p3, p3.yzx + 33.33);
  return fract((p3.xx + p3.yz) * p3.zy);
}
vec3 hash32(vec2 p) {
  vec3 p3 = fract(vec3(p.xyx) * vec3(0.1031, 0.1030, 0.0973));
  p3 += dot(p3, p3.yxz + 33.33);
  return fract((p3.xxy + p3.yzz) * p3.zyx);
}
float fbm2(vec2 p) {
  return vnoise(p) * 0.667 + vnoise(p * 2.03 + vec2(17.3, 9.1)) * 0.333;
}
vec3 L(vec3 c) {
  c = max(c, 0.0);
  return mix(c / 12.92, pow((c + 0.055) / 1.055, vec3(2.4)), step(0.04045, c));
}
vec3 encodeSrgb(vec3 c) {
  c = max(c, 0.0);
  return mix(c * 12.92, 1.055 * pow(c, vec3(1.0 / 2.4)) - 0.055, step(0.0031308, c));
}
vec3 waveColor(int i) {
  if (i == 0) return vec3(0.30, 0.00, 0.55) / vec3(2.95, 2.10, 1.95);
  if (i == 1) return vec3(0.05, 0.10, 0.90) / vec3(2.95, 2.10, 1.95);
  if (i == 2) return vec3(0.00, 0.60, 0.45) / vec3(2.95, 2.10, 1.95);
  if (i == 3) return vec3(0.35, 0.90, 0.05) / vec3(2.95, 2.10, 1.95);
  if (i == 4) return vec3(1.00, 0.45, 0.00) / vec3(2.95, 2.10, 1.95);
  if (i == 5) return vec3(0.90, 0.05, 0.00) / vec3(2.95, 2.10, 1.95);
  return vec3(0.35, 0.00, 0.00) / vec3(2.95, 2.10, 1.95);
}
vec3 bowLight(float a) {
  vec3 c = vec3(0.0);
  for (int i = 0; i < 7; i++) {
    float f = float(i) / 6.0;
    float a1 = 40.4 + f * 2.0;
    float d1 = a - a1;
    float p = exp(-d1 * d1 / 0.36) + (d1 < 0.0 ? 0.40 * exp(d1 / 2.5) : 0.0);
    float a2 = 53.6 - f * 3.2;
    float d2 = a - a2;
    float q = exp(-d2 * d2 / 0.50) + (d2 > 0.0 ? 0.25 * exp(-d2 / 2.5) : 0.0);
    c += waveColor(i) * (p + q * 0.40);
  }
  return c;
}
vec2 snowFlake(vec2 f, vec2 ch, float want, vec4 k, float drawn) {
  vec3 hv = hash32(ch);
  float pick = hv.z - (1.0 - want);
  if (pick < 0.0) return vec2(0.0);
  vec2 q = f - (0.2 + 0.6 * hv.xy);
  float size = mix(0.50, 1.0, min(pick / want, 1.0));
  float rad0 = min(k.x * size, 0.45 / drawn);
  float rad = max(rad0, k.w);
  float reach = rad * drawn * 1.13 + 0.08 * k.y;
  if (dot(q, q) > reach * reach) return vec2(0.0);
  vec3 hs = hash32(ch + 5.3);
  if (k.y > 0.0) {
    float ph = u_time * (0.9 + 1.5 * hs.x) + hs.y * 6.2832;
    q += vec2(sin(ph), 0.35 * cos(ph * 0.73 + hs.z * 6.2832)) * (0.08 * k.y);
  }
  float th = hs.z * 6.2832 + u_time * (hs.y - 0.5) * 2.6;
  vec2 turn = vec2(cos(th), sin(th));
  q.y /= mix(drawn, 1.0, optics.y);
  vec2 qr = vec2(turn.x * q.x + turn.y * q.y, (turn.x * q.y - turn.y * q.x) * (1.0 + 0.5 * hs.x * (1.0 - optics.y)));
  float d = length(qr);
  float edge = rad * (1.0 + 0.12 * k.y * (qr.x * qr.x * qr.x - 3.0 * qr.x * qr.y * qr.y) / (d * d * d + 1e-7));
  float a = (1.0 - smoothstep(edge * k.z * (rad0 / rad), edge, d));
  a *= (rad0 * rad0) / (rad * rad) * mix(1.0, 1.0 / drawn, 0.3) * smoothstep(0.0, 0.06, pick);
  vec2 e = min(f, 1.0 - f);
  a *= smoothstep(0.0, 0.07, min(e.x, e.y));
  return vec2(a, a * (0.88 + 0.26 * hs.y));
}
vec2 snowLayer(vec2 g, float n, float run, float kk, float on, vec4 k, float drawn) {
  float y = g.y - run;
  float row = floor(y);
  float x = g.x + hash21(row * 1.37 + kk * 13.0).x * 4.0;
  float col = floor(x);
  vec2 f = vec2(x - col, y - row);
  vec2 ch = vec2(mod(col, n), row) + kk * vec2(37.1, 91.7);
  vec2 c = snowFlake(f, ch, min(on, 1.0), k, drawn);
  if (on > 1.0) c += snowFlake(f, ch + vec2(19.7, 53.1), on - 1.0, k, drawn);
  return c;
}

// Clock composition: keep bright highlights away from the center of the digits.
void main() {
    vec2 p = uv;
    float aspect = scene.x;
  float dropAmt = smoothstep(0.05, 0.5, u_rain) * u_lensDrops;
  float dropMask = 0.0;
  if (dropAmt > 0.001) {
    vec2 dg = p * vec2(aspect, 1.0) * 4.0;
    vec2 cell = floor(dg);
    float rc = hash12(cell);
    float cyc = u_time * 0.05 + rc * 9.0;
    float phase = fract(cyc);
    float isLive = step(0.6, hash12(cell + floor(cyc) * 0.618));
    float life = smoothstep(0.0, 0.04, phase) * (1.0 - smoothstep(0.30, 0.55, phase));
    vec2 dpos = vec2(0.25) + 0.5 * vec2(hash12(cell + 11.1), hash12(cell + 23.3));
    vec2 dv = fract(dg) - dpos;
    float r = 0.05 + hash12(cell + 31.7) * 0.08;
    float inside = (1.0 - smoothstep(r * 0.6, r, length(dv)));
    float str = inside * life * isLive * dropAmt;
    p += dv * str * 2.2;
    dropMask = max(dropMask, str);
  }
    float h = p.y;
    p = vec2((p.x - 0.5) * aspect, h);
    float sunEl = scene.z;
    float day = smoothstep(-0.14, 0.12, sunEl);
    float dusk = (1.0 - smoothstep(0.04, 0.30, abs(sunEl)));
    vec2 source = vec2(scene.w * scene.x, mix(0.76, 0.18 + 0.65 * sunEl, day));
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

    float drift = windDrift;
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

    vec3 disp = sky;
    float dayF = day;
    float sunVis = day * (1.0 - u_cover);
    float sunAng = acos(clamp(dot(rd, sunDir), -1.0, 1.0));
    vec3 cloudSun = glow;
    vec3 u_snowVel = vec3(-3.4 * pow(u_wind, 1.3) * fall.w, -1.0, 0.0);
  if (u_rain > 0.001) {
    float lean = atan(mix(0.06, 1.2, smoothstep(0.3, 1.0, u_wind)));
    vec3 from = normalize(vec3(sin(lean) * fall.w, cos(lean), 0.0));
    float fromY = dot(rd, from);
    float rAz = atan(rd.x * from.y - rd.y * from.x, rd.z);
    float rEl = asin(clamp(fromY, -1.0, 1.0));
    float cosEl = sqrt(max(0.0, 1.0 - fromY * fromY));
    float sheet = vnoise(vec2(rAz * 2.6 + u_time * 0.13, rEl * 0.8 + u_time * 0.35));
    float low = 1.0 - smoothstep(-0.05, 0.60, rd.y);
    float mist = min(u_rain * u_rain * (0.10 + 0.50 * low) * (0.60 + 0.80 * sheet), 0.85);
    disp = mix(disp, mix(vec3(0.12, 0.13, 0.16), vec3(0.60, 0.64, 0.70), dayF), mist);
    if (u_fall > 0.001) {
      float rain = 0.0;
      float colsV = 60.0, dropsV = 1.2, speed = 2.6, len = 0.45, wide = 2.2;
      float pxA = PX_ANGLE(rd);
      for (int i = 0; i < 4; i++) {
        float fi = float(i);
        float depthFraction = fi / 3.0;
        float cols = floor(6.2831853 / FALL_REF * colsV);
        float gx = rAz / 6.2831853 * cols;
        float colId = mod(floor(gx), cols) + fi * 57.0;
        vec2 hc = hash21(colId * 1.37 + fi * 91.0);
        float cyc = rEl / FALL_REF * dropsV + u_time * speed * (0.8 + 0.4 * hc.x) + hc.y * 13.0;
        float drop = fract(cyc);
        vec2 hp = hash21(colId * 2.71 + floor(cyc) * 7.31 + fi * 3.1);
        float there = step(1.0 - min((0.10 + 0.72 * u_rain) * mix(0.55, 1.0, depthFraction), 0.55), hp.x);
        there *= step(fract(hc.x * 23.7 + hc.y * 5.1), cosEl);
        float colA = 6.2831853 / cols * max(cosEl, 0.3);
        float hw = max(wide * (0.86 / 720.0), pxA) * 0.5 / colA;
        float x = abs(fract(gx) - 0.5 - (hp.y - 0.5) * (1.0 - 2.0 * hw));
        float line = (1.0 - smoothstep(hw * 0.15, hw, x));
        float l = len * (0.6 + 0.8 * fract(hp.x * 17.3));
        float streak = (1.0 - smoothstep(0.0, l, drop)) * smoothstep(0.0, 0.012, drop);
        rain += there * line * streak * mix(0.40, 0.80, depthFraction) * (0.35 + 1.0 * fract(hp.y * 31.7))
              * mix(1.0, 0.5 + sheet, depthFraction);
        colsV *= 1.9; dropsV *= 1.6; speed *= 1.28; len *= 0.85; wide *= 0.78;
      }
      vec3 glint = mix(vec3(0.26, 0.29, 0.36), vec3(0.80, 0.84, 0.90), dayF);
      float over = smoothstep(-0.06, 0.06, dot(disp - glint, vec3(0.30, 0.59, 0.11)));
      disp = mix(disp, mix(max(glint, disp), disp * 0.84, over), clamp(rain, 0.0, 1.0) * (0.28 + 0.32 * u_rain) * smoothstep(0.0, 0.02, u_rain) * u_fall);
    }
  }
  if (u_snow > 0.001) {
    vec2 sq = rd.xz / (1.0 + max(rd.y, -0.4));
    vec2 gp = sq * 2.0 + vec2(u_time * 0.45, u_time * 0.12);
    float airA = vnoise(gp) - 0.5;
    float airB = vnoise(gp * 1.13 + vec2(31.7, 11.3)) - 0.5;
    float squall = vnoise(sq * 1.3 + vec2(u_time * 0.045 + 5.0, 2.0 - u_time * 0.011));
    float low = 1.0 - smoothstep(-0.05, 0.60, rd.y);
    float depth = u_snow * (0.30 + 0.45 * u_snow * u_snow + (1.2 + 0.6 * u_snow) * low);
    float veil = min(1.0 - exp(-depth * (0.60 + 0.80 * squall)), 0.95);
    vec3 whiteout = mix(vec3(0.28, 0.30, 0.34), vec3(0.92, 0.93, 0.95), dayF);
    disp = mix(disp, whiteout, veil * mix(0.62, 0.08, optics.y));
    if (u_fall > 0.001) {
      float speed = length(u_snowVel);
      vec3 vd = u_snowVel / speed;
      float along = clamp(dot(rd, vd), -0.9998, 0.9998);
      float off = sqrt(1.0 - along * along);
      vec2 mp = vec2(atan(rd.x * vd.y - rd.y * vd.x, rd.z),
                     0.5 * log((1.0 + along) / (1.0 - along))) / 6.2831853;
      float lod = 0.5 - 2.4067 * log(off);
      float lodI = min(floor(lod), 4.0), lodF = lod - lodI;
      float across = speed * pow(off, 0.4);
      float drawn = 1.0 + 0.20 * across + 0.90 * max(across - 1.15, 0.0);
      vec3 tone = mix(vec3(0.52, 0.55, 0.62), vec3(0.97, 0.98, 1.0), dayF)
                * mix(1.0, 0.92, smoothstep(0.02, 0.80, rd.y));
      vec2 acc = vec2(0.0);
      float cols = 84.0 * pow(1.5152, -lodI);
      float vA = 0.34 * pow(0.78, -lodI);
      float px = PX_ANGLE(rd) / (6.2831853 * off);
      float radius = 0.20 * mix(0.70, 1.0, u_snow);
      float fill = (0.08 + 0.90 * u_snow + u_snow * u_snow * u_snow) * mix(1.30, 0.65, u_snow);
      float swing = (0.14 + 0.08 * u_wind) / 6.2831853;
      float open = smoothstep(0.02, 0.05, off);
      for (int i = 0; i < 6; i++) {
        float kk = float(i) - lodI;
        float at = float(i) + lodF;
        float depthFraction = clamp((at - 0.5) * 0.2, 0.0, 1.0);
        float n = floor(cols + 0.5);
        float cellPx = px * n;
        float wt = smoothstep(0.0, 0.5, at) * (1.0 - smoothstep(5.5, 6.0, at)) * (1.0 - smoothstep(0.12, 0.26, cellPx)) * open;
        if (wt > 0.0) {
          float cs = cos(kk * 1.9), sn = sin(kk * 1.9);
          vec2 g = mp * n + kk * vec2(0.37, 0.61)
                 + vec2(airA * cs + airB * sn, 0.35 * (airB * cs - airA * sn)) * (swing * vA * n);
          float shape = optics.y < 0.5 && i < 3 ? 1.0 - smoothstep(2.0, 3.0, at) : 0.0;
          vec4 k = vec4(radius, shape, mix(0.30, 0.65, depthFraction), min(1.1 * cellPx, 0.20));
          float on = min(fill * mix(0.22, 1.0, sqrt(depthFraction)), 1.0 + smoothstep(2.5, 3.5, at));
          wt *= mix(0.95, 0.85, depthFraction) * mix(1.0, 0.55 + 0.90 * squall, depthFraction);
          acc += snowLayer(g, n, u_snowRun * vA * n / 6.2831853, kk, on, k, drawn) * wt;
        }
        cols *= 1.5152;
        vA *= 0.78;
      }
      float cov = acc.x, lum = acc.y;
      vec3 flake = tone * (lum / max(cov, 1e-4));
      flake += cloudSun * (0.30 * sunVis * dayF * exp(-sunAng * 2.5));
      disp = mix(disp, flake, clamp(cov, 0.0, 1.0) * 0.92 * smoothstep(0.0, 0.06, u_snow) * u_fall);
    }
  }
    // Lightning and rainbows add linear light. Skip the sRGB round-trip on ordinary frames.
    if (optics.z > 0.0 || (u_rain > 0.01 && sunVis > 0.0)) {
        float flash = 0.0;
        float el = asin(clamp(rd.y, -1.0, 1.0));
        float az = atan(rd.x, rd.z);
        float u_thunder = optics.z;
      float ltCell = floor(u_time * 0.55);
      float ltPh = fract(u_time * 0.55);
      {
        float p1 = hash11(ltCell);
        float thresh = mix(1.05, 0.55, u_thunder);
        if (p1 > thresh) {
          flash = exp(-ltPh * 9.0) * (0.65 + 0.35 * sin(ltPh * 70.0 + p1 * 30.0));
        }
      }
        sky = L(disp);
        sky += flash * L(vec3(0.85, 0.9, 1.1)) * (0.18 + 0.3 * (1.0 - h)) * FLASH_LUM;
      if (flash > 0.0 && ltPh < 0.10 && hash11(ltCell * 3.3) > 0.4) {
        float azB = hash11(ltCell * 5.9) * 6.2831853;
        float top = 0.18 + hash11(ltCell * 7.1) * 0.25;
        float dAz = az - azB;
        dAz -= 6.2831853 * floor(dAz / 6.2831853 + 0.5);
        float wob = (vnoise(vec2(el * 9.0, ltCell)) - 0.5) * 0.12
                  + (vnoise(vec2(el * 31.0, ltCell + 7.0)) - 0.5) * 0.04
                  + (vnoise(vec2(el * 90.0, ltCell + 13.0)) - 0.5) * 0.015;
        float dx = (dAz - wob) * sqrt(max(1.0 - rd.y * rd.y, 0.0));
        float span = (1.0 - smoothstep(top - 0.04, top + 0.02, el)) * smoothstep(-0.01, 0.02, el);
        float core = exp(-dx * dx / 0.000004) * span;
        float glow = exp(-abs(dx) * 60.0) * span;
        float forkAt = top * (0.35 + 0.4 * hash11(ltCell * 11.3));
        float lean = (hash11(ltCell * 2.7) - 0.5) * 2.0;
        float fdx = dx - (forkAt - el) * lean;
        float below = step(el, forkAt);
        float fork = (exp(-fdx * fdx / 0.000003) * 0.8 + exp(-abs(fdx) * 90.0) * 0.5)
                   * smoothstep(forkAt - 0.14, forkAt - 0.02, el) * below * span;
        float strobe = 0.55 + 0.45 * step(0.5, fract(ltPh * 60.0 + ltCell));
        vec3 bolt = (L(vec3(0.95, 0.90, 1.0)) * (core + fork)
                   + L(vec3(0.55, 0.60, 1.0)) * glow * 0.25) * strobe * FLASH_LUM * 1.5;
        sky += bolt;
        wide = max(wide, min(core + fork, 1.0) * 0.5);
      }
      if (u_rain > 0.01 && sunVis > 0.0) {
        float ang = acos(clamp(-dot(rd, sunDir), -1.0, 1.0));
        float amt = smoothstep(0.03, 0.25, u_rain) * sqrt(sunVis) * smoothstep(-0.02, 0.06, rd.y);
        float deg = ang * 57.2958;
        if (deg > 25.0 && deg < 64.0) {
          float along = fbm2(rd.xz * 2.2 + vec2(rd.y * 3.1, 7.3) + u_evo * 0.04);
          amt *= smoothstep(0.25, 0.65, along) * mix(1.0, 0.35, smoothstep(0.05, 0.65, rd.y));
          vec3 bows = bowLight(deg);
          float lum = dot(bows, vec3(0.2126, 0.7152, 0.0722));
          bows = mix(vec3(lum), bows, 0.72);
          float dark = smoothstep(0.73, 0.76, ang) * (1.0 - smoothstep(0.87, 0.90, ang));
          sky *= 1.0 - dark * amt * 0.12;
          sky += bows * amt * 0.8;
          float chroma = max(bows.r, max(bows.g, bows.b)) - min(bows.r, min(bows.g, bows.b));
          wide = max(wide, min(chroma * 3.0, 1.0) * amt * 0.6);
        }
      }
        disp = encodeSrgb(sky);
    }
  if (dropMask > 0.0) {
    disp = mix(disp, disp * 0.88 + vec3(0.03), clamp(dropMask, 0.0, 1.0) * 0.55);
  }
    gl_FragColor = vec4(disp, 1.0);
}
