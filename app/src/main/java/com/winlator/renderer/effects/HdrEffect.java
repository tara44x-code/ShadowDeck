package com.winlator.renderer.effects;

import com.winlator.renderer.material.ScreenMaterial;
import com.winlator.renderer.material.ShaderMaterial;

/**
 * Lets the brightest parts of an ordinary picture go beyond white. Everything darker stays exactly as it was. It has to
 * be the last effect, as only the screen's own picture can hold values above one.
 */
public class HdrEffect extends Effect {
    private volatile float headroom = 1;

    /** How many times brighter than white the screen can be right now; 1 leaves the picture alone. */
    public void setHeadroom(float headroom) {
        this.headroom = headroom;
    }

    @Override
    public ScreenMaterial createMaterial() {
        final ShaderMaterial.Uniform headroomUniform = new ShaderMaterial.Uniform("headroom");

        return new ScreenMaterial() {
            @Override
            protected String getFragmentShader() {
                return String.join("\n",
                    "precision highp float;",
                    "uniform sampler2D screenTexture;",
                    "uniform float headroom;",
                    "in vec2 vUV;",
                    "layout(location = 0) out vec4 outFragColor;",
                    "void main() {",
                        "vec3 c = texture(screenTexture, vUV).rgb;",
                        // Half by the strongest colour, so that fire and neon count as light too.
                        "float light = 0.5 * (max(c.r, max(c.g, c.b)) + dot(c, vec3(0.2126, 0.7152, 0.0722)));",
                        "float t = smoothstep(0.6, 1.0, light);",
                        "float gain = 1.0 + (headroom - 1.0) * t * t;",
                        // The values are encoded for the eye, so the gain is too. One factor for all three keeps the colour.
                        "outFragColor = vec4(c * pow(gain, 1.0 / 2.2), 1.0);",
                    "}"
                );
            }

            @Override
            public void use() {
                super.use();
                setUniformFloat(headroomUniform, headroom);
            }
        };
    }
}
