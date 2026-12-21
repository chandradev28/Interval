package com.chandradev.interval

import android.annotation.TargetApi
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import androidx.compose.ui.graphics.asComposeRenderEffect

// Only the background goes through this shader. The rim follows the signed
// distance to the rounded outline as the dock collapses into a circle.
@TargetApi(33)
internal object LensShader {
    private const val PROGRAM = """
        uniform shader scene;
        uniform float2 extent;
        uniform float corner;
        uniform float bevel;

        half4 main(float2 p) {
            float2 halfSize = extent * 0.5;
            float2 local = p - halfSize;
            float2 q = abs(local) - halfSize + corner;
            float2 arc = max(q, float2(0.0));
            float depth = corner - length(arc) - min(max(q.x, q.y), 0.0);
            float2 normal = length(arc) > 0.001
                ? arc / max(length(arc), 0.001)
                : (q.x > q.y ? float2(1.0, 0.0) : float2(0.0, 1.0));
            normal *= sign(local);
            float edge = 1.0 - smoothstep(0.0, bevel, depth);
            float2 bend = normal * bevel * edge * 0.88;
            float2 uv = p - bend - local * 0.025;
            half4 color = scene.eval(uv);
            color.r = scene.eval(uv - bend * 0.065).r;
            color.b = scene.eval(uv + bend * 0.065).b;
            float light = dot(normal, float2(-0.56, -0.828));
            float glint = pow(abs(light), 5.0) * edge * edge;
            float shine = glint * (light > 0.0 ? 0.55 : 0.31);
            float3 rgb = float3(color.rgb);
            float gray = dot(rgb, float3(0.2126, 0.7152, 0.0722));
            rgb = mix(float3(gray), rgb, 1.24);
            float alpha = float(color.a) + (1.0 - float(color.a)) * shine;
            return half4(clamp(rgb + (1.0 - rgb) * shine, float3(0.0), float3(alpha)), alpha);
        }
    """

    // RenderEffect snapshots the uniforms on creation. Reuse the program on
    // the UI thread and create effects only when a control changes size.
    private val shader by lazy { RuntimeShader(PROGRAM) }

    fun effect(width: Float, height: Float, radius: Float, bevel: Float, blur: Float): androidx.compose.ui.graphics.RenderEffect {
        shader.setFloatUniform("extent", width, height)
        shader.setFloatUniform("corner", radius)
        shader.setFloatUniform("bevel", bevel)
        return RenderEffect.createChainEffect(
            RenderEffect.createRuntimeShaderEffect(shader, "scene"),
            RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP)
        ).asComposeRenderEffect()
    }
}
