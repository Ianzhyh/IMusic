package com.ianmusica.android.ui.main.mesh

/**
 * 播放页流光网格 AGSL 片元着色器（移植自 MeiloX `ShaderSource.MESH_SHADER`）：
 * - 三轨道旋转采样预处理后的 32×32 封面纹理；
 * - 支持封面跨曲淡入淡出与歌词态双纹理 GPU 级混合（零逐帧 Bitmap 上传）；
 * - 含高光柔和滚降（避免过曝刺眼）、防色带梯度抖动噪点与轻柔边缘暗角。
 */
internal object PlayerMeshShaderSource {
    const val MESH_SHADER = """
uniform shader albumTexture;
uniform shader blendTexture;
uniform float textureMix;
uniform float2 textureSize;
uniform float4 primaryAndUpperOrbits;
uniform float4 lowerOrbitAndAnchor;
uniform float3 toneAndZoom;

float gradientNoise(float2 position) {
    return fract(52.9829189 * fract(dot(position, float2(0.06711056, 0.00583715))));
}

half4 sampleSource(float2 texel) {
    half4 primary = albumTexture.eval(texel);
    if (textureMix <= 0.0) return primary;
    return mix(primary, blendTexture.eval(texel), half(textureMix));
}

half4 sampleOrbit(float2 position, float2 basis) {
    float2 sampleUV = position * basis.x + float2(-position.y, position.x) * basis.y + float2(0.5);
    return sampleSource(sampleUV * textureSize);
}

half4 main(float2 uv) {
    float dither = gradientNoise(uv * 1440.0) / 255.0 - 0.5 / 255.0;
    float2 fromCenter = uv - float2(0.5);
    float dist = length(fromCenter);
    float2 artworkOffset = fromCenter * toneAndZoom.z;
    float2 centered = uv - float2(0.2) + (artworkOffset - fromCenter);
    half upperWeight = 0.18 * smoothstep(-0.24, 0.26, -artworkOffset.y);
    half lowerWeight = 0.18 * smoothstep(-0.24, 0.26, artworkOffset.y);
    half4 source = sampleOrbit(centered, primaryAndUpperOrbits.xy) * (1.0 - upperWeight - lowerWeight);
    if (upperWeight > 0.0) {
        source += sampleOrbit(centered + float2(0.12, -0.08), primaryAndUpperOrbits.zw) * upperWeight;
    }
    if (lowerWeight > 0.0) {
        source += sampleOrbit(centered + lowerOrbitAndAnchor.zw, lowerOrbitAndAnchor.xy) * lowerWeight;
    }
    half3 color = source.rgb / max(source.a, half(0.001));
    color = (color - half3(0.5)) * toneAndZoom.x + half3(0.5);
    half luminance = dot(color, half3(0.2126, 0.7152, 0.0722));
    color = mix(half3(luminance), color, toneAndZoom.y);
    half peak = max(color.r, max(color.g, color.b));
    color *= 1.0 - 0.13 * smoothstep(0.53, 1.0, peak);
    color += half3(dither);
    float vignette = 1.0 - smoothstep(0.3, 0.8, dist);
    color *= 0.6 + vignette * 0.4;
    return half4(clamp(color, half3(0.0), half3(1.0)) * source.a, 1.0);
}
"""
}
