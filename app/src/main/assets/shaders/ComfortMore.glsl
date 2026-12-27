//!HOOK OUTPUT
//!BIND HOOKED
//!DESC Less blue and less glare, for the evening

vec4 hook() {
    vec4 color = HOOKED_texOff(0);
    // What is bright gets darker, what is dark stays
    float light = dot(color.rgb, vec3(0.2126, 0.7152, 0.0722));
    color.rgb *= mix(1.0, 0.6, smoothstep(0.35, 1.0, light));
    color.rgb *= vec3(1.0, 0.76, 0.44);
    return color;
}
