package com.winlator.renderer.effects;

import com.winlator.renderer.material.ScreenMaterial;
import com.winlator.renderer.material.ShaderMaterial;
import com.winlator.xserver.ScreenInfo;

/** Contrast-adaptive sharpening that hides the softness of a low game resolution on a dense panel. */
public class SharpenEffect extends Effect {
    private final ScreenInfo screenInfo;
    private volatile float amount;

    public SharpenEffect(ScreenInfo screenInfo, float amount) {
        this.screenInfo = screenInfo;
        this.amount = amount;
    }

    public void setAmount(float amount) {
        this.amount = amount;
    }

    @Override
    public ScreenMaterial createMaterial() {
        final ShaderMaterial.Uniform gameSizeUniform = new ShaderMaterial.Uniform("gameSize");
        final ShaderMaterial.Uniform amountUniform = new ShaderMaterial.Uniform("amount");

        return new ScreenMaterial() {
            @Override
            protected String getFragmentShader() {
                return String.join("\n",
                    "precision highp float;",
                    "uniform sampler2D screenTexture;",
                    "uniform vec2 resolution;",
                    "uniform vec2 gameSize;",
                    "uniform float amount;",
                    "layout(location = 0) out vec4 outFragColor;",
                    "void main() {",
                        "vec2 uv = gl_FragCoord.xy / resolution;",
                        // Neighbours are one game pixel away, not one panel pixel.
                        "float px = max(1.0, min(resolution.x / gameSize.x, resolution.y / gameSize.y));",
                        "vec2 d = px / resolution;",
                        "vec4 center = texture(screenTexture, uv);",
                        "vec3 c = center.rgb;",
                        "vec3 n = texture(screenTexture, uv + vec2(0.0, d.y)).rgb;",
                        "vec3 s = texture(screenTexture, uv - vec2(0.0, d.y)).rgb;",
                        "vec3 e = texture(screenTexture, uv + vec2(d.x, 0.0)).rgb;",
                        "vec3 w = texture(screenTexture, uv - vec2(d.x, 0.0)).rgb;",
                        "vec3 mn = min(c, min(min(n, s), min(e, w)));",
                        "vec3 mx = max(c, max(max(n, s), max(e, w)));",
                        "vec3 amp = sqrt(clamp(min(mn, 1.0 - mx) / max(mx, vec3(0.0001)), 0.0, 1.0));",
                        "vec3 k = -amp * mix(0.08, 0.2, amount);",
                        "outFragColor = vec4(clamp((c + (n + s + e + w) * k) / (1.0 + 4.0 * k), 0.0, 1.0), center.a);",
                    "}"
                );
            }

            @Override
            public void use() {
                super.use();
                setUniformVec2(gameSizeUniform, screenInfo.width, screenInfo.height);
                setUniformFloat(amountUniform, amount);
            }
        };
    }
}
